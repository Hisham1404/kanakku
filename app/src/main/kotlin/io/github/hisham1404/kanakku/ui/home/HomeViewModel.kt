package io.github.hisham1404.kanakku.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.model.HomeUiState
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.MonthChoice
import io.github.hisham1404.kanakku.ui.model.MonthOption
import io.github.hisham1404.kanakku.ui.model.SettingsStore
import io.github.hisham1404.kanakku.ui.model.ShownMonth
import io.github.hisham1404.kanakku.ui.model.buildHomeUiState
import io.github.hisham1404.kanakku.ui.model.dailyDates
import io.github.hisham1404.kanakku.ui.model.monthOption
import io.github.hisham1404.kanakku.ui.model.monthOptions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth

/**
 * Home's state holder. A ViewModel outlives the screen being rebuilt (turning the phone, for
 * one), so the state is not worked out again each time. Data flows one way: the ledger goes in,
 * [uiState] comes out, and the screen sends events back through the functions below.
 *
 * @param monthChoice the month Home, Transactions and Insights show (decision 17), shared by all
 * three.
 * @param dates today's date, and the new date at each midnight ([dailyDates]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    ledger: LedgerSource,
    private val settings: SettingsStore,
    private val clock: Clock,
    private val monthChoice: MonthChoice = MonthChoice(),
    dates: Flow<LocalDate> = dailyDates(clock),
) : ViewModel() {

    private fun today(): LocalDate = LocalDate.now(clock)

    /**
     * The month shown and today's date: the month picked, or the month today falls in. combine
     * works it out again when you pick a month and when [dates] gives a new day, so Home left open
     * past midnight moves on to the new day, and to the new month when one begins. A screen that
     * starts watching again reads today's date afresh.
     */
    private val shownMonth: Flow<ShownMonth> = combine(monthChoice.chosen, dates) { chosen, today ->
        ShownMonth(chosen, today)
    }

    /**
     * The month the hero shows, with its name for the header ("November"), known before the data
     * arrives. Like [uiState], it works while the screen watches and for 5 seconds after.
     */
    val month: StateFlow<MonthOption> = shownMonth
        .map { it.option }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShownMonth(monthChoice.chosen.value, today()).option)

    /** What the month picker offers: this month, then every earlier month with data (decision 17). */
    val monthOptions: StateFlow<List<MonthOption>> = combine(ledger.months, dates) { months, today ->
        monthOptions(months, today).map { monthOption(it, today) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = listOf(month.value))

    /**
     * What Home shows, or null until the ledger's first answer arrives.
     *
     * flatMapLatest starts over whenever the month or the day changes, as the month before it,
     * which the hero compares with, changes too, and the spendline runs to today. combine waits
     * for a value from each stream and builds the state again whenever any of them changes.
     * stateIn keeps the latest result in a StateFlow, working while the screen watches and for 5
     * seconds after (so turning the phone does not start over). viewModelScope stops that work
     * when the ViewModel is cleared.
     */
    val uiState: StateFlow<HomeUiState?> = shownMonth
        .flatMapLatest { shown ->
            combine(
                ledger.transactions,
                ledger.cards,
                ledger.unknownMessageCount,
                ledger.cumulativeSpend(shown.month.minusMonths(1)),
            ) { transactions, cards, unknownCount, previousMonth ->
                buildHomeUiState(transactions, cards, unknownCount, previousMonth, shown.today, shown.month)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /** A month from the picker. Transactions and Insights show it too. */
    fun chooseMonth(month: YearMonth) {
        monthChoice.choose(month, today())
    }

    /** The eye button: hides every amount in the app, or shows them again. */
    fun toggleHideAmounts() {
        settings.setHideAmounts(!settings.hideAmounts.value)
    }
}
