package io.github.hisham1404.kanakku.ui.lock

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.github.hisham1404.kanakku.ui.model.LockTimeout
import io.github.hisham1404.kanakku.ui.model.SettingsStore
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * When the app locks: on a fresh open, after the timeout in the background, and never because
 * of the time spent in the unlock prompt itself. The clock is a plain number the tests move.
 */
class AppLockTest {

    private var clockMillis = 0L
    private val settings = SettingsStore()
    private val appLock = AppLock(settings, now = { clockMillis })

    private val locked: Boolean get() = appLock.isLocked.value

    /** The app goes to the background for [millis], then comes back. */
    private fun away(millis: Long) {
        appLock.onAppBackground()
        clockMillis += millis
        appLock.onAppForeground()
    }

    @Test
    fun startsLocked() {
        assertTrue(locked)
    }

    @Test
    fun turningOnUnlocksFirst() {
        appLock.turnOn()
        assertFalse(locked)
        assertTrue(settings.appLockEnabled.value)
    }

    @Test
    fun lessThanTheTimeoutAwayStaysUnlocked() {
        appLock.turnOn()
        away(59_999)
        assertFalse(locked)
    }

    @Test
    fun theTimeoutOrLongerAwayLocks() {
        appLock.turnOn()
        away(60_000)
        assertTrue(locked)
    }

    @Test
    fun theChosenTimeoutCounts() {
        settings.setLockTimeout(LockTimeout.FiveMinutes)
        appLock.turnOn()
        away(120_000)
        assertFalse(locked)
        away(300_000)
        assertTrue(locked)
    }

    @Test
    fun rightAwayLocksOnEveryReturn() {
        settings.setLockTimeout(LockTimeout.Immediately)
        appLock.turnOn()
        away(0)
        assertTrue(locked)
    }

    @Test
    fun withTheLockOffNothingLocks() {
        appLock.turnOn()
        appLock.turnOff()
        away(600_000)
        assertFalse(locked)
    }

    @Test
    fun comingBackWithoutLeavingDoesNothing() {
        appLock.turnOn()
        appLock.onAppForeground()
        assertFalse(locked)
    }

    @Test
    fun aFreshOpenLocks() {
        appLock.turnOn()
        appLock.lock()
        assertTrue(locked)
    }

    // The screen lock is a screen of its own, so typing a PIN sends Kanakku to the background.
    // Its answer can arrive before or after Kanakku is back on screen; both orders must work.

    @Test
    fun anUnlockThatArrivesBeforeTheReturnStaysUnlocked() {
        settings.setLockTimeout(LockTimeout.Immediately)
        appLock.turnOn()
        appLock.lock()
        appLock.onAppBackground()
        clockMillis += 5_000
        appLock.unlock()
        appLock.onAppForeground()
        assertFalse(locked)
    }

    @Test
    fun anUnlockThatArrivesAfterTheReturnStaysUnlocked() {
        settings.setLockTimeout(LockTimeout.Immediately)
        appLock.turnOn()
        appLock.lock()
        appLock.onAppBackground()
        clockMillis += 5_000
        appLock.onAppForeground()
        appLock.unlock()
        assertFalse(locked)
    }

    @Test
    fun turningOnFromSettingsDoesNotLockAtOnceInEitherOrder() {
        settings.setLockTimeout(LockTimeout.Immediately)
        appLock.unlock()

        // The answer arrives after the return.
        appLock.onAppBackground()
        clockMillis += 5_000
        appLock.onAppForeground()
        appLock.turnOn()
        assertFalse(locked)

        // The answer arrives before the return.
        appLock.turnOff()
        appLock.onAppBackground()
        clockMillis += 5_000
        appLock.turnOn()
        appLock.onAppForeground()
        assertFalse(locked)
    }

    @Test
    fun watchingFollowsTheAppOnceEvenWhenCalledTwice() {
        val processLifecycle = FakeLifecycle()
        appLock.watch(processLifecycle)
        appLock.watch(processLifecycle)
        assertEquals(1, processLifecycle.observers.size)

        appLock.turnOn()
        val observer = processLifecycle.observers.single() as DefaultLifecycleObserver
        val owner = object : LifecycleOwner {
            override val lifecycle: Lifecycle = processLifecycle
        }
        observer.onStop(owner)
        clockMillis += 60_000
        observer.onStart(owner)
        assertTrue(locked)
    }

    /** A lifecycle that only keeps its observers, so the test can call them. */
    private class FakeLifecycle : Lifecycle() {
        val observers = mutableListOf<LifecycleObserver>()
        override val currentState: State = State.CREATED

        override fun addObserver(observer: LifecycleObserver) {
            observers += observer
        }

        override fun removeObserver(observer: LifecycleObserver) {
            observers -= observer
        }
    }
}
