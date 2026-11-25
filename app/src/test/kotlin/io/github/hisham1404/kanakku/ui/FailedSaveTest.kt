package io.github.hisham1404.kanakku.ui

import io.github.hisham1404.kanakku.ui.model.AccountKind
import io.github.hisham1404.kanakku.ui.model.FakeAccountsSource
import io.github.hisham1404.kanakku.ui.model.FakeInboxReader
import io.github.hisham1404.kanakku.ui.model.FakeLedgerSource
import io.github.hisham1404.kanakku.ui.model.FoundAccount
import io.github.hisham1404.kanakku.ui.model.InboxReader
import io.github.hisham1404.kanakku.ui.model.RecordingLedgerSource
import io.github.hisham1404.kanakku.ui.onboarding.NameAccountsViewModel
import io.github.hisham1404.kanakku.ui.quickadd.QuickAddViewModel
import io.github.hisham1404.kanakku.ui.unknown.UnknownMessagesViewModel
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A change that cannot be saved is shown on its screen, which keeps what you typed, and never
 * crashes the app (decision 41). The main thread is lent by `setMain`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FailedSaveTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a cash spend that cannot be saved leaves the sheet open with what you typed`() = runTest {
        val viewModel = QuickAddViewModel(RecordingLedgerSource(emptyList(), failSaves = true), FakeLedgerSource.SampleClock, appScope = this)
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.typeDigit(4)
        viewModel.typeDigit(5)
        viewModel.typeDigit(0)

        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.saveFailed.value)
        val sheet = viewModel.uiState.value
        assertEquals(45_000L, sheet.amount.paise)
        assertFalse(sheet.saved)
        assertTrue(sheet.canSave, "Save can be tried again")
    }

    @Test
    fun `an unknown message that cannot be filed says so`() = runTest {
        val viewModel = UnknownMessagesViewModel(RecordingLedgerSource(emptyList(), failSaves = true), FakeLedgerSource.SampleClock, appScope = this)
        viewModel.markNotMoney(1)
        advanceUntilIdle()
        assertTrue(viewModel.saveFailed.value)

        viewModel.clearSaveFailed()
        viewModel.keep(1)
        advanceUntilIdle()
        assertTrue(viewModel.saveFailed.value)
    }

    @Test
    fun `names that cannot be saved keep step 3 on screen with what you typed`() = runTest {
        val inbox = object : InboxReader by FakeInboxReader(backgroundScope) {
            override suspend fun nameAccounts(names: Map<Long, String>) {
                error("disk full")
            }
        }
        val viewModel = NameAccountsViewModel(inbox, FakeAccountsSource(), appScope = this)
        val found = listOf(FoundAccount(1, AccountKind.Bank, "ICICI Bank ••512", "ICICI Bank account"))
        viewModel.onNameChange(1, "Salary")

        viewModel.save(found)
        advanceUntilIdle()

        assertTrue(viewModel.saveFailed.value)
        assertFalse(viewModel.saved.value)
        assertEquals("Salary", viewModel.rows(found).single().name)
    }
}
