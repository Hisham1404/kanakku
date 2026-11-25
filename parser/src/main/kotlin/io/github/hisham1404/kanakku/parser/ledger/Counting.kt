package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.TxnHint

/**
 * Why a row counts nowhere: not in spend, not in any sum and not in the review inbox (decision 40).
 * Lists hide the first two and show the last two muted, with [reason].
 *
 * @property reason plain words for the app to show beside a muted row.
 */
enum class LeftOut(val reason: String) {
    /** Kept, set aside, for what you set on it, while the pipeline no longer makes it (decision 38). */
    KEPT_ASIDE("Kanakku no longer makes this row from its SMS"),

    /** A sure duplicate the pipeline set aside: the alert it repeats counts the money (decision 37). */
    DUPLICATE("The same money as another alert"),

    /** You said it does not count. */
    BY_YOU("You said this does not count"),

    /** Its SMS names a card or account that is not one of yours, or one you archived (decision 26). */
    NOT_ADDED("Card or account not added"),
}

/**
 * Why [row] counts nowhere, or null when it counts. The first that applies wins:
 *
 * 1. A row kept set aside ([LedgerRow.keptAside]) never counts, whatever you said (decision 38).
 * 2. "Counted" by hand ([ByHand.counted] true) counts any other row, a duplicate you say is a
 *    payment of its own included (decision 37).
 * 3. A sure duplicate the pipeline set aside ([LedgerEntry.excluded]) does not count.
 * 4. "Not counted" by hand leaves the row out, and changes nothing else (decision 37).
 * 5. A row whose card or account is not added ([LedgerRow.notAdded]) does not count (decision 26).
 */
fun leftOut(row: LedgerRow): LeftOut? =
    leftOut(keptAside = row.keptAside, countedByHand = row.byHand.counted, excluded = row.entry.excluded, notAdded = row.notAdded)

/**
 * [leftOut] from the four things it reads: [LedgerRow.keptAside], [ByHand.counted],
 * [LedgerEntry.excluded] and [LedgerRow.notAdded]. For a caller that has only those, such as the
 * app's data check, which reads flags and counts, never amounts or names.
 */
fun leftOut(keptAside: Boolean, countedByHand: Boolean?, excluded: Boolean, notAdded: Boolean): LeftOut? = when {
    keptAside -> LeftOut.KEPT_ASIDE
    countedByHand == true -> null
    excluded -> LeftOut.DUPLICATE
    countedByHand == false -> LeftOut.BY_YOU
    notAdded -> LeftOut.NOT_ADDED
    else -> null
}

/** Whether [row] counts anywhere: in spend, in sums and in the review inbox ([leftOut] is null). */
fun counts(row: LedgerRow): Boolean = leftOut(row) == null

/**
 * Whether lists show [row] (decision 40): every row but a sure duplicate set aside and a row kept
 * set aside. A row left out by you, or because its card or account is not added, is shown muted,
 * with [leftOut]'s reason.
 */
fun showsInLists(row: LedgerRow): Boolean = when (leftOut(row)) {
    LeftOut.KEPT_ASIDE, LeftOut.DUPLICATE -> false
    LeftOut.BY_YOU, LeftOut.NOT_ADDED, null -> true
}

/**
 * How much [row] adds to spend (decision 40): its amount, minus its amount for a refund, or 0.
 * Every spend sum goes through this, the [spendline] included.
 *
 * - A row that does not count ([counts]) adds nothing, and neither does an amount with no rupee
 *   value ([TxnHint.INR_AMOUNT_MISSING]) until it gets one.
 * - [Kind.SPEND] and [Kind.FEE] add their amount.
 * - [Kind.CASH_WITHDRAWAL] adds its amount while [countCashWithdrawals] is on (the setting "Count
 *   cash withdrawals as spending", decision 20), or when you counted the row by hand.
 * - [Kind.REFUND] takes its amount off, except money back for a payment that never counted: a
 *   refund linked to a [Kind.SELF_TRANSFER], [Kind.CARD_PAYMENT] or [Kind.INVESTMENT], such as a
 *   card bill payment that failed (see [PairType.REVERSAL]). Money back from an ATM counts only
 *   when the cash it gives back counts: the withdrawal it is linked to counts in spend, or, linked
 *   to nothing (a partial or late reversal), the cash setting is on. You counting the refund by
 *   hand counts it too. So a withdrawal and its reversal net to the cash you kept, or both count
 *   nothing.
 * - [Kind.SELF_TRANSFER], [Kind.CARD_PAYMENT], [Kind.INVESTMENT] and [Kind.INCOME] add nothing.
 *
 * @param linked the row [row] is linked to ([LedgerEntry.linkedId]), if known. Only a refund reads it.
 */
fun spendPaise(row: LedgerRow, linked: LedgerRow?, countCashWithdrawals: Boolean): Long {
    val entry = row.entry
    if (!counts(row) || TxnHint.INR_AMOUNT_MISSING in entry.hints) return 0
    val countedByHand = row.byHand.counted == true
    return when (entry.kind) {
        Kind.SPEND, Kind.FEE -> entry.amountPaise
        Kind.CASH_WITHDRAWAL -> if (countCashWithdrawals || countedByHand) entry.amountPaise else 0
        Kind.REFUND -> if (refundCounts(row, linked, countCashWithdrawals)) -entry.amountPaise else 0
        Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT, Kind.INCOME -> 0
    }
}

/** Whether the refund [refund] takes its amount off spend, by the rules of [spendPaise]. */
private fun refundCounts(refund: LedgerRow, linked: LedgerRow?, countCashWithdrawals: Boolean): Boolean {
    val linkedKind = linked?.entry?.kind
    // Money back for a payment that never counted counts nothing either.
    if (linkedKind == Kind.SELF_TRANSFER || linkedKind == Kind.CARD_PAYMENT || linkedKind == Kind.INVESTMENT) return false
    if (refund.byHand.counted == true) return true
    return when {
        // Money back from an ATM counts when the withdrawal it gives back counts in spend.
        linked != null && linkedKind == Kind.CASH_WITHDRAWAL -> spendPaise(linked, null, countCashWithdrawals) != 0L
        linked == null && isAtmMoneyBack(refund.entry) -> countCashWithdrawals
        else -> true
    }
}
