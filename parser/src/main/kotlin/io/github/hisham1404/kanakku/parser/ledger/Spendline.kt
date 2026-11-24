package io.github.hisham1404.kanakku.parser.ledger

import java.time.YearMonth

/**
 * A month's spendline: how much you had spent by the end of each day.
 *
 * @property cumulativePaise one value per day of the month, index 0 for the 1st: the spending from
 *   the 1st up to and including that day. Refunds can make it go down.
 * @property totalPaise the month's spending, the last value of [cumulativePaise].
 */
data class Spendline(val month: YearMonth, val cumulativePaise: List<Long>, val totalPaise: Long)

/**
 * The spendline for [month] from [entries].
 *
 * - [Kind.SPEND] and [Kind.FEE] add their amount and [Kind.REFUND] takes its amount off, except
 *   money back for a payment that never counted: a refund linked to a [Kind.SELF_TRANSFER],
 *   [Kind.CARD_PAYMENT] or [Kind.INVESTMENT], such as a card bill payment that failed (see
 *   [PairType.REVERSAL]), counts nothing.
 * - [Kind.CASH_WITHDRAWAL] adds its amount only when [countCashWithdrawals] is true: the app's
 *   setting "count cash withdrawals as spending", on by default. Money back from an ATM follows the
 *   same setting: a refund linked to a cash withdrawal, and one that is money back from an ATM and
 *   linked to nothing, such as a partial or late reversal. So with the setting off, neither a
 *   withdrawal nor its reversal ever counts, and with it on they net to the cash you kept.
 * - [Kind.SELF_TRANSFER], [Kind.CARD_PAYMENT], [Kind.INVESTMENT] and [Kind.INCOME] never count,
 *   and neither does an excluded row.
 * - A row counts on its own [LedgerEntry.date], so a card spend counts on the day of the purchase,
 *   not the day the bill is paid.
 *
 * Rows dated in other months are skipped, but they may be passed: a refund's linked row is looked
 * up by id among all of [entries]. Pass the rows that this month's refunds link to, even from an
 * earlier month, so an ATM reversal on the 2nd finds a withdrawal made on the 31st.
 */
fun spendline(month: YearMonth, entries: List<LedgerEntry>, countCashWithdrawals: Boolean = true): Spendline {
    val byId = entries.associateBy { it.id }
    val perDay = LongArray(month.lengthOfMonth())
    for (entry in entries) {
        if (YearMonth.from(entry.date) != month) continue
        val linked = entry.linkedId?.let { byId[it] }
        perDay[entry.date.dayOfMonth - 1] += spendingPaise(entry, linked, countCashWithdrawals)
    }
    val cumulative = mutableListOf<Long>()
    var total = 0L
    for (paise in perDay) {
        total += paise
        cumulative += total
    }
    return Spendline(month, cumulative, total)
}

/**
 * How much one row adds to spending, by the rules of [spendline]: its amount, minus its amount for
 * a refund, or 0. [linked] is the row it is linked to, if known.
 */
internal fun spendingPaise(entry: LedgerEntry, linked: LedgerEntry?, countCashWithdrawals: Boolean): Long {
    if (entry.excluded) return 0
    return when (entry.kind) {
        Kind.SPEND, Kind.FEE -> entry.amountPaise
        Kind.CASH_WITHDRAWAL -> if (countCashWithdrawals) entry.amountPaise else 0
        Kind.REFUND -> refundPaise(entry, linked, countCashWithdrawals)
        Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT, Kind.INCOME -> 0
    }
}

/** What a refund takes off spending, by the rules of [spendline]: its amount, or nothing. */
private fun refundPaise(refund: LedgerEntry, linked: LedgerEntry?, countCashWithdrawals: Boolean): Long {
    val linkedKind = linked?.kind
    // Money back for a payment that never counted counts nothing either.
    if (linkedKind == Kind.SELF_TRANSFER || linkedKind == Kind.CARD_PAYMENT || linkedKind == Kind.INVESTMENT) return 0
    // Money back from an ATM follows the cash setting, whether or not it found its withdrawal.
    val cashBack = linkedKind == Kind.CASH_WITHDRAWAL || (linked == null && isAtmMoneyBack(refund))
    return if (cashBack && !countCashWithdrawals) 0 else -refund.amountPaise
}
