package io.github.hisham1404.kanakku.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.format.monthName
import io.github.hisham1404.kanakku.ui.model.InsightsUiState
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.buildInsightsUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth

/** The Insights tab's state holder: the month against last month, by category and not counted. */
class InsightsViewModel(
    ledger: LedgerSource,
    private val clock: Clock,
) : ViewModel() {

    private val showAllCategories = MutableStateFlow(false)

    /** This month's name ("November"), known before the data arrives, for the title row. */
    val monthName: String = monthName(LocalDate.now(clock))

    /**
     * What the tab shows, or null until the ledger's first answer arrives (see HomeViewModel for
     * how `combine` and `stateIn` work).
     */
    val uiState: StateFlow<InsightsUiState?> = combine(
        ledger.transactions,
        ledger.cumulativeSpend(YearMonth.now(clock).minusMonths(1)),
        showAllCategories,
    ) { transactions, previousMonth, showAll ->
        buildInsightsUiState(transactions, previousMonth, LocalDate.now(clock), showAll)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /** The "10 more" row was tapped: list every category, or only the top ones again. */
    fun toggleAllCategories() {
        showAllCategories.value = !showAllCategories.value
    }
}
