package io.github.hisham1404.kanakku.ui.settings

import io.github.hisham1404.kanakku.ui.lock.AppLock
import io.github.hisham1404.kanakku.ui.model.FakeInboxReader
import io.github.hisham1404.kanakku.ui.model.FakeLedgerSource
import io.github.hisham1404.kanakku.ui.model.FakeSettingsStore
import io.github.hisham1404.kanakku.ui.model.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

/** Settings' You rows (decision 16) and its switches that could not be saved (decision 41). Every value here is invented. */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** A store whose last switch could not be saved, as a full disk would leave it. */
    private class FailedStore(private val fake: FakeSettingsStore = FakeSettingsStore()) : SettingsStore by fake {
        private val failed = MutableStateFlow(true)
        override val saveFailed: StateFlow<Boolean> = failed

        override fun clearSaveFailed() {
            failed.value = false
        }
    }

    @Test
    fun `the You rows show your names and your own UPI IDs`() = runTest {
        val settings = FakeSettingsStore(selfNames = listOf("NIKHIL MENON"))
        settings.setOwnUpiIds(listOf("nikhil@okexample", "nikhil.m@okex"))
        val viewModel = SettingsViewModel(settings, AppLock(settings, now = { 0L }), FakeLedgerSource(), FakeInboxReader(backgroundScope))
        backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()

        assertEquals("NIKHIL MENON", viewModel.state.value?.selfNames)
        assertEquals("nikhil@okexample, nikhil.m@okex", viewModel.state.value?.ownUpiIds)
    }

    @Test
    fun `a switch that could not be saved is told to the screen, which clears it`() = runTest {
        val store = FailedStore()
        val viewModel = SettingsViewModel(store, AppLock(store, now = { 0L }), FakeLedgerSource(), FakeInboxReader(backgroundScope))

        assertTrue(viewModel.saveFailed.value)
        viewModel.clearSaveFailed()
        assertFalse(viewModel.saveFailed.value)
    }
}
