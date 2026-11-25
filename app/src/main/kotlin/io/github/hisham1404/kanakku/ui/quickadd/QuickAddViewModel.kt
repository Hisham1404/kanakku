package io.github.hisham1404.kanakku.ui.quickadd

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.SaveFailure
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.QuickAddUiState
import io.github.hisham1404.kanakku.ui.model.cashChips
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.LocalDateTime

/**
 * The cash sheet's state holder: the amount being typed, the category, and saving. The amount
 * stays a string of keys until Save, then becomes a Long of paise; no Float or Double anywhere.
 *
 * @param appScope a coroutine scope that lives as long as the app, for the save.
 */
class QuickAddViewModel(
    private val ledger: LedgerSource,
    private val clock: Clock,
    private val appScope: CoroutineScope,
) : ViewModel() {

    private val state = MutableStateFlow(QuickAddUiState())

    /**
     * What the sheet shows: what you typed and chose, with the chips from the ledger's category
     * list. It reads the list only while the sheet is on screen, and for 5 seconds after, so
     * turning the phone does not read it again.
     */
    val uiState: StateFlow<QuickAddUiState> = combine(state, ledger.categories) { current, categories ->
        current.copy(chips = cashChips(categories))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = state.value)

    private val saving = SaveFailure()

    /** True after a change failed to save (decision 41): the screen says so, then calls [clearSaveFailed]. */
    val saveFailed: StateFlow<Boolean> = saving.failed

    /** The screen has shown that a change failed to save. */
    fun clearSaveFailed() = saving.clear()

    /** A digit key, 0 to 9. */
    fun typeDigit(digit: Int) = state.update { it.copy(amount = it.amount.typeDigit(digit)) }

    /** The decimal point key. */
    fun typePoint() = state.update { it.copy(amount = it.amount.typePoint()) }

    /** The delete key. */
    fun deleteLast() = state.update { it.copy(amount = it.amount.deleteLast()) }

    /** A category chip, by its category's key. */
    fun selectCategory(categoryKey: String) = state.update { it.copy(categoryKey = categoryKey) }

    /**
     * Adds the cash spend to the ledger, then marks the sheet saved so it closes itself. The
     * write runs in [appScope], not in this ViewModel's own scope, so it still finishes if the
     * sheet is swiped away or closed with Back while it saves.
     */
    fun save() {
        val current = state.value
        if (!current.canSave) return
        state.update { it.copy(saving = true) }
        saving.launchIn(appScope) {
            try {
                ledger.addCashSpend(current.amount.paise, current.categoryKey, LocalDateTime.now(clock))
                state.update { it.copy(saving = false, saved = true) }
            } finally {
                // A failed save leaves the sheet open with what you typed (decision 41).
                state.update { it.copy(saving = false) }
            }
        }
    }
}
