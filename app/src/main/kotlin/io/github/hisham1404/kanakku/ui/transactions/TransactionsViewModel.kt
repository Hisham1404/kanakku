package io.github.hisham1404.kanakku.ui.transactions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.TransactionFilter
import io.github.hisham1404.kanakku.ui.model.TransactionsUiState
import io.github.hisham1404.kanakku.ui.model.buildTransactionsUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate

/**
 * The Transactions tab's state holder: this month's transactions through the chosen filter.
 *
 * @param initialFilter the chip the tab opens on, from its route ("Spend" from Home's hero).
 */
class TransactionsViewModel(
    ledger: LedgerSource,
    private val clock: Clock,
    initialFilter: TransactionFilter,
) : ViewModel() {

    private val filterFlow = MutableStateFlow(initialFilter)

    /** The selected chip. Known at once, so the chips show before the list arrives. */
    val filter: StateFlow<TransactionFilter> = filterFlow.asStateFlow()

    /**
     * What the tab shows, or null until the ledger's first answer arrives. It is built again
     * whenever the transactions or the filter change (see HomeViewModel for how this works).
     */
    val uiState: StateFlow<TransactionsUiState?> = combine(
        ledger.transactions,
        filterFlow,
    ) { transactions, filter ->
        buildTransactionsUiState(transactions, filter, LocalDate.now(clock))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /** A chip was tapped. */
    fun selectFilter(filter: TransactionFilter) {
        filterFlow.value = filter
    }
}
