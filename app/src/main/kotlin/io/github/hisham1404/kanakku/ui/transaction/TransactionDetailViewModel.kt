package io.github.hisham1404.kanakku.ui.transaction

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.model.Category
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.TransactionDetailUiState
import io.github.hisham1404.kanakku.ui.model.buildTransactionDetailUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The transaction screen's state holder, for the one transaction [transactionId]. Data flows one
 * way: the ledger goes in, [uiState] comes out, and the screen's events come back through the
 * functions below, which change the ledger; the new state then flows back out.
 *
 * @param appScope a coroutine scope that lives as long as the app, for the changes.
 */
class TransactionDetailViewModel(
    private val ledger: LedgerSource,
    private val transactionId: Long,
    private val appScope: CoroutineScope,
) : ViewModel() {

    /**
     * What the screen shows, or null until the ledger answers. It stays null for a transaction
     * that is no longer there (the screen then shows only its top bar).
     */
    val uiState: StateFlow<TransactionDetailUiState?> = ledger.transactions
        .map { all -> all.firstOrNull { it.id == transactionId }?.let(::buildTransactionDetailUiState) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /** The "Counted in November spend" switch. */
    fun setCountedInSpend(counted: Boolean) {
        // `launch` starts a coroutine (Kotlin's version of an async task). It runs in appScope,
        // which outlives this screen, so the change finishes even if you go Back at once.
        appScope.launch { ledger.setCountedInSpend(transactionId, counted) }
    }

    /**
     * A category picked after "Change". It is remembered for this merchant, like a fix in
     * Review: every fix is remembered (the PRD's "Categories that learn").
     */
    fun changeCategory(category: Category) {
        appScope.launch {
            ledger.confirmCategory(transactionId, category, remember = true)
        }
    }
}
