package io.github.hisham1404.kanakku.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.model.InsightsUiState
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.MonthChoice
import io.github.hisham1404.kanakku.ui.model.MonthOption
import io.github.hisham1404.kanakku.ui.model.ShownMonth
import io.github.hisham1404.kanakku.ui.model.buildInsightsUiState
import io.github.hisham1404.kanakku.ui.model.dailyDates
import io.github.hisham1404.kanakku.ui.model.monthOption
import io.github.hisham1404.kanakku.ui.model.monthOptions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
 * The Insights tab's state holder: a month against the month before, by category and not
 * counted.
 *
 * @param monthChoice the month Home, Transactions and Insights show (decision 17), shared by all
 * three.
 * @param dates today's date, and the new date at each midnight ([dailyDates]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InsightsViewModel(
    ledger: LedgerSource,
    private val clock: Clock,
    private val monthChoice: MonthChoice = MonthChoice(),
    dates: Flow<LocalDate> = dailyDates(clock),
) : ViewModel() {

    private val showAllCategories = MutableStateFlow(false)

    private fun today(): LocalDate = LocalDate.now(clock)

    /**
     * The month shown and today's date, worked out again when you pick a month and at each
     * midnight (see HomeViewModel).
     */
    private val shownMonth: Flow<ShownMonth> = combine(monthChoice.chosen, dates) { chosen, today ->
        ShownMonth(chosen, today)
    }

    /** The month shown, with its name for the month control, known before the data arrives. */
    val month: StateFlow<MonthOption> = shownMonth
        .map { it.option }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShownMonth(monthChoice.chosen.value, today()).option)

    /** What the month picker offers: this month, then every earlier month with data (decision 17). */
    val monthOptions: StateFlow<List<MonthOption>> = combine(ledger.months, dates) { months, today ->
        monthOptions(months, today).map { monthOption(it, today) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = listOf(month.value))

    /**
     * What the tab shows, or null until the ledger's first answer arrives (see HomeViewModel for
     * how flatMapLatest, combine and stateIn work).
     */
    val uiState: StateFlow<InsightsUiState?> = shownMonth
        .flatMapLatest { shown ->
            combine(
                ledger.transactions,
                ledger.categories,
                ledger.cumulativeSpend(shown.month.minusMonths(1)),
                showAllCategories,
            ) { transactions, categories, previousMonth, showAll ->
                buildInsightsUiState(transactions, categories, previousMonth, shown.today, showAll, shown.month)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /** A month from the picker. Home and Transactions show it too. */
    fun chooseMonth(month: YearMonth) {
        monthChoice.choose(month, today())
    }

    /** The "10 more" row was tapped: list every category, or only the top ones again. */
    fun toggleAllCategories() {
        showAllCategories.value = !showAllCategories.value
    }
}
