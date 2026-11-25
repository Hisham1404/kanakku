package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.ui.model.LockTimeout
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The saved settings (decisions 14, 15, 16 and 41): read once before the app shows anything, a
 * switch saved in the background and turned back when its save fails, and names saved with their
 * rebuild.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SavedSettingsStoreTest {
    private val dao = FakeSettingsDao()
    private var rebuildsQueued = 0
    private val repository = SettingsRepository(dao, inTransaction = { block -> block() }, queueRebuildWork = { rebuildsQueued++ })

    /** A store on this test's scheduler; [open] stands for opening the database. */
    private fun TestScope.store(open: () -> SettingsRepository = { repository }) =
        SavedSettingsStore(open, scope = this, io = StandardTestDispatcher(testScheduler))

    @Test
    fun loadedTurnsTrueOnlyOnceTheSettingsAreRead() = runTest {
        dao.values[SavedSettingsStore.KEY_APP_LOCK] = "true"
        val store = store()
        assertFalse(store.loaded.value)

        advanceUntilIdle()
        assertTrue(store.loaded.value)
        assertTrue(store.appLockEnabled.value)
    }

    @Test
    fun aFailedReadKeepsTheAppOnTheLockScreen() = runTest {
        // The database key could not be unwrapped: the store stays not loaded, and does not crash.
        val store = store(open = { throw IllegalStateException("no key") })
        advanceUntilIdle()
        assertFalse(store.loaded.value)
    }

    @Test
    fun readsEverySavedSetting() = runTest {
        dao.values += mapOf(
            SavedSettingsStore.KEY_HIDE_AMOUNTS to "true",
            SavedSettingsStore.KEY_APP_LOCK to "true",
            SavedSettingsStore.KEY_LOCK_TIMEOUT to "Immediately",
            SavedSettingsStore.KEY_AMOUNTS_IN_NOTIFICATIONS to "true",
            SettingsRepository.KEY_COUNT_CASH to "false",
            SavedSettingsStore.KEY_SETUP_FINISHED to "true",
        )
        repository.setSelfNames(listOf("Nikhil Menon"))
        repository.setOwnUpiIds(listOf("nikhil@okexample"))

        val store = store()
        advanceUntilIdle()
        assertTrue(store.hideAmounts.value)
        assertTrue(store.appLockEnabled.value)
        assertEquals(LockTimeout.Immediately, store.lockTimeout.value)
        assertTrue(store.amountsInNotifications.value)
        assertFalse(store.countCashWithdrawalsAsSpend.value)
        assertTrue(store.setupFinished.value)
        assertEquals(listOf("Nikhil Menon"), store.selfNames.value)
        assertEquals(listOf("nikhil@okexample"), store.ownUpiIds.value)
    }

    @Test
    fun aNewStoreHasNothingPrefilled() = runTest {
        val store = store()
        advanceUntilIdle()
        assertEquals(emptyList(), store.selfNames.value)
        assertEquals(emptyList(), store.ownUpiIds.value)
        assertFalse(store.appLockEnabled.value)
        assertFalse(store.setupFinished.value)
        assertEquals(LockTimeout.Default, store.lockTimeout.value)
        // Counting cash withdrawals stays on by default (decision 20).
        assertTrue(store.countCashWithdrawalsAsSpend.value)
    }

    @Test
    fun aSwitchShowsAtOnceAndIsSavedForTheNextStart() = runTest {
        val store = store()
        advanceUntilIdle()

        store.setAppLockEnabled(true)
        assertTrue(store.appLockEnabled.value)
        advanceUntilIdle()
        assertEquals("true", dao.values[SavedSettingsStore.KEY_APP_LOCK])

        // A new store, as after the process ended, reads the lock back on.
        val restarted = store()
        advanceUntilIdle()
        assertTrue(restarted.appLockEnabled.value)
    }

    @Test
    fun aFailedSaveTurnsTheSwitchBackAndSaysSo() = runTest {
        val store = store()
        advanceUntilIdle()
        dao.beforePut = { throw IllegalStateException("disk full") }

        store.setAppLockEnabled(true)
        advanceUntilIdle()
        // Showing "on" while the database says "off" would leave the app unlocked after a restart.
        assertFalse(store.appLockEnabled.value)
        assertTrue(store.saveFailed.value)

        store.clearSaveFailed()
        assertFalse(store.saveFailed.value)
    }

    @Test
    fun theLastChoiceWins() = runTest {
        val store = store()
        advanceUntilIdle()

        store.setLockTimeout(LockTimeout.Immediately)
        store.setLockTimeout(LockTimeout.FiveMinutes)
        advanceUntilIdle()
        assertEquals(LockTimeout.FiveMinutes, store.lockTimeout.value)
        assertEquals("FiveMinutes", dao.values[SavedSettingsStore.KEY_LOCK_TIMEOUT])
    }

    @Test
    fun theCashSwitchIsTheOneTheLedgerReads() = runTest {
        val store = store()
        advanceUntilIdle()

        store.setCountCashWithdrawalsAsSpend(false)
        advanceUntilIdle()
        assertFalse(repository.countCashWithdrawals())
    }

    @Test
    fun namesAreSavedWithTheirRebuild() = runTest {
        val store = store()
        advanceUntilIdle()

        store.setSelfNames(listOf(" Nikhil Menon ", "N MENON"))
        assertEquals(listOf("Nikhil Menon", "N MENON"), store.selfNames.value)
        store.setOwnUpiIds(listOf("nikhil@okexample"))
        assertEquals(listOf("nikhil@okexample"), store.ownUpiIds.value)
        assertEquals(2, rebuildsQueued)
    }

    @Test
    fun aFailedNameSaveThrowsAndKeepsTheSavedNames() = runTest {
        val store = store()
        advanceUntilIdle()
        dao.beforePut = { throw IllegalStateException("disk full") }

        // The screen catches this, shows a short message and keeps what you typed (decision 41).
        assertFailsWith<IllegalStateException> { store.setSelfNames(listOf("Nikhil Menon")) }
        assertEquals(emptyList(), store.selfNames.value)
        assertEquals(0, rebuildsQueued)
    }

    @Test
    fun theDatabaseIsOpenedOnTheDiskPoolNeverOnTheCallersThread() = runTest {
        val disk = Executors.newSingleThreadExecutor { Thread(it, "disk") }.asCoroutineDispatcher()
        var openedOn: String? = null
        val store = SavedSettingsStore(
            repository = {
                openedOn = Thread.currentThread().name
                repository
            },
            scope = this,
            io = disk,
        )
        store.loaded.first { it }
        // The coroutine debugger adds the coroutine's name after the thread's.
        assertTrue(openedOn.orEmpty().startsWith("disk"), "opened on $openedOn")
        disk.close()
    }
}
