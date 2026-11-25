package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.DateSource
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.ParsedTransaction
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.Categoriser
import io.github.hisham1404.kanakku.parser.categories.CategoryDecision
import io.github.hisham1404.kanakku.parser.categories.CategoryLayer
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/**
 * One transaction a template read from a stored SMS, ready for the ledger.
 *
 * @property rawSmsId the stored SMS it came from (the raw_messages row id).
 * @property bank the bank or card issuer that sent the SMS.
 * @property txn what the parser read. Its amount, date, digits and direction are the only ones the
 *   ledger ever uses (CLAUDE.md rule 3).
 * @property receivedAt when the phone received the SMS.
 */
data class SmsTransaction(
    val rawSmsId: Long,
    val bank: Bank,
    val txn: ParsedTransaction,
    val receivedAt: Instant,
)

/**
 * What adding one transaction changes, for the app to save in one database transaction: insert
 * [added] and save [changed] over the stored rows with the same ids. The other fields say how each
 * step decided, for reports and tests.
 *
 * @property added the new row first, then the card side derived for it, if any (see [deriveCardLeg]).
 * @property changed rows that were stored already and changed: the other side of a new pair; the
 *   row a sure duplicate filled in, with the other side it then found; or, for an SMS stored after
 *   newer rows, the newer row that may repeat it, which the review inbox now asks about.
 * @property match which account the transaction matched.
 * @property decision the kind the kind rules chose for it, before any pairing.
 * @property duplicate the row it repeats: an earlier one, sure or possible, or a newer one it surely
 *   repeats (see [findLaterDuplicate]). Null when it repeats none.
 * @property pair the other side it was linked with, or null.
 * @property derived the card side made for it, or null.
 * @property refill what changed on the row a sure duplicate filled in, or null.
 */
data class LedgerUpdate(
    val added: List<LedgerRow>,
    val changed: List<LedgerRow>,
    val match: AccountMatch,
    val decision: KindDecision,
    val duplicate: DuplicateMatch?,
    val pair: EntryPair?,
    val derived: DerivedCardLeg?,
    val refill: Refill?,
) {
    /** The transaction's own row, always first in [added]. */
    val row: LedgerRow get() = added.first()
}

/**
 * How the row that a sure duplicate repeats was decided again, once it had what only the duplicate
 * knew (see [fillFromDuplicate]).
 *
 * @property originalId the row that was filled in.
 * @property match its account match again, or null when it kept the account it had.
 * @property decision its kind, decided again.
 * @property pair the other side it found then, or null.
 */
data class Refill(
    val originalId: Long,
    val match: AccountMatch?,
    val decision: KindDecision,
    val pair: EntryPair?,
)

/**
 * The ledger steps for one SMS transaction, and a rebuild of the whole ledger from them (PRD, "How
 * one SMS becomes a transaction", steps 3 to 7). [add] runs them in this order:
 *
 * 1. Match the account ([matchAccount]).
 * 2. Resolve the kind ([resolveKind]).
 * 3. Check for a duplicate ([findDuplicate], or [findLaterDuplicate] for an SMS stored after newer
 *    ones). A sure duplicate is excluded and kept as evidence, and the row it repeats gets what only
 *    the duplicate knew ([fillFromDuplicate]): its account is matched again if it had none, its
 *    kind is decided again, and it looks for its other side again. Whether you counted the row
 *    changes nothing here: it changes only whether the row counts ([counts], decision 37).
 * 4. Find the other side and link the two ([findPair]).
 * 5. With no other side, make the card side that no SMS reports ([deriveCardLeg]).
 * 6. Categorise every row it returns ([Categoriser]), since a new pair or a filled-in payee can
 *    change a stored row's kind or payee, and work out why each one waits for review
 *    ([reviewReasons]), unless it is history.
 *
 * What you set by hand ([ByHand]) wins over every step, and no step changes it (decision 4), but for
 * a link to a row that goes or is set aside (see [rebuild]). Whatever you set, the rows that count
 * and where each of your settings sits are the same right after the edit and after the rebuild it
 * queues (decision 37).
 *
 * Nothing here reads a database or a clock. The app passes the rows it has and saves what comes
 * back, so the phone runs exactly the code the laptop tests run.
 *
 * A pipeline remembers each payee's category, so build a new one whenever your rules, your past
 * labels or [context] change. Use it from one coroutine at a time; the app's parse lock does that.
 *
 * @param context your accounts, your names, your UPI IDs and the investment payees.
 * @param categoriser the categoriser with your current rules and past labels.
 * @param historyBefore rows dated before this day are history: worked out as usual, but never sent
 *   to the review inbox (decision 8). The app works it out once, at the first scan, with
 *   [historyStart], stores it, and passes the stored day every time, in a rebuild too. Null for no
 *   history.
 */
