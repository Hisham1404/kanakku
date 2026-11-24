package io.github.hisham1404.kanakku.ui.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.model.Category
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.ReviewChoice
import io.github.hisham1404.kanakku.ui.model.ReviewSession
import io.github.hisham1404.kanakku.ui.model.ReviewUiState
import io.github.hisham1404.kanakku.ui.model.buildReviewUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

/**
 * Review's state holder: one pass through the review inbox. The inbox lives in the ledger; this
 * keeps only what happened in this pass (what you confirmed and skipped, and your pick on the
 * transaction on screen), in [session].
 *
 * @param appScope a coroutine scope that lives as long as the app. Each Confirm is written to the
 * ledger there, so closing Review straight after a Confirm does not cut that write short.
 */
class ReviewViewModel(
    private val ledger: LedgerSource,
    private val clock: Clock,
    private val appScope: CoroutineScope,
) : ViewModel() {

    private val session = MutableStateFlow(ReviewSession())

    /** What Review shows, or null until the ledger's first answer arrives. */
    val uiState: StateFlow<ReviewUiState?> = combine(ledger.transactions, session) { transactions, pass ->
        buildReviewUiState(transactions, pass, LocalDate.now(clock))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /** The transaction on screen, or null in a done state. `as?` is a cast that gives null if it fails. */
    private val reviewing: ReviewUiState.Reviewing?
        get() = uiState.value as? ReviewUiState.Reviewing

    /** A category chip, or a pick from "More". */
    fun selectCategory(category: Category) {
        val current = reviewing ?: return
        session.update {
            it.copy(choice = ReviewChoice(current.item.transaction.id, category, current.remember))
        }
    }

    /** The "Always put … in …" checkbox. */
    fun setRemember(remember: Boolean) {
        val current = reviewing ?: return
        session.update {
            it.copy(choice = ReviewChoice(current.item.transaction.id, current.selected, remember))
        }
    }

    /** Files the transaction on screen under the chosen category, then shows the next one. */
    fun confirm() {
        val current = reviewing ?: return
        val category = current.selected ?: return
        val id = current.item.transaction.id
        session.update { it.copy(confirmedIds = it.confirmedIds + id, choice = null) }
        appScope.launch { ledger.confirmCategory(id, category, current.remember) }
    }

    /** Leaves the transaction on screen for later. It stays in the inbox. */
    fun skip() {
        val current = reviewing ?: return
        session.update {
            it.copy(skippedIds = it.skippedIds + current.item.transaction.id, choice = null)
        }
    }
}
