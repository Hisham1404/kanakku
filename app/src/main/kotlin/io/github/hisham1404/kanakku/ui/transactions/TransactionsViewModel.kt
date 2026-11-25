package io.github.hisham1404.kanakku.ui.transactions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.MonthChoice
import io.github.hisham1404.kanakku.ui.model.TransactionFilter
import io.github.hisham1404.kanakku.ui.model.TransactionsUiState
import io.github.hisham1404.kanakku.ui.model.buildTransactionsUiState
import io.github.hisham1404.kanakku.ui.model.dailyDates
import io.github.hisham1404.kanakku.ui.model.orThisMonth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate

/**
 * The Transactions tab's state holder: one month's transactions through the chosen filter.
 *
 * @param initialFilter the chip the tab opens on, from its route ("Spend" from Home's hero).
 * @param monthChoice the month Home, Transactions and Insights show (decision 17): this month, or
 * a past month picked on Home or Insights.
 * @param dates today's date, and the new date at each midnight ([dailyDates]).
 */
class TransactionsViewModel(
    ledger: LedgerSource,
    clock: Clock,
    initialFilter: TransactionFilter,
    monthChoice: MonthChoice = MonthChoice(),
    dates: Flow<LocalDate> = dailyDates(clock),
) : ViewModel() {

    private val filterFlow = MutableStateFlow(initialFilter)

    /** The selected chip. Known at once, so the chips show before the list arrives. */
    val filter: StateFlow<TransactionFilter> = filterFlow.asStateFlow()

    /**
     * What the tab shows, or null until the ledger's first answer arrives. It is built again
     * whenever the transactions, the filter or the month change, and at midnight, when "Today"
     * moves on and a new month may begin (see HomeViewModel for how this works).
     */
    val uiState: StateFlow<TransactionsUiState?> = combine(
        ledger.transactions,
        filterFlow,
        monthChoice.chosen,
        dates,
    ) { transactions, filter, chosen, today ->
        buildTransactionsUiState(transactions, filter, today, chosen.orThisMonth(today))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /** A chip was tapped. */
    fun selectFilter(filter: TransactionFilter) {
        filterFlow.value = filter
    }
}
