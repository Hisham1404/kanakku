package io.github.hisham1404.kanakku.ui.settings

import io.github.hisham1404.kanakku.ui.model.FakeSettingsStore
import io.github.hisham1404.kanakku.ui.model.SettingsStore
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

/** Settings > You: your names and your own UPI IDs, added and removed (decisions 16 and 41). */
@OptIn(ExperimentalCoroutinesApi::class)
class YouViewModelTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** A settings store whose name and UPI ID saves fail, as a full disk would. */
    private class FailingStore(private val fake: FakeSettingsStore = FakeSettingsStore(selfNames = emptyList())) : SettingsStore by fake {
        override suspend fun setSelfNames(names: List<String>) {
            error("disk full")
        }

        override suspend fun setOwnUpiIds(upiIds: List<String>) {
            error("disk full")
        }
    }

    @Test
    fun `a name and a UPI ID are added, the fields empty, and one can be taken off again`() = runTest {
        val settings = FakeSettingsStore(selfNames = emptyList())
        val viewModel = YouViewModel(settings, appScope = this)

        viewModel.onNameDraftChange("  Nikhil Menon ")
        viewModel.addName()
        viewModel.onUpiIdDraftChange("nikhil@okexample")
        viewModel.addUpiId()
        advanceUntilIdle()

        assertEquals(listOf("Nikhil Menon"), settings.selfNames.value)
        assertEquals(listOf("nikhil@okexample"), settings.ownUpiIds.value)
        assertEquals("", viewModel.nameDraft)
        assertEquals("", viewModel.upiIdDraft)

        viewModel.removeName("Nikhil Menon")
        advanceUntilIdle()
        assertEquals(emptyList(), settings.selfNames.value)
    }

    @Test
    fun `a name already there in other capitals is not added twice`() = runTest {
        val settings = FakeSettingsStore(selfNames = listOf("NIKHIL MENON"))
        val viewModel = YouViewModel(settings, appScope = this)

        viewModel.onNameDraftChange("Nikhil Menon")
        viewModel.addName()
        advanceUntilIdle()

        assertEquals(listOf("NIKHIL MENON"), settings.selfNames.value)
        assertEquals("", viewModel.nameDraft)
    }

    @Test
    fun `Add waits for a UPI ID that reads like one`() = runTest {
        val viewModel = YouViewModel(FakeSettingsStore(), appScope = this)
        viewModel.onUpiIdDraftChange("nikhil menon")
        assertFalse(viewModel.canAddUpiId)
        viewModel.onUpiIdDraftChange("nikhil@okexample")
        assertTrue(viewModel.canAddUpiId)
    }

    @Test
    fun `a name that cannot be saved keeps what you typed and says so`() = runTest {
        val viewModel = YouViewModel(FailingStore(), appScope = this)

        viewModel.onNameDraftChange("Nikhil Menon")
        viewModel.addName()
        advanceUntilIdle()

        assertTrue(viewModel.saveFailed.value)
        assertEquals("Nikhil Menon", viewModel.nameDraft)
    }
}
