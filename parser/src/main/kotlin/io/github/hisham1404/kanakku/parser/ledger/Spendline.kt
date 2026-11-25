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
 * The spendline for [month] from [rows]: each row adds what [spendPaise] says, the one rule for
 * spend (decision 40), on its own [LedgerEntry.date], so a card spend counts on the day of the
 * purchase, not the day the bill is paid. [countCashWithdrawals] is the app's setting "Count cash
 * withdrawals as spending", on by default (decision 20).
 *
 * Rows dated in other months are skipped, but they may be passed: a refund's linked row is looked
 * up by id among all of [rows]. Pass the rows that this month's refunds link to, even from an
 * earlier month, so an ATM reversal on the 2nd finds a withdrawal made on the 31st.
 */
fun spendline(month: YearMonth, rows: List<LedgerRow>, countCashWithdrawals: Boolean = true): Spendline {
    val byId = rows.associateBy { it.entry.id }
    val perDay = LongArray(month.lengthOfMonth())
    for (row in rows) {
        val entry = row.entry
        if (YearMonth.from(entry.date) != month) continue
        val linked = entry.linkedId?.let { byId[it] }
        perDay[entry.date.dayOfMonth - 1] += spendPaise(row, linked, countCashWithdrawals)
    }
    val cumulative = mutableListOf<Long>()
    var total = 0L
    for (paise in perDay) {
        total += paise
        cumulative += total
    }
    return Spendline(month, cumulative, total)
}
