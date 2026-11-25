package io.github.hisham1404.kanakku.ui.onboarding

import io.github.hisham1404.kanakku.ui.lock.AppLock
import io.github.hisham1404.kanakku.ui.model.FakeSettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Step 4 writes the same settings Settings shows. A ViewModel runs its work on Android's main
 * thread, which a unit test does not have, so the test lends it one with `Dispatchers.setMain`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LockSetupViewModelTest {

    private val settings = FakeSettingsStore()
    private val appLock = AppLock(settings, now = { 0L })

    @Before
    fun lendAMainThread() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun giveItBack() {
        Dispatchers.resetMain()
    }

    @Test
    fun noAmountsInNotificationsWritesTheOneSettingTurnedOver() {
        val viewModel = LockSetupViewModel(settings, appLock)
        viewModel.setNoAmountsInNotifications(false)
        assertTrue(settings.amountsInNotifications.value)
        viewModel.setNoAmountsInNotifications(true)
        assertFalse(settings.amountsInNotifications.value)
    }

    @Test
    fun finishingWithTheLockTurnsItOnUnlocked() {
        val viewModel = LockSetupViewModel(settings, appLock)
        viewModel.finishWithLock()
        assertTrue(settings.appLockEnabled.value)
        assertFalse(appLock.isLocked.value)
        assertTrue(settings.setupFinished.value)
    }

    @Test
    fun skippingFinishesWithoutTheLock() {
        val viewModel = LockSetupViewModel(settings, appLock)
        viewModel.finishWithoutLock()
        assertFalse(settings.appLockEnabled.value)
        assertTrue(settings.setupFinished.value)
    }

    @Test
    fun theLockSwitchStartsOnAndChangesNoSettingByItself() {
        val viewModel = LockSetupViewModel(settings, appLock)
        assertTrue(viewModel.state.value.lockOn)
        viewModel.setLockChoice(false)
        assertFalse(settings.appLockEnabled.value)
    }
}
