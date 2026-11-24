package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ParsedTransaction
import io.github.hisham1404.kanakku.parser.SmsOutcome
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Runs parsed SMS through the ledger steps in arrival order, the way the app's worker will:
 * account matching, kind resolution, duplicate detection, pairing, derived card legs and bill
 * gaps. Test code only: the app does the same against its database. Feed it messages oldest first.
 */
internal class LedgerReplay(private val context: LedgerContext) {

    /**
     * One transaction as it joined the ledger. [duplicate] is set both for a sure duplicate, which
     * is excluded, and for a possible one, which stays in the ledger for the review inbox to ask
     * about. When a later sure duplicate fills in what the row lacked, [txn], [match], [decision]
     * and [pair] are replaced by the filled-in transaction, its account match, its new decision and
     * the pair it then found, if any.
     */
    data class Step(
        val rawSmsId: Long,
        val bank: Bank,
        val txn: ParsedTransaction,
        val match: AccountMatch,
        val decision: KindDecision,
        val entryId: Long,
        val duplicate: DuplicateMatch?,
        val pair: EntryPair?,
        val derived: DerivedCardLeg?,
    )

    /** What happened to one card bill. */
    enum class BillStatus { NO_CARD, FIRST, REMINDER, NO_TOTAL, CHECKED }

    /** One card bill as it was checked, with its gap when it has one. */
    data class BillCheck(
        val rawSmsId: Long,
        val bank: Bank,
        val cardId: Long?,
        val status: BillStatus,
        val gap: BillGap? = null,
    )

    /** A card's last bill that was not a reminder: when its SMS arrived, and its due date if it printed one. */
    private data class SeenBill(val at: Instant, val dueDate: LocalDate?)

    private val rows = mutableListOf<LedgerEntry>()
    private val positions = mutableMapOf<Long, Int>()
    private val lastBill = mutableMapOf<Long, SeenBill>()
    private var nextId = 1L

    /** Every transaction, in arrival order. */
    val steps = mutableListOf<Step>()

    /** Every card bill, in arrival order. */
    val bills = mutableListOf<BillCheck>()

    /** The ledger as it stands, in arrival order, derived rows right after the row they came from. */
    val entries: List<LedgerEntry> get() = rows.toList()

    /** The row with this id. */
    fun entry(id: Long): LedgerEntry = rows[positions.getValue(id)]

    /** Adds one parsed SMS. Only transactions and card bills change the ledger. */
    fun add(rawSmsId: Long, receivedAt: Instant, outcome: SmsOutcome) {
        if (outcome !is SmsOutcome.Recognised) return
        when (val message = outcome.message) {
            is BankMessage.Transaction -> addTransaction(rawSmsId, outcome.bank, message.txn, receivedAt)
            is BankMessage.CardBill -> addBill(rawSmsId, outcome.bank, message, receivedAt)
            is BankMessage.Notice, is BankMessage.Declined -> {}
        }
    }

    private fun addTransaction(rawSmsId: Long, bank: Bank, txn: ParsedTransaction, receivedAt: Instant) {
        val match = matchAccount(bank, txn.instrument, txn.accountDigits, context.accounts)
        val account = match.accountOrNull
        val decision = resolveKind(txn, account, context)
        var entry = LedgerEntry.fromParsed(nextId++, rawSmsId, bank, txn, receivedAt, account, decision.kind)
        val recent = recentRows(receivedAt)

        val duplicate = findDuplicate(entry, recent)
        var pair: EntryPair? = null
        var derived: DerivedCardLeg? = null
        if (duplicate != null && duplicate.sure) {
            entry = entry.copy(excluded = true)
            fillOriginal(duplicate.originalId, txn, receivedAt)
        } else {
            // A possible duplicate stays in the ledger like any other row until you answer the review.
            pair = findPair(entry, recent, context)
            if (pair != null) {
                val (mine, theirs) = pair.linked()
                entry = mine
                rows[positions.getValue(theirs.id)] = theirs
            } else {
                derived = deriveCardLeg(entry, decision, recent, context, nextId)
                if (derived != null) {
                    nextId++
                    entry = derived.bankCredit
                }
            }
        }
        append(entry)
        derived?.let { append(it.cardDebit) }
        steps += Step(rawSmsId, bank, txn, match, decision, entry.id, duplicate, pair, derived)
    }