class LedgerPipeline(
    private val context: LedgerContext,
    private val categoriser: Categoriser,
    private val historyBefore: LocalDate? = null,
) {

    /** What the categoriser can tell apart: the same four values always get the same decision. */
    private data class Payee(val kind: Kind, val counterparty: String?, val vpa: String?, val channel: Channel)

    /**
     * Each payee's decision, worked out once. Comparing a payee with every dictionary name takes a
     * moment, and a rebuild meets the same payees again and again.
     */
    private val decided = HashMap<Payee, CategoryDecision>()

    /**
     * Adds one SMS transaction to the ledger and returns what to save. The new row and its card
     * side, and a new pair, link to each other, so the app saves all of [LedgerUpdate.added] and
     * [LedgerUpdate.changed] in one database transaction, with its foreign key checks deferred to
     * the end of it.
     *
     * @param rows the stored rows the steps look through. Pass at least every row whose SMS arrived
     *   at [lookbackStart] or later, newer ones included, since a catch-up scan can add an older SMS
     *   after them (decision 2); older rows are skipped, and the order does not matter. They must not
     *   hold this SMS's own rows: to read an SMS again, [rebuild]. Rows kept set aside
     *   ([LedgerRow.keptAside]) are skipped too: they count nowhere, so no new row may repeat them or
     *   pair with them (decision 38). The app leaves them out of its query as well. So are rows you
     *   entered by hand ([LedgerEntry.isManual]): no SMS repeats them or pairs with them (decision 42).
     * @param rowId the id for the new row. The app chooses it, one above every id in use.
     * @param derivedId the id for the card side, used only when one is made. Not [rowId].
     * @param byHand what you set by hand on this SMS's row, kept from before when the SMS is
     *   added again. A new SMS has none.
     * @param derivedByHand the same for the card side derived from this SMS, if one is made.
     */
    fun add(
        sms: SmsTransaction,
        rows: List<LedgerRow>,
        rowId: Long,
        derivedId: Long,
        byHand: ByHand = ByHand.NONE,
        derivedByHand: ByHand = ByHand.NONE,
    ): LedgerUpdate {
        require(rowId != derivedId) { "A new row and its card side need different ids" }
        val inLookback = recentRows(rows, sms.receivedAt)
        require(inLookback.none { it.entry.id == rowId || it.entry.id == derivedId }) { "The ids for new rows are already in use" }
        require(inLookback.none { it.entry.rawSmsId == sms.rawSmsId }) { "This SMS is in the ledger already; rebuild to read it again" }
        val recent = inLookback.filter { !it.keptAside && !it.entry.isManual }
        val recentEntries = recent.map { it.entry }
        val txn = sms.txn

        // 1 and 2, then what you set by hand: your kind and your link.
        val match = matchAccount(sms.bank, txn.instrument, txn.accountDigits, context.accounts)
        val account = match.accountOrNull
        val decision = resolveKind(txn, account, context)
        val entry = LedgerEntry.fromParsed(rowId, sms.rawSmsId, sms.bank, txn, sms.receivedAt, account, decision.kind)
        var row = withHand(LedgerRow(entry, decision.reason, decision.sure, byHand = byHand))

        // 3. Checked whether or not you counted the row, so it keeps its duplicate record: what you
        // said changes only whether it counts (decision 37).
        val earlier = findDuplicate(row.entry, recentEntries)
        // An SMS stored after newer rows may repeat one of them. A sure match sets this SMS aside,
        // since the newer row already counts. A possible one is asked on the newer row, as it would
        // be had the two come in order, so a rebuild asks the same question and your answer still
        // fits it.
        val later = if (earlier != null) null else findLaterDuplicate(row.entry, recentEntries)
        val duplicate = earlier ?: later?.takeIf { it.sure }
        row = row.copy(duplicate = duplicate)
        val changed = mutableListOf<LedgerRow>()
        if (later != null && !later.sure) {
            val newer = rowWithId(recent, later.originalId)
            if (newer.duplicate == null) changed += newer.copy(duplicate = findDuplicate(newer.entry, listOf(row.entry)))
        }
        var pair: EntryPair? = null
        var leg: DerivedCardLeg? = null
        var refill: Refill? = null
        if (duplicate?.sure == true) {
            // A sure duplicate is set aside, and fills in the row it repeats.
            row = row.copy(entry = row.entry.copy(excluded = true))
            refillOriginal(duplicate.originalId, txn, recent, recentEntries)?.let { refilled ->
                refill = refilled.refill
                changed += refilled.rows
            }
        } else if (byHand.link == null) {
            // A possible duplicate stays in the ledger like any other row until you answer the review,
            // and a row you said does not count keeps its other side all the same (decision 37).
            // Rows you linked or unlinked by hand are nobody's other side.
            val candidates = recent.filter { it.byHand.link == null }
            // 4.
            pair = pairFor(row, candidates)
            val found = pair
            if (found != null) {
                val (mine, theirs) = found.linked()
                row = linkedRow(row, mine, found)
                changed += linkedRow(rowWithId(recent, theirs.id), theirs, found)
            } else {
                // 5.
                leg = deriveCardLeg(row.entry, decision, candidates.map { it.entry }, context, derivedId)
            }
        }
        val made = leg
        val added = if (made == null) listOf(row) else derivedRows(row, made, derivedByHand)
        // 6.
        return LedgerUpdate(added.map(::finish), changed.map(::finish), match, decision, duplicate, pair, leg, refill)
    }

    /**
     * [row] worked out again after you set something by hand on it, which the app has just saved in
     * [LedgerRow.byHand]: your kind, your link or unlink, and your category, and then why it waits
     * for review, which also follows whether you counted it ([counts]). An unlinked row that a
     * transfer or card bill pair gave its kind gets its kind from the kind rules again.
     *
     * A row kept set aside ([LedgerRow.keptAside]) stays set aside: your kind and category apply,
     * but whether it counts and its links wait until the pipeline makes the row again (decision 38).
     *
     * It changes this row only. Save it on both rows of a link you make or break, and [refresh]
     * both. What that frees or takes from other rows, a card side you unlinked, and a value you
     * clear, wait for the next [rebuild].
     */
    fun refresh(row: LedgerRow): LedgerRow = if (row.keptAside) setAside(row) else finish(withHand(row))

    /**
     * [row], which the pipeline no longer makes, kept for what you set on it (decisions 4 and 38):
     * its SMS is no longer a transaction (as after a parser update), or it is a card side no longer
     * made from its SMS. It is kept set aside ([LedgerRow.keptAside]): it counts nowhere, shows in
     * no list, waits for no review and is linked to nothing, with the reason as its kind reason
     * unless you set the kind. A link you made from it goes, as it would if the row were deleted;
     * the rest of what you set stays. The app keeps a row like this in place of deleting it, and
     * [rebuild] keeps it the same way until the pipeline makes the row again (the same SMS, and the
     * same card side or not), when it is worked out once more, with its id and what you set. When
     * you set nothing on it besides a link ([ByHand.setsMoreThanLink] is false), both delete it
     * instead.
     */
    fun setAside(row: LedgerRow): LedgerRow {
        val hand = if (row.byHand.link is HandLink.LinkedTo) row.byHand.copy(link = null) else row.byHand
        val aside = row.copy(
            entry = row.entry.copy(excluded = true, linkedId = null),
            kindReason = NO_LONGER_MADE,
            link = null,
            duplicate = null,
            byHand = hand,
            keptAside = true,
        )
        return finish(withHandKind(aside))
    }

    /**
     * [row] freed from its other side, because that row is now linked by hand to another one
     * (decision 39): your link on it is cleared, to nothing rather than to [HandLink.Unlinked], which
     * would be your word that it has no other side, and so is its current link. A kind the pair gave
     * it goes back to the kind rules, as in an unlink. Save it in the same edit as the new link, so
     * no row stays linked to a row that is linked elsewhere; the rebuild that follows may pair it
     * again.
     */
    fun freed(row: LedgerRow): LedgerRow {
        val loose = row.copy(byHand = row.byHand.copy(link = null))
        return if (loose.keptAside) setAside(loose) else finish(withHandKind(unlinked(loose)))
    }

    /**
     * True while the card side derived from [bankRow] is still made, once you changed something by
     * hand on the bank row: [add] derives one only for a bank credit you did not link or unlink by
     * hand, and [deriveCardLeg] only while its kind is a transfer between your accounts. When this
     * is false the card side is no longer made, and the edit treats it as the next rebuild will
     * (decision 37): set aside ([setAside]) when you set something on it besides a link, else gone.
     */
    fun keepsCardSide(bankRow: LedgerRow): Boolean = bankRow.byHand.link == null && bankRow.entry.kind == Kind.SELF_TRANSFER

    /**
     * A cash spend you entered with Quick add (decisions 20 and 42): a row of its own with no SMS,
     * in your cash account when you have exactly one. Its amount is what you typed, never a guess
     * (CLAUDE.md rule 3), and its category the one you chose. It counts like any spend, and you can
     * change its category, note and whether it counts like any other row's. [add] never takes it
     * as a duplicate, the row one repeats, or a pair side, and [rebuild] keeps it.
     *
     * @param id the row's id: the app chooses it, one above every id in use.
     * @param amountPaise what you typed, in paise, more than zero.
     * @param date the day you spent it.
     * @param enteredAt when you entered it. It stands where an SMS's arrival time would.
     * @param categoryKey the category you chose.
     */
    fun cashSpend(id: Long, amountPaise: Long, date: LocalDate, enteredAt: Instant, categoryKey: String): LedgerRow {
        require(amountPaise > 0) { "A cash spend is more than zero" }
        val cash = context.accounts.singleOrNull { it.type == AccountType.CASH && !it.archived }
        val entry = LedgerEntry(
            id = id,
            rawSmsId = null,
            bank = null,
            accountId = cash?.id,
            accountType = cash?.type,
            accountDigits = null,
            amountPaise = amountPaise,
            direction = Direction.DEBIT,
            kind = Kind.SPEND,
            date = date,
            receivedAt = enteredAt,
        )
        return finish(LedgerRow(entry, YOU_ENTERED_THIS, kindSure = true, byHand = ByHand(categoryKey = categoryKey)))
    }

    /** [row] with your link or unlink, then your kind (see [ByHand]). Whether you counted it changes only [counts]. */
    private fun withHand(row: LedgerRow): LedgerRow = withHandKind(withHandLink(row))

    private fun withHandLink(row: LedgerRow): LedgerRow = when (val link = row.byHand.link) {
        is HandLink.LinkedTo -> row.copy(entry = row.entry.copy(linkedId = link.id), link = RowLink(null, PairStrength.STRONG, YOU_LINKED))
        HandLink.Unlinked -> if (row.entry.linkedId == null) row else unlinked(row)
        null -> row
    }

    /** [row] with the kind you set, sure, with the reason "You set this"; as it is when you set none. */
    private fun withHandKind(row: LedgerRow): LedgerRow {
        val kind = row.byHand.kind ?: return row
        return row.copy(entry = row.entry.copy(kind = kind), kindReason = YOU_SET_THIS, kindSure = true)
    }

    /**
     * [row] with its link taken off. When the pair had given it its kind, a transfer or a card bill
     * payment, the kind rules decide the kind again from the row's own facts.
     */
    private fun unlinked(row: LedgerRow): LedgerRow {
        val bare = row.copy(entry = row.entry.copy(linkedId = null), link = null)
        val type = row.link?.type ?: return bare
        if (pairKindReason(type) == null) return bare
        val parsed = row.entry.asParsed() ?: return bare
        val decision = resolveKind(parsed, context.account(row.entry.accountId), context)
        return bare.copy(entry = bare.entry.copy(kind = decision.kind), kindReason = decision.reason, kindSure = decision.sure)
    }

    /**
     * The last step for every row the pipeline returns: its category, worked out again, then why it
     * waits for review. History waits for nothing (decision 8).
     */
    private fun finish(row: LedgerRow): LedgerRow {
        // Whether its card or account is one of yours comes first: a row that is not counts
        // nowhere, so it waits for no review (decision 26).
        val categorised = row.copy(notAdded = isNotAdded(row.entry, context.accounts), category = categoryOf(row))
        return categorised.copy(review = if (isHistory(categorised.entry)) emptySet() else reviewReasons(categorised))
    }

    /** True for a row dated before [historyBefore]. `?.` with `== true` is false when there is no cut-off. */
    private fun isHistory(entry: LedgerEntry): Boolean = historyBefore?.let { entry.date.isBefore(it) } == true

    /** The category you chose for [row], or else the categoriser's. Null for a kind that gets no category. */
    private fun categoryOf(row: LedgerRow): CategoryDecision? {
        val decided = categorise(row.entry) ?: return null
        val chosen = row.byHand.categoryKey ?: return decided
        return CategoryDecision(chosen, CategoryLayer.MANUAL, MANUAL_SCORE, YOU_CHOSE, needsReview = false, merchant = decided.merchant)
    }

    /** The categoriser's decision for [entry], or null for a kind that gets no category. */
    private fun categorise(entry: LedgerEntry): CategoryDecision? {
        if (!Categories.isCategorised(entry.kind)) return null
        val payee = Payee(entry.kind, entry.counterparty, entry.vpa, entry.channel)
        decided[payee]?.let { return it }
        val decision = categoriser.categorise(entry) ?: return null
        decided[payee] = decision
        return decision
    }

    /**
     * The whole ledger made again from [transactions], every SMS transaction there is (decision 3).
     * It runs [add] for each one on an empty ledger, in transaction-time order: by the time each
     * SMS arrived, so the result does not depend on the order they were stored in. The app runs it
     * in a worker when the rules' inputs change: an account added, changed or archived, your names
     * or UPI IDs changed, a parser upgrade that reads messages differently, or a restore.
     *
     * Each row keeps its id and what you set by hand (decision 4). [oldRows] are matched to the
     * transactions by the SMS they came from ([LedgerEntry.rawSmsId]): the SMS's own row, and the
     * card side derived from it ([LedgerEntry.derived]), so both rows of one message keep theirs
     * (decision 5). A row with no old row gets a new id, counting up from [nextId]. Two SMS that
     * arrived at the same moment go in the order of their ids, as [findDuplicate] expects of copies
     * of one SMS; new ones, whose ids are higher, come last.
     *
     * Three things keep what you set by hand where you set it (decisions 37 and 38):
     * - An SMS that was set aside because a newer row already counted the same money (it was stored
     *   late, see [findLaterDuplicate]) goes in right after that newer row's SMS when you set
     *   something on either row, or on the newer row's card side. In arrival order the older SMS
     *   would count instead, and the row you set things on would be set aside.
     * - A row the pipeline no longer makes, because its SMS is no longer a transaction or its card
     *   side is no longer made, stays, set aside ([setAside]), when you set something on it besides
     *   a link to another row (that link goes). Otherwise it goes.
     * - A link you made by hand to a row that goes, or is set aside, goes too, as the database
     *   clears it when that row is deleted; the rows are then worked out again without it, so the
     *   row that had it is free to pair again.
     *
     * A row you entered by hand ([LedgerEntry.isManual]) has no SMS, so the rebuild keeps it as it
     * is, with what you set on it (decision 42): only its links follow the rule above, and its
     * category and review reasons are worked out again like every row's. It is never a duplicate,
     * the row one repeats, or one side of a pair the rules find.
     *
     * The app saves the result in one database transaction, with its foreign key checks deferred
     * to the end of it: save [Rebuilt.rows] over the stored rows with the same ids, insert the
     * others, and delete [Rebuilt.removedIds].
     *
     * @param transactions every SMS transaction, each SMS once, in any order.
     * @param oldRows the rows stored now: for their ids and what you set on them, and the rows you
     *   entered by hand, to keep. Empty for a first build. At most one row per SMS, and one card side.
     * @param nextId the id for the first new row: above every id in use, so above every id in [oldRows].
     */
    fun rebuild(transactions: List<SmsTransaction>, oldRows: List<LedgerRow> = emptyList(), nextId: Long = 1): Rebuilt {
        require(transactions.distinctBy { it.rawSmsId }.size == transactions.size) { "Each SMS goes in once" }
        require(oldRows.all { it.entry.id < nextId }) { "New ids must start above every id in use" }
        require(oldRows.distinctBy { it.entry.id }.size == oldRows.size) { "Two old rows have the same id" }
        // `partition` splits a list in two: the rows you entered by hand, and the rows from SMS.
        val (manual, fromSms) = oldRows.partition { it.entry.isManual }
        val smsRowIds = fromSms.map { it.entry.id }.toSet()

        var old = fromSms
        var yours = manual
        while (true) {
            val rows = build(transactions, old, nextId)
            val entered = yours.map(::keptAsEntered)
            // The old rows this pass does not make: their SMS is no longer a transaction, or no card
            // side is made for it now. A link you made to one goes. Each pass drops at least one
            // link, so this loop ends.
            val notMade = smsRowIds - rows.map { it.entry.id }.toSet()
            val dangling = (rows + entered).filter { it.handLinkedId in notMade }.map { it.entry.id }.toSet()
            if (dangling.isEmpty()) {
                // Filtered after setAside: a row you only linked to another row keeps nothing once that link goes.
                val kept = old.filter { it.entry.id in notMade }.map(::setAside).filter { it.byHand.setsMoreThanLink }
                return Rebuilt(rows + entered + kept, notMade - kept.map { it.entry.id }.toSet())
            }
            // A function inside a function, used on both lists below.
            fun withoutDanglingLink(row: LedgerRow) = if (row.entry.id in dangling) row.copy(byHand = row.byHand.copy(link = null)) else row
            old = old.map(::withoutDanglingLink)
            yours = yours.map(::withoutDanglingLink)
        }
    }

    /**
     * A row you entered by hand, as a rebuild keeps it: as it is, linked only where you linked it,
     * with your kind, and with its category and review reasons worked out again (decision 42).
     */
    private fun keptAsEntered(row: LedgerRow): LedgerRow =
        finish(withHand(row.copy(entry = row.entry.copy(linkedId = null), link = null)))

    /** One pass of [rebuild]: every transaction added to an empty ledger, in [rebuildOrder], keeping each old row's id and what you set on it. */
    private fun build(transactions: List<SmsTransaction>, oldRows: List<LedgerRow>, nextId: Long): List<LedgerRow> {
        // `associateBy` makes a map from each row's SMS to the row, like Object.fromEntries in JavaScript.
        val ownRows = oldRows.filter { !it.entry.derived }.associateBy(::smsOf)
        val cardSides = oldRows.filter { it.entry.derived }.associateBy(::smsOf)
        require(ownRows.size + cardSides.size == oldRows.size) { "An SMS has two old rows of the same sort" }

        val builder = LedgerBuilder(this, nextId)
        for (sms in rebuildOrder(transactions, ownRows, oldRows)) {
            val own = ownRows[sms.rawSmsId]
            val card = cardSides[sms.rawSmsId]
            builder.add(sms, own?.entry?.id, card?.entry?.id, own?.byHand ?: ByHand.NONE, card?.byHand ?: ByHand.NONE)
        }
        return builder.rows
    }

    /**
     * [transactions] in the order [rebuild] adds them: by the time each SMS arrived, then by the
     * kept id of its row ([ownRows], each SMS's own old row), new ones last. An older SMS set aside
     * as a sure duplicate of a newer row goes right after that row's SMS instead when either row,
     * or the newer row's card side, carries something you set (see [rebuild]): the stored direction
     * of the pair stays (decision 37). The record of the pair itself is found again, never copied.
     */
    private fun rebuildOrder(transactions: List<SmsTransaction>, ownRows: Map<Long, LedgerRow>, oldRows: List<LedgerRow>): List<SmsTransaction> {
        val byTime = transactions.sortedWith(
            compareBy<SmsTransaction>({ it.receivedAt }, { ownRows[it.rawSmsId]?.entry?.id ?: Long.MAX_VALUE }, { it.rawSmsId }),
        )
        val smsIds = transactions.map { it.rawSmsId }.toSet()
        val byId = oldRows.associateBy { it.entry.id }
        val cardSides = oldRows.filter { it.entry.derived }.associateBy(::smsOf)
        // Each older SMS that waits, with the SMS of the newer row it repeats.
        val waitsFor = HashMap<Long, Long>()
        for (row in ownRows.values) {
            val duplicate = row.duplicate ?: continue
            val newer = byId[duplicate.originalId] ?: continue
            val newerSms = smsOf(newer)
            val laterOriginal = duplicate.sure && !newer.entry.derived && isBefore(row.entry, newer.entry) && newerSms in smsIds
            // `listOfNotNull` leaves out the card side when the newer row has none.
            val yours = listOfNotNull(row, newer, cardSides[newerSms]).any { it.byHand != ByHand.NONE }
            if (laterOriginal && yours) waitsFor[smsOf(row)] = newerSms
        }
        if (waitsFor.isEmpty()) return byTime

        // `groupBy` makes a map from each newer SMS to the SMS that wait for it, in arrival order.
        val followers = byTime.filter { it.rawSmsId in waitsFor }.groupBy { waitsFor.getValue(it.rawSmsId) }
        val ordered = ArrayList<SmsTransaction>(byTime.size)
        // A function inside a function: it places an SMS, then the ones waiting for it, and theirs.
        fun place(sms: SmsTransaction) {
            ordered += sms
            followers[sms.rawSmsId]?.forEach { place(it) }
        }
        for (sms in byTime) if (sms.rawSmsId !in waitsFor) place(sms)
        return ordered
    }

    /**
     * The rows whose SMS arrived at [lookbackStart] or later, newer ones included. It goes by when
     * each SMS arrived, never by the order rows were stored in, so an older message that a catch-up
     * scan stores late hides no newer row (decision 2).
     */
    private fun recentRows(rows: List<LedgerRow>, now: Instant): List<LedgerRow> {
        val start = lookbackStart(now)
        return rows.filter { !it.entry.receivedAt.isBefore(start) }
    }

    /** The rows [refillOriginal] changed, the original first, and how it was decided again. */
    private class Refilled(val refill: Refill, val rows: List<LedgerRow>)

    /**
     * Gives the row [originalId] what only its duplicate [duplicateTxn] knew, such as the payer's
     * UPI ID or the account digits, and decides its kind again (see [fillFromDuplicate]), unless you
     * set it by hand. A row with no account matches again with the new digits. Then it looks for its
     * other side among [recent], because its new account or kind may find the pair it missed. A row
     * already linked keeps what it has, and so does a derived row, which has no SMS of its own; a
     * row you unlinked by hand is filled in but stays unlinked. Null when nothing changes.
     */
    private fun refillOriginal(
        originalId: Long,
        duplicateTxn: ParsedTransaction,
        recent: List<LedgerRow>,
        recentEntries: List<LedgerEntry>,
    ): Refilled? {
        val original = rowWithId(recent, originalId)
        val entry = original.entry
        if (entry.derived || entry.linkedId != null) return null
        val bank = entry.bank ?: return null
        val parsed = entry.asParsed() ?: return null
        val filled = fillFromDuplicate(parsed, duplicateTxn) ?: return null
        val match = if (entry.accountId == null) matchAccount(bank, filled.instrument, filled.accountDigits, context.accounts) else null
        val account = if (match != null) match.accountOrNull else context.account(entry.accountId)
        val decision = resolveKind(filled, account, context)
        var updated = withHand(
            original.copy(
                entry = entry.copy(
                    accountId = account?.id,
                    accountType = account?.type,
                    accountDigits = filled.accountDigits,
                    counterparty = filled.counterparty,
                    vpa = filled.vpa,
                    hints = filled.hints,
                    kind = decision.kind,
                ),
                kindReason = decision.reason,
                kindSure = decision.sure,
            ),
        )
        val pair = if (original.byHand.link == null) pairFor(updated, recent.filter { it.byHand.link == null }) else null
        val otherSide = mutableListOf<LedgerRow>()
        if (pair != null) {
            val (mine, theirs) = pair.linked()
            updated = linkedRow(updated, mine, pair)
            otherSide += linkedRow(rowWithId(recent, theirs.id), theirs, pair)
        }
        return Refilled(Refill(originalId, match, decision, pair), listOf(updated) + otherSide)
    }

    /**
     * The other side of [row] among [candidates], as [findPair] chooses it, but never a pair that
     * would change a kind you set by hand on either row: such a candidate is left out and the search
     * runs again. Null when nothing pairs.
     */
    private fun pairFor(row: LedgerRow, candidates: List<LedgerRow>): EntryPair? {
        var left = candidates
        var pair = findPair(row.entry, left.map { it.entry }, context)
        while (pair != null && !keepsHandKinds(pair, row, rowWithId(left, pair.match.id))) {
            val ruledOut = pair.match.id
            left = left.filter { it.entry.id != ruledOut }
            pair = findPair(row.entry, left.map { it.entry }, context)
        }
        return pair
    }

    /** False when [pair] would give [mine] or [theirs] a kind other than the one you set by hand. */
    private fun keepsHandKinds(pair: EntryPair, mine: LedgerRow, theirs: LedgerRow): Boolean {
        val kind = pair.kind ?: return true
        return listOf(mine, theirs).all { it.byHand.kind == null || it.byHand.kind == kind }
    }

    /**
     * [row] once [pair] linked it, as [linked]. A pair that sets the kind, a transfer or a card bill,
     * also makes the kind sure and gives its reason, unless the row already had that kind for sure.
     * A weak pair is a question about the link, not about the kind.
     */
    private fun linkedRow(row: LedgerRow, linked: LedgerEntry, pair: EntryPair): LedgerRow {
        // The pair's kind reason when the pair changes the kind or makes a guessed one sure, else null.
        val newReason = pairKindReason(pair.type)?.takeIf { linked.kind != row.entry.kind || !row.kindSure }
        return row.copy(
            entry = linked,
            kindReason = newReason ?: row.kindReason,
            kindSure = row.kindSure || newReason != null,
            link = RowLink(pair.type, pair.strength, pair.reason),
        )
    }

    /** The kind reason a pair of this type gives both rows, or null when each row keeps its own kind. */
    private fun pairKindReason(type: PairType): String? = when (type) {
        PairType.TRANSFER -> "Moved between two of your accounts, linked with the other side"
        PairType.CARD_BILL -> "A credit card bill paid, the bank's side linked with the card's side"
        PairType.ATM_REVERSAL, PairType.REVERSAL -> null
    }

    /**
     * The bank credit [bankRow] linked with its derived card side, then the card side itself, with
     * what you set on it, [cardByHand]. It takes your kind, but it always stays linked with its bank
     * row: unlink the bank row to be rid of it.
     */
    private fun derivedRows(bankRow: LedgerRow, leg: DerivedCardLeg, cardByHand: ByHand): List<LedgerRow> {
        val bankSide = bankRow.copy(
            entry = leg.bankCredit,
            link = RowLink(null, PairStrength.STRONG, "No SMS reports the card's side of this money, so Kanakku made that row and linked it here"),
        )
        val cardSide = LedgerRow(
            entry = leg.cardDebit,
            kindReason = "Moved from this card into your bank account. No SMS reports this side, so Kanakku made it from the account's SMS",
            kindSure = true,
            link = RowLink(null, PairStrength.STRONG, "Made by Kanakku from the bank account's SMS, and linked with it"),
            byHand = cardByHand,
        )
        return listOf(bankSide, withHandKind(cardSide))
    }

    // A companion object holds what belongs to the class rather than to one pipeline, like a static
    // field in a JavaScript class: call it as LedgerPipeline.lookbackStart(...).
    companion object {
        /**
         * How far back, by the time each SMS arrived, the steps look for duplicates and other sides
         * (decision 2). Longer than every window the duplicate and pairing rules use. The longest is
         * a reversal's 30 calendar days after the payment's date, which can span a little over 31
         * days by the clock: from early on the payment's day to an alert just after midnight at the
         * end of the 30th day.
         */
        val LOOKBACK: Duration = Duration.ofDays(32)

        /**
         * The earliest arrival time a row needs for [add] to look at it, for an SMS that arrived at
         * [receivedAt]: [LOOKBACK] before it. The app loads the rows whose SMS arrived at this time
         * or later, newer ones included, so a message a catch-up scan stores late still sees them.
         */
        fun lookbackStart(receivedAt: Instant): Instant = receivedAt.minus(LOOKBACK)

        /**
         * The first day that is not history, for a first scan on [firstScanDay]: the first day of
         * the month before it (decision 8). A first scan on 24 November makes every row dated
         * before 1 October history, so the review inbox starts with last month and this one.
         */
        fun historyStart(firstScanDay: LocalDate): LocalDate = firstScanDay.withDayOfMonth(1).minusMonths(1)
    }
}

