package io.github.hisham1404.kanakku.ui.transaction

import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.ui.model.CategoryAnswer
import io.github.hisham1404.kanakku.ui.model.RecordingLedgerSource
import io.github.hisham1404.kanakku.ui.model.buildTransactionDetailUiState
import io.github.hisham1404.kanakku.ui.model.category
import io.github.hisham1404.kanakku.ui.model.waitingSpend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The detail screen's changes (decisions 22 and 41), with the main thread lent by `setMain`. */
@OptIn(ExperimentalCoroutinesApi::class)
class TransactionDetailViewModelTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a category changed here can say Always, as in Review`() = runTest {
        val ledger = RecordingLedgerSource(listOf(waitingSpend(7, "quillfeather")))
        val viewModel = TransactionDetailViewModel(ledger, transactionId = 7, appScope = this)

        viewModel.changeCategory(category(Categories.GROCERIES), always = true)
        viewModel.changeCategory(category(Categories.FOOD))
        advanceUntilIdle()

        assertEquals(
            listOf(CategoryAnswer(listOf(7L), Categories.GROCERIES, always = true), CategoryAnswer(listOf(7L), Categories.FOOD, always = false)),
            ledger.answers,
        )
    }

    @Test
    fun `Always is offered only when the payee is known`() {
        assertTrue(buildTransactionDetailUiState(waitingSpend(7, "quillfeather"), Categories.DEFAULT).canRemember)
        // A payee with no UPI ID and no merchant key teaches nothing, so there is nothing to remember.
        assertFalse(buildTransactionDetailUiState(waitingSpend(8, null), Categories.DEFAULT).canRemember)
    }

    @Test
    fun `a change that cannot be saved is shown, not a crash`() = runTest {
        val viewModel = TransactionDetailViewModel(RecordingLedgerSource(listOf(waitingSpend(7, "quillfeather")), failSaves = true), 7, appScope = this)

        viewModel.setCountedInSpend(false)
        advanceUntilIdle()
        assertTrue(viewModel.saveFailed.value)

        viewModel.clearSaveFailed()
        assertFalse(viewModel.saveFailed.value)
    }
}
