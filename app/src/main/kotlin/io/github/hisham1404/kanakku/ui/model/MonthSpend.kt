package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.ui.format.monthLabel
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
 * A month's spend against the month before, as Home's hero and both spendlines show it
 * (design kit 7): this month by today, or a past month you picked (decision 17) in full.
 *
 * @property today the day the figures run to: today, or a past month's last day.
 * @property isPast true for a past month: it is over, so the screens say "in October" rather
 * than "by this day in October", and the spendline has no today's dot.
 * @property monthName "November", or "December 2025" for a month in another year.
 * @property previousMonthName "October".
 * @property spentPaise spend so far this month: spend and fees, less refunds. The hero shows it
 * in whole rupees.
 * @property previousByTodayPaise last month's spend by the same day (for a past month, all of
 * it), or null when the ledger has nothing for last month.
 * @property previousMonthTotalPaise last month's whole spend, or null likewise.
 * @property spendline the two running totals the chart draws.
 */
data class MonthSpend(
    val today: LocalDate,
    val isPast: Boolean,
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
 * Works out [MonthSpend] for [month]: the month [today] falls in, by today, or a past month to
 * its last day (decision 17).
 *
 * @param previousMonthCumulative the running spend of the month before [month], from
 * [LedgerSource.cumulativeSpend].
 */
fun buildMonthSpend(
    transactions: List<LedgerTransaction>,
    previousMonthCumulative: List<Long>,
    today: LocalDate,
    month: YearMonth = YearMonth.from(today),
): MonthSpend {
    val isPast = month < YearMonth.from(today)
    val runsTo = if (isPast) month.atEndOfMonth() else today
    val current = cumulativeSpend(transactions, month, lastDay = runsTo.dayOfMonth)
    // Last month may be shorter (31 March against 28 February): then compare with its last day.
    // A past month is over, so it is compared with the whole month before it.
    val sameDayIndex = if (isPast) previousMonthCumulative.size - 1 else minOf(runsTo.dayOfMonth, previousMonthCumulative.size) - 1
    val previousMonth = month.minusMonths(1)
    return MonthSpend(
        today = runsTo,
        isPast = isPast,
        monthName = monthLabel(month, today),
        previousMonthName = monthLabel(previousMonth, today),
        spentPaise = current.lastOrNull() ?: 0,
        previousByTodayPaise = previousMonthCumulative.getOrNull(sameDayIndex),
        previousMonthTotalPaise = previousMonthCumulative.lastOrNull(),
        spendline = SpendlineData(
            currentMonthPaise = current,
            previousMonthPaise = previousMonthCumulative,
            daysInMonth = month.lengthOfMonth(),
            monthShortName = monthShortName(runsTo),
            previousMonthName = monthLabel(previousMonth, today),
            endsToday = !isPast,
        ),
    )
}
