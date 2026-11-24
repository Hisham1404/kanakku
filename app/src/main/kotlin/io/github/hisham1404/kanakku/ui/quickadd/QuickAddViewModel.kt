package io.github.hisham1404.kanakku.ui.quickadd

import androidx.lifecycle.ViewModel
import io.github.hisham1404.kanakku.ui.model.Category
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.QuickAddUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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

    /** What the sheet shows. It needs nothing from the ledger, so it is ready at once. */
    val uiState: StateFlow<QuickAddUiState> = state.asStateFlow()

    /** A digit key, 0 to 9. */
    fun typeDigit(digit: Int) = state.update { it.copy(amount = it.amount.typeDigit(digit)) }

    /** The decimal point key. */
    fun typePoint() = state.update { it.copy(amount = it.amount.typePoint()) }

    /** The delete key. */
    fun deleteLast() = state.update { it.copy(amount = it.amount.deleteLast()) }

    /** A category chip. */
    fun selectCategory(category: Category) = state.update { it.copy(category = category) }

    /**
     * Adds the cash spend to the ledger, then marks the sheet saved so it closes itself. The
     * write runs in [appScope], not in this ViewModel's own scope, so it still finishes if the
     * sheet is swiped away or closed with Back while it saves.
     */
    fun save() {
        val current = state.value
        if (!current.canSave) return
        state.update { it.copy(saving = true) }
        appScope.launch {
            ledger.addCashSpend(current.amount.paise, current.category, LocalDateTime.now(clock))
            state.update { it.copy(saving = false, saved = true) }
        }
    }
}
