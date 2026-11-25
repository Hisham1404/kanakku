package io.github.hisham1404.kanakku.ui.model

// A data class is a plain value holder: two with the same values are equal, which lets Compose skip work.
/**
 * What the spendline draws (design kit 7): this month's running total so far against the whole
 * of last month.
 *
 * Each list holds cumulative spend in paise, one entry per day starting on day 1: entry 0 is the
 * total by the end of day 1, entry 1 the total by the end of day 2, and so on.
 *
 * @property currentMonthPaise this month, day 1 to today. Its last entry is today.
 * @property previousMonthPaise last month, every day of it.
 * @property daysInMonth how many days this month has (30 for November).
 * @property monthShortName this month's short name for the date labels ("Nov").
 * @property previousMonthName last month's name for its label ("October").
 * @property endsToday true while the month runs to today. A past month you picked (decision 17) is
 * over, so it has no today's dot and no "Today" label.
 */
data class SpendlineData(
    val currentMonthPaise: List<Long>,
    val previousMonthPaise: List<Long>,
    val daysInMonth: Int,
    val monthShortName: String,
    val previousMonthName: String,
    val endsToday: Boolean = true,
)
