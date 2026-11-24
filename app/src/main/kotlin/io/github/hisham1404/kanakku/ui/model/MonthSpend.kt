package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.ui.format.monthName
import io.github.hisham1404.kanakku.ui.format.monthShortName
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/** Which way this month runs against last month by the same day. */
enum class Pace {
    Less,
    More,
    Same,
}

/**
 * This month's spend against last month's, as Home's hero and both spendlines show it
 * (design kit 7).
 *
 * @property today the day the figures run to.
 * @property monthName "November".
 * @property previousMonthName "October".
 * @property spentPaise spend so far this month: spend and fees, less refunds. The hero shows it
 * in whole rupees.
 * @property previousByTodayPaise last month's spend by the same day, or null when the ledger has
 * nothing for last month.
 * @property previousMonthTotalPaise last month's whole spend, or null likewise.
 * @property spendline the two running totals the chart draws.
 */
data class MonthSpend(
    val today: LocalDate,
    val monthName: String,
    val previousMonthName: String,
    val spentPaise: Long,
    val previousByTodayPaise: Long?,
    val previousMonthTotalPaise: Long?,
    val spendline: SpendlineData,
) {
    /**
     * How much more this month has spent than last month had by the same day: below zero means
     * less. Null when there is nothing to compare with.
     */
    val paceDifferencePaise: Long?
        get() = previousByTodayPaise?.let { spentPaise - it }

    /** How far apart the two months are by today, without a sign: the "₹757" in "₹757 less". */
    val paceAmountPaise: Long?
        get() = paceDifferencePaise?.let { abs(it) }

    /**
     * Which way the month runs, as the screens say it. The pace line shows whole rupees, so a
     * gap under ₹1 reads as [Pace.Same]. Null when there is nothing to compare with.
     */
    val pace: Pace?
        get() {
            val difference = paceDifferencePaise ?: return null
            return when {
                difference <= -100 -> Pace.Less
                difference >= 100 -> Pace.More
                else -> Pace.Same
            }
        }
}

/**
 * Works out [MonthSpend] for the month [today] falls in.
 *
 * @param previousMonthCumulative last month's running spend, from [LedgerSource.cumulativeSpend].
 */
fun buildMonthSpend(
    transactions: List<LedgerTransaction>,
    previousMonthCumulative: List<Long>,
    today: LocalDate,
): MonthSpend {
    val month = YearMonth.from(today)
    val current = cumulativeSpend(transactions, month, lastDay = today.dayOfMonth)
    // Last month may be shorter (31 March against 28 February): then compare with its last day.
    val sameDayIndex = minOf(today.dayOfMonth, previousMonthCumulative.size) - 1
    val previousMonthDay = today.minusMonths(1)
    return MonthSpend(
        today = today,
        monthName = monthName(today),
        previousMonthName = monthName(previousMonthDay),
        spentPaise = current.lastOrNull() ?: 0,
        previousByTodayPaise = previousMonthCumulative.getOrNull(sameDayIndex),
        previousMonthTotalPaise = previousMonthCumulative.lastOrNull(),
        spendline = SpendlineData(
            currentMonthPaise = current,
            previousMonthPaise = previousMonthCumulative,
            daysInMonth = month.lengthOfMonth(),
            monthShortName = monthShortName(today),
            previousMonthName = monthName(previousMonthDay),
        ),
    )
}
