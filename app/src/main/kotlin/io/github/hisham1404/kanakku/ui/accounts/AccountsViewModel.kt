package io.github.hisham1404.kanakku.ui.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.SaveFailure
import io.github.hisham1404.kanakku.ui.model.AccountsUiState
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.buildAccountsUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate

/**
 * The Accounts tab's state holder: the cards with their bills, then the bank accounts.
 *
 * @param appScope a coroutine scope that lives as long as the app. "Mark paid" and its Undo are
 * saved there, so leaving the tab straight after does not cut them short.
 */
class AccountsViewModel(
    private val ledger: LedgerSource,
    private val clock: Clock,
    private val appScope: CoroutineScope,
) : ViewModel() {

    /**
     * What the tab shows, or null until the ledger's first answer arrives (see HomeViewModel for
     * how `combine` and `stateIn` work).
     */
    val uiState: StateFlow<AccountsUiState?> = combine(
        ledger.cards,
        ledger.bankAccounts,
    ) { cards, banks ->
        buildAccountsUiState(cards, banks, LocalDate.now(clock))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    private val saving = SaveFailure()

    /** True after a change failed to save (decision 41): the screen says so, then calls [clearSaveFailed]. */
    val saveFailed: StateFlow<Boolean> = saving.failed

    /** The screen has shown that a change failed to save. */
    fun clearSaveFailed() = saving.clear()

    private val justPaidFlow = MutableStateFlow<Long?>(null)

    /**
     * The card whose bill you just marked paid, while the screen offers Undo, or null. It is set
     * once the mark is saved, so a mark that failed offers no Undo.
     */
    val justPaid: StateFlow<Long?> = justPaidFlow.asStateFlow()

    /** "Mark paid" on card [cardId]'s bill: marked at once, with Undo (decision 21). */
    fun markPaid(cardId: Long) {
        saving.launchIn(appScope) {
            ledger.setLastBillPaid(cardId, paid = true)
            justPaidFlow.value = cardId
        }
    }

    /** Undo: takes the mark off the bill just marked paid. */
    fun undoMarkPaid() {
        val cardId = justPaidFlow.value ?: return
        justPaidFlow.value = null
        saving.launchIn(appScope) { ledger.setLastBillPaid(cardId, paid = false) }
    }

    /** The Undo offer has gone without a tap. */
    fun undoOfferEnded() {
        justPaidFlow.value = null
    }
}