/**
 * A ledger made again by [LedgerPipeline.rebuild], for the app to save in one database transaction:
 * save [rows] over the stored rows with the same ids, insert the others, and delete [removedIds].
 *
 * @property rows every row, in the order the rebuild added their SMS, each derived row right after
 *   its bank row, then the rows kept, set aside, because their SMS is no longer a transaction.
 * @property removedIds ids of the rows passed in that no SMS makes any more and that keep nothing
 *   you set (a link you made from one goes with it): the row of an SMS that is no longer a
 *   transaction, or a card side that is no longer made, such as after you unlinked its bank row.
 *   No row in [rows] keeps a link to one of them.
 */
data class Rebuilt(val rows: List<LedgerRow>, val removedIds: Set<Long>)

/** The kind reason of a row whose kind you set by hand. */
private const val YOU_SET_THIS = "You set this"

/** The kind reason of a row kept, set aside, for what you set on it ([LedgerPipeline.setAside]). */
private const val NO_LONGER_MADE =
    "Kanakku no longer makes this row from its SMS, so it counts nowhere. It is kept for what you set on it"

/** The kind reason of a cash spend you entered ([LedgerPipeline.cashSpend]). */
private const val YOU_ENTERED_THIS = "You entered this cash spend"

/** The link reason of a row you linked by hand. */
private const val YOU_LINKED = "You linked these"