    private fun addBill(rawSmsId: Long, bank: Bank, bill: BankMessage.CardBill, receivedAt: Instant) {
        val card = matchAccount(bank, Instrument.CREDIT_CARD, bill.accountDigits, context.accounts).accountOrNull
        if (card == null) {
            bills += BillCheck(rawSmsId, bank, null, BillStatus.NO_CARD)
            return
        }
        val previous = lastBill[card.id]
        if (previous != null && isReminder(bill.dueDate, receivedAt, previous)) {
            bills += BillCheck(rawSmsId, bank, card.id, BillStatus.REMINDER)
            return
        }
        lastBill[card.id] = SeenBill(receivedAt, bill.dueDate)
        val status = when {
            previous == null -> BillStatus.FIRST
            bill.totalDuePaise == null -> BillStatus.NO_TOTAL
            else -> BillStatus.CHECKED
        }
        if (status != BillStatus.CHECKED) {
            bills += BillCheck(rawSmsId, bank, card.id, status)
            return
        }
        val gap = checkBillGap(bill, card, rows, previous!!.at, receivedAt)
        bills += BillCheck(rawSmsId, bank, card.id, BillStatus.CHECKED, gap)
    }

    /**
     * True when a bill with [dueDate] that arrived at [at] repeats the [previous] one. When both
     * print a due date, the due date alone decides: the same date is the same bill, however late
     * the reminder comes, and a new date is a new bill, however soon it comes. When either has
     * none, as with Jupiter's "bill ... has been generated", a bill within [REMINDER_DAYS] days of
     * the previous one is taken as its reminder.
     */
    private fun isReminder(dueDate: LocalDate?, at: Instant, previous: SeenBill): Boolean =
        if (dueDate != null && previous.dueDate != null) {
            dueDate == previous.dueDate
        } else {
            ChronoUnit.DAYS.between(previous.at.atZone(IST).toLocalDate(), at.atZone(IST).toLocalDate()) < REMINDER_DAYS
        }

    /**
     * Gives the original row what only its sure duplicate knew, such as the payer's UPI ID or the
     * account digits, and decides its kind again (see [fillFromDuplicate]). A row with no account
     * matches again with the new digits. Then the row looks for its other side again among the
     * recent rows at [now], because its new account or kind may find the pair it missed. A row
     * already linked keeps what it has, and so does a derived row, which has no transaction of its
     * own.
     */
    private fun fillOriginal(originalId: Long, duplicateTxn: ParsedTransaction, now: Instant) {
        val index = steps.indexOfFirst { it.entryId == originalId }
        if (index < 0) return
        val step = steps[index]
        val row = entry(originalId)
        if (row.linkedId != null) return
        val filled = fillFromDuplicate(step.txn, duplicateTxn) ?: return
        val match = if (row.accountId == null) {
            matchAccount(step.bank, filled.instrument, filled.accountDigits, context.accounts)
        } else {
            step.match
        }
        val account = match.accountOrNull
        val decision = resolveKind(filled, account, context)
        var updated = row.copy(
            accountId = account?.id,
            accountType = account?.type,
            accountDigits = filled.accountDigits,
            counterparty = filled.counterparty,
            vpa = filled.vpa,
            hints = filled.hints,
            kind = decision.kind,
        )
        val pair = findPair(updated, recentRows(now), context)
        if (pair != null) {
            val (mine, theirs) = pair.linked()
            updated = mine
            rows[positions.getValue(theirs.id)] = theirs
        }
        rows[positions.getValue(originalId)] = updated
        steps[index] = step.copy(txn = filled, match = match, decision = decision, pair = pair)
    }

    /**
     * The rows that arrived at most 10 days ([RECENT]) before [now], or after it. It checks every
     * row, so an older message that a catch-up scan adds after newer ones hides none of them.
     */
    private fun recentRows(now: Instant): List<LedgerEntry> {
        val cutoff = now.minus(RECENT)
        return rows.filter { !it.receivedAt.isBefore(cutoff) }
    }

    private fun append(entry: LedgerEntry) {
        positions[entry.id] = rows.size
        rows += entry
    }

    private companion object {
        /**
         * Longer than every window the duplicate and pairing rules use. The longest is a reversal's
         * 30 calendar days after the payment's date, which can span a little over 31 days by the clock:
         * from early on the payment's day to an alert just after midnight at the end of the 30th day.
         */
        val RECENT: Duration = Duration.ofDays(32)

        /** When a bill or the previous one has no due date, a bill this soon after the previous one is its reminder. */
        const val REMINDER_DAYS = 20L
    }
}
