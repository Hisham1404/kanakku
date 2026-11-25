package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.ui.format.monthLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth

/**
 * The month Home, Transactions and Insights show (decision 17). One choice for all three, so the
 * month you pick on Home is the month whose transactions open from its hero.
 *
 * It holds null for "this month", rather than the month itself, so a screen moves on to the new
 * month when one begins: each screen works the month out again from today's date ([dailyDates])
 * when it starts watching and at each midnight while it watches.
 */
class MonthChoice {
    private val chosenFlow = MutableStateFlow<YearMonth?>(null)

    /** The month picked, or null for this month. */
    val chosen: StateFlow<YearMonth?> = chosenFlow.asStateFlow()

    /** Shows [month]. Picking the month [today] falls in goes back to "this month". */
    fun choose(month: YearMonth, today: LocalDate) {
        chosenFlow.value = if (month == YearMonth.from(today)) null else month
    }
}

/** One month the picker offers, with its name: "October", or "December 2025" in another year. */
data class MonthOption(val month: YearMonth, val label: String)

/** [month] with its name, as of [today]. */
fun monthOption(month: YearMonth, today: LocalDate) = MonthOption(month, monthLabel(month, today))

/** The month a screen shows: the one picked, or the month [today] falls in. */
fun YearMonth?.orThisMonth(today: LocalDate): YearMonth = this ?: YearMonth.from(today)

/**
 * The month a screen shows, and the date it shows it on.
 *
 * @property option the month, with its name: the month you picked, or the month [today] falls in.
 * @property today the date the screen's figures go by: the spendline runs to it, the pace compares
 * by it, and rows on it say "Today".
 */
data class ShownMonth(val option: MonthOption, val today: LocalDate) {
    /**
     * The month shown on [today] when [chosen] is the month picked, or null for this month. A
     * second constructor, which hands its work to the first one through `this(...)`.
     */
    constructor(chosen: YearMonth?, today: LocalDate) : this(monthOption(chosen.orThisMonth(today), today), today)

    val month: YearMonth get() = option.month
}

/**
 * The longest a watched screen goes without reading today's date again: a minute. The phone's
 * timers stand still while it sleeps but its clock does not, so a screen left open overnight
 * catches up within a minute of the phone waking.
 */
private const val DATE_CHECK_MILLIS = 60_000L

/**
 * Today's date by [clock], and the new date each time a day begins, so a screen left open past
 * midnight moves on to the new day, and to the new month when one begins (decision 17).
 *
 * `flow { }` makes a cold flow, like a function that runs again for each caller: nothing runs
 * until a screen watches, and the loop stops when the screen stops watching. `delay` waits without
 * holding a thread. It reads the clock again at midnight, and at least once a minute, and
 * distinctUntilChanged sends a date only when it differs from the last one.
 *
 * In a test, move time on with runCurrent() and advanceTimeBy(): this loop never ends, so
 * advanceUntilIdle() would not return while a screen watches it.
 */
fun dailyDates(clock: Clock): Flow<LocalDate> = flow {
    while (true) {
        val today = LocalDate.now(clock)
        emit(today)
        val midnight = today.plusDays(1).atStartOfDay(clock.zone).toInstant()
        // At least a millisecond: when midnight has just passed, read the date again at once.
        delay((midnight.toEpochMilli() - clock.millis()).coerceIn(1, DATE_CHECK_MILLIS))
    }
}.distinctUntilChanged()

/**
 * What the month picker offers (decision 17): this month, even before it has a transaction, then
 * every earlier month with a row the lists show, newest first, so December can be checked
 * against the bank statements. A month after this one (a date an SMS got wrong) is left out.
 *
 * @param monthsWithData the ledger's months ([LedgerSource.months]).
 */
fun monthOptions(monthsWithData: List<YearMonth>, today: LocalDate): List<YearMonth> {
    val thisMonth = YearMonth.from(today)
    return (listOf(thisMonth) + monthsWithData.filter { it < thisMonth }).distinct().sortedDescending()
}
