package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ParsedTransaction
import io.github.hisham1404.kanakku.parser.SmsOutcome
import io.github.hisham1404.kanakku.parser.categories.Categoriser
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Runs parsed SMS through the ledger in arrival order, the way the app's worker will. Each
 * transaction goes through [LedgerPipeline.add], the code the app runs, on a [LedgerBuilder], the
 * code [LedgerPipeline.rebuild] runs; this class only remembers how each step decided, and checks
 * card bills against the rows. Test code only. Feed it messages oldest first.
 */
internal class LedgerReplay(private val context: LedgerContext, categoriser: Categoriser = FIRST_RUN_CATEGORISER) {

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

    private val builder = LedgerBuilder(LedgerPipeline(context, categoriser))
    private val lastBill = mutableMapOf<Long, SeenBill>()

    /** Every transaction, in arrival order. */
    val steps = mutableListOf<Step>()

    /** Every card bill, in arrival order. */
    val bills = mutableListOf<BillCheck>()

    /** The ledger as it stands, in arrival order, derived rows right after the row they came from. */
    val entries: List<LedgerEntry> get() = builder.rows.map { it.entry }

    /** The rows as the pipeline keeps them, in the same order as [entries]. */
    val rows: List<LedgerRow> get() = builder.rows

    /** The row with this id. */
    fun entry(id: Long): LedgerEntry = builder.row(id).entry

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
        val update = builder.add(SmsTransaction(rawSmsId, bank, txn, receivedAt))
        update.refill?.let(::recordRefill)
        steps += Step(rawSmsId, bank, txn, update.match, update.decision, update.row.entry.id, update.duplicate, update.pair, update.derived)
    }

    /**
     * Updates the step of the row a sure duplicate filled in. The fill changes only the account
     * digits, counterparty, UPI ID and hints (see [fillFromDuplicate]), so the step's transaction
     * takes them from the filled row.
     */
    private fun recordRefill(refill: Refill) {
        val index = steps.indexOfFirst { it.entryId == refill.originalId }
        val step = steps[index]
        val row = entry(refill.originalId)
        steps[index] = step.copy(
            txn = step.txn.copy(accountDigits = row.accountDigits, counterparty = row.counterparty, vpa = row.vpa, hints = row.hints),
            match = refill.match ?: step.match,
            decision = refill.decision,
            pair = refill.pair,
        )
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
        val gap = checkBillGap(bill, card, entries, previous!!.at, receivedAt)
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

    private companion object {
        /** When a bill or the previous one has no due date, a bill this soon after the previous one is its reminder. */
        const val REMINDER_DAYS = 20L
    }
}
