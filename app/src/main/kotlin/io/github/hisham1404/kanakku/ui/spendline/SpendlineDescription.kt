package io.github.hisham1404.kanakku.ui.spendline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.format.formatMoney
import io.github.hisham1404.kanakku.ui.format.longDate
import io.github.hisham1404.kanakku.ui.model.MonthSpend
import io.github.hisham1404.kanakku.ui.model.Pace

/**
 * The spendline in one sentence for screen readers, the same on Home and Insights:
 * "Spendline: ₹43,842 spent by today, 23 November, ₹757 less than by 23 October. October ended
 * at ₹54,880."
 *
 * It always holds the real amounts: while amounts are hidden, [Spendline] says "Spendline:
 * amounts hidden" in its place.
 *
 * `@ReadOnlyComposable` marks a composable function that only reads (strings here) and draws
 * nothing, so Compose can call it more cheaply.
 */
@Composable
@ReadOnlyComposable
fun spendlineDescription(monthSpend: MonthSpend): String {
    val spent = formatMoney(monthSpend.spentPaise, wholeRupees = true).text
    val today = longDate(monthSpend.today)
    val pace = monthSpend.pace
    val gap = monthSpend.paceAmountPaise
    val previousTotal = monthSpend.previousMonthTotalPaise
    // A past month you picked (decision 17) is over: "₹54,880 spent in October".
    if (monthSpend.isPast) {
        return if (previousTotal == null) {
            stringResource(R.string.spendline_description_past_alone, spent, monthSpend.monthName)
        } else {
            stringResource(
                R.string.spendline_description_past,
                spent,
                monthSpend.monthName,
                monthSpend.previousMonthName,
                formatMoney(previousTotal, wholeRupees = true).text,
            )
        }
    }
    if (pace == null || gap == null || previousTotal == null) {
        return stringResource(R.string.spendline_description_alone, spent, today)
    }
    val sameDayLastMonth = longDate(monthSpend.today.minusMonths(1))
    val previousMonth = monthSpend.previousMonthName
    val previousEnded = formatMoney(previousTotal, wholeRupees = true).text
    val gapText = formatMoney(gap, wholeRupees = true).text
    // A `when` on an enum must cover every value, and the compiler checks it.
    return when (pace) {
        Pace.Same -> stringResource(
            R.string.spendline_description_same,
            spent,
            today,
            sameDayLastMonth,
            previousMonth,
            previousEnded,
        )
        Pace.Less, Pace.More -> stringResource(
            R.string.spendline_description,
            spent,
            today,
            stringResource(if (pace == Pace.Less) R.string.pace_less else R.string.pace_more, gapText),
            sameDayLastMonth,
            previousMonth,
            previousEnded,
        )
    }
}
