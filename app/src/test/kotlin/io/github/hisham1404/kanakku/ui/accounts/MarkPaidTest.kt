package io.github.hisham1404.kanakku.ui.accounts

import io.github.hisham1404.kanakku.ui.model.FakeLedgerSource
import io.github.hisham1404.kanakku.ui.model.RecordingLedgerSource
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "Mark paid" marks a card bill at once, with Undo (decision 21). */
@OptIn(ExperimentalCoroutinesApi::class)
class MarkPaidTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `mark paid saves at once and offers Undo, which takes the mark off`() = runTest {
        val ledger = RecordingLedgerSource(emptyList())
        val viewModel = AccountsViewModel(ledger, FakeLedgerSource.SampleClock, appScope = this)

        viewModel.markPaid(2)
        advanceUntilIdle()
        assertEquals(listOf(2L to true), ledger.billMarks)
        assertEquals(2L, viewModel.justPaid.value)

        viewModel.undoMarkPaid()
        advanceUntilIdle()
        assertEquals(listOf(2L to true, 2L to false), ledger.billMarks)
        assertNull(viewModel.justPaid.value)
    }

    @Test
    fun `a mark that cannot be saved says so and offers no Undo`() = runTest {
        val viewModel = AccountsViewModel(RecordingLedgerSource(emptyList(), failSaves = true), FakeLedgerSource.SampleClock, appScope = this)

        viewModel.markPaid(2)
        advanceUntilIdle()

        assertTrue(viewModel.saveFailed.value)
        assertNull(viewModel.justPaid.value)
    }
}
