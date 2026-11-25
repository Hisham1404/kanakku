package io.github.hisham1404.kanakku.ui.transaction

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.parser.categories.Category
import io.github.hisham1404.kanakku.ui.SaveFailure
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.TransactionDetailUiState
import io.github.hisham1404.kanakku.ui.model.buildTransactionDetailUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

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

    private val saving = SaveFailure()

    /** True after a change failed to save (decision 41): the screen says so, then calls [clearSaveFailed]. */
    val saveFailed: StateFlow<Boolean> = saving.failed

    /** The screen has shown that a change failed to save. */
    fun clearSaveFailed() = saving.clear()

    /**
     * What the screen shows, or null until the ledger answers. It stays null for a transaction
     * that is no longer there (the screen then shows only its top bar).
     */
    val uiState: StateFlow<TransactionDetailUiState?> =
        combine(ledger.transactions, ledger.categories) { all, categories ->
            all.firstOrNull { it.id == transactionId }?.let { buildTransactionDetailUiState(it, categories) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /** The "Counted in November spend" switch. */
    fun setCountedInSpend(counted: Boolean) {
        // The change runs in appScope, which outlives this screen, so it finishes even if you go
        // Back at once. A failure is reported in saveFailed, never a crash (decision 41).
        saving.launchIn(appScope) { ledger.setCountedInSpend(transactionId, counted) }
    }

    /**
     * A category picked after "Change". It is remembered for this merchant, like a fix in
     * Review: the ledger remembers every answer (decision 13, the PRD's "Categories that learn").
     * With [always] ("Always put X in Y", decision 22) your answer wins outright and a rule is
     * saved, as in Review.
     */
    fun changeCategory(category: Category, always: Boolean = false) {
        saving.launchIn(appScope) {
            ledger.confirmCategory(listOf(transactionId), category.key, always = always)
        }
    }
}
