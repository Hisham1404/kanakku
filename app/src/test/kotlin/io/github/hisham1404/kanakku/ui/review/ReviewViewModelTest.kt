package io.github.hisham1404.kanakku.ui.review

import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.ledger.ReviewReason
import io.github.hisham1404.kanakku.ui.model.CategoryAnswer
import io.github.hisham1404.kanakku.ui.model.FakeLedgerSource
import io.github.hisham1404.kanakku.ui.model.RecordingLedgerSource
import io.github.hisham1404.kanakku.ui.model.ReviewUiState
import io.github.hisham1404.kanakku.ui.model.category
import io.github.hisham1404.kanakku.ui.model.reviewQuestions
import io.github.hisham1404.kanakku.ui.model.waitingSpend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * One answer in Review files every row of that payee (decision 18). A ViewModel runs on the main
 * thread, which a unit test does not have, so the test lends it one with `Dispatchers.setMain`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReviewViewModelTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `one answer files every row of the payee still waiting with a category question`() {
        val rows = listOf(
            waitingSpend(1, "quillfeather"),
            waitingSpend(2, "quillfeather"),
            waitingSpend(3, "quillfeather", review = setOf(ReviewReason.POSSIBLE_DUPLICATE)),
            waitingSpend(4, "blue-lotus"),
            waitingSpend(5, "quillfeather", review = emptySet()),
        )
        // Row 3 waits only as a possible duplicate, which a category cannot answer: Review leaves it
        // for the questions slice 2b adds (decision 30).
        assertEquals(listOf(listOf(1L, 2L), listOf(4L)), reviewQuestions(rows).map { it.ids })
        // A row that names no payee is a question of its own.
        val noPayee = listOf(waitingSpend(6, null), waitingSpend(7, null))
        assertEquals(listOf(listOf(6L), listOf(7L)), reviewQuestions(noPayee).map { it.ids })
    }

    @Test
    fun `skip leaves every row of the question for later`() = runTest {
        val ledger = RecordingLedgerSource(listOf(waitingSpend(1, "quillfeather"), waitingSpend(2, "quillfeather")))
        val viewModel = ReviewViewModel(ledger, FakeLedgerSource.SampleClock, appScope = this)
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.skip()
        advanceUntilIdle()

        assertEquals(ReviewUiState.LeftForLater(skipped = 1), viewModel.uiState.value)
        assertTrue(ledger.answers.isEmpty())
    }

    @Test
    fun `confirming files the payee's other waiting rows too, and this pass does not ask about them again`() = runTest {
        val ledger = RecordingLedgerSource(listOf(waitingSpend(1, "quillfeather"), waitingSpend(2, "quillfeather"), waitingSpend(3, "blue-lotus")))
        val viewModel = ReviewViewModel(ledger, FakeLedgerSource.SampleClock, appScope = this)
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        assertEquals(1L, assertIs<ReviewUiState.Reviewing>(viewModel.uiState.value).item.transaction.id)

        viewModel.selectCategory(category(Categories.GROCERIES))
        viewModel.confirm()
        advanceUntilIdle()

        // "Always" is ticked unless you untick it.
        assertEquals(listOf(CategoryAnswer(listOf(1L, 2L), Categories.GROCERIES, always = true)), ledger.answers)
        assertEquals(3L, assertIs<ReviewUiState.Reviewing>(viewModel.uiState.value).item.transaction.id)
    }

    @Test
    fun `an answer that cannot be saved is shown, not a crash, and stays on screen with your pick to try again`() = runTest {
        val ledger = RecordingLedgerSource(listOf(waitingSpend(1, "quillfeather"), waitingSpend(2, "blue-lotus")), failSaves = true)
        val viewModel = ReviewViewModel(ledger, FakeLedgerSource.SampleClock, appScope = this)
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.selectCategory(category(Categories.GROCERIES))
        viewModel.confirm()
        advanceUntilIdle()
        assertTrue(viewModel.saveFailed.value)

        // Decision 41: what you chose is kept. The question is asked again, Groceries still picked.
        val again = assertIs<ReviewUiState.Reviewing>(viewModel.uiState.value)
        assertEquals(1L, again.item.transaction.id)
        assertEquals(Categories.GROCERIES, again.selected?.key)
        assertEquals(1, again.position)
        assertEquals(2, again.total)

        // Confirm again once saving works: the answer is filed.
        ledger.failSaves = false
        viewModel.confirm()
        advanceUntilIdle()
        assertEquals(listOf(CategoryAnswer(listOf(1L), Categories.GROCERIES, always = true)), ledger.answers)
        assertEquals(2L, assertIs<ReviewUiState.Reviewing>(viewModel.uiState.value).item.transaction.id)
    }
}