/** The category reason of a row whose category you chose. */
private const val YOU_CHOSE = "You chose this category"

/** The score of a category you chose: as sure as a rule. */
private const val MANUAL_SCORE = 1.0

/** The SMS of [row], a row read from one: never a row you entered by hand, which [LedgerPipeline.rebuild] keeps apart. */
private fun smsOf(row: LedgerRow): Long = row.entry.rawSmsId ?: error("A row you entered by hand has no SMS")

/** The row with [id] among [rows], which the steps found it in. */
private fun rowWithId(rows: List<LedgerRow>, id: Long): LedgerRow = rows.first { it.entry.id == id }

/** The id of the row you linked this row to by hand, or null. `as?` gives null when the link is not a LinkedTo. */
private val LedgerRow.handLinkedId: Long? get() = (byHand.link as? HandLink.LinkedTo)?.id

/**
 * The row's facts as a parsed transaction, for the rules that read one: [resolveKind] and
 * [fillFromDuplicate]. A row keeps every field they read. It does not keep how the SMS gave its
 * date, which no ledger rule reads, so that is written as [DateSource.SMS_TEXT]. Null for a row
 * with no instrument, which only a row entered by hand lacks.
 */
private fun LedgerEntry.asParsed(): ParsedTransaction? {
    val instrument = instrument ?: return null
    return ParsedTransaction(
        instrument = instrument,
        accountDigits = accountDigits,
        amountPaise = amountPaise,
        direction = direction,
        channel = channel,
        counterparty = counterparty,
        vpa = vpa,
        reference = reference,
        date = date,
        dateSource = DateSource.SMS_TEXT,
        balancePaise = balancePaise,
        availableLimitPaise = availableLimitPaise,
        hints = hints,
    )
}
