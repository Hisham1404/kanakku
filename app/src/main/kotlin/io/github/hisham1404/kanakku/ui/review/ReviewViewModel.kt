package io.github.hisham1404.kanakku.ui.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.parser.categories.Category
import io.github.hisham1404.kanakku.ui.SaveFailure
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
import java.time.Clock
import java.time.LocalDate

/**
 * Review's state holder: one pass through the review inbox, one question at a time (decision 18).
 * The inbox lives in the ledger; this keeps only what happened in this pass (what you confirmed
 * and skipped, and your pick on the question on screen), in [session].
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

    private val saving = SaveFailure()

    /** True after a change failed to save (decision 41): the screen says so, then calls [clearSaveFailed]. */
    val saveFailed: StateFlow<Boolean> = saving.failed

    /** The screen has shown that a change failed to save. */
    fun clearSaveFailed() = saving.clear()

    /** What Review shows, or null until the ledger's first answer arrives. */
    val uiState: StateFlow<ReviewUiState?> =
        combine(ledger.transactions, ledger.categories, session) { transactions, categories, pass ->
            buildReviewUiState(transactions, categories, pass, LocalDate.now(clock))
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

    /**
     * Files the question on screen under the chosen category, then shows the next one. One answer
     * files every row of the question: the payee's rows that wait with a category question
     * (decision 18). The "Always put … in …" checkbox becomes the ledger's `always` (decision 13).
     *
     * The next question shows at once, while the answer is saved. An answer that cannot be saved
     * brings its question back, with your pick, and the screen says so (decision 41): Confirm
     * then tries again.
     */
    fun confirm() {
        val current = reviewing ?: return
        val category = current.selected ?: return
        val ids = current.ids
        val answered = ids.toSet()
        val pick = ReviewChoice(current.item.transaction.id, category, current.remember)
        session.update { it.copy(confirmed = it.confirmed + setOf(answered), choice = null) }
        saving.launchIn(appScope) {
            try {
                ledger.confirmCategory(ids, category.key, always = current.remember)
            } catch (e: Exception) {
                // Not saved: ask this question again, with your pick. Throwing on lets SaveFailure
                // tell the screen.
                session.update { pass -> pass.copy(confirmed = pass.confirmed.filterNot { it == answered }, choice = pick) }
                throw e
            }
        }
    }

    /** Leaves the question on screen for later, all its rows. They stay in the inbox. */
    fun skip() {
        val current = reviewing ?: return
        session.update { it.copy(skipped = it.skipped + setOf(current.ids.toSet()), choice = null) }
    }
}
