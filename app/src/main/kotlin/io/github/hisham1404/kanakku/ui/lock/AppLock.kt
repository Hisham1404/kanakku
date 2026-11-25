package io.github.hisham1404.kanakku.ui.lock

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import io.github.hisham1404.kanakku.ui.model.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Decides when Kanakku is locked. It is plain Kotlin, so its rules are unit tested.
 *
 * It starts locked. It locks again on a fresh open of the app (MainActivity calls [lock]), and
 * when the app comes back after the lock timeout or longer in the background. The lock screen
 * shows while [isLocked] is true and the lock is turned on in [settings]; with the lock off,
 * [isLocked] changes nothing.
 *
 * @param now a clock in milliseconds that only moves forward, even when the phone's time is
 * changed: `SystemClock.elapsedRealtime` in the app, a fake in tests.
 */
class AppLock(
    private val settings: SettingsStore,
    private val now: () -> Long,
) {
    private val lockedFlow = MutableStateFlow(true)

    /** True until the fingerprint or the screen lock passes. */
    val isLocked: StateFlow<Boolean> = lockedFlow.asStateFlow()

    // When the app last went to the background, or null while it is on screen.
    private var backgroundSince: Long? = null

    /** Locks now, as on a fresh open of the app. */
    fun lock() {
        lockedFlow.value = true
    }

    /** Unlocks, after the fingerprint or the screen lock passed. */
    fun unlock() {
        lockedFlow.value = false
        // The screen lock is a screen of its own, so asking for it sends the app to the
        // background. That time away does not count against the timeout.
        backgroundSince = null
    }

    /**
     * Turns the lock on after the fingerprint or screen lock passed. It unlocks first and then
     * turns the lock on, so the lock screen never covers the screen that just turned it on.
     * This is the only way the app turns the lock on.
     */
    fun turnOn() {
        unlock()
        settings.setAppLockEnabled(true)
    }

    /** Turns the lock off. */
    fun turnOff() {
        settings.setAppLockEnabled(false)
    }

    /** The whole app went to the background: start counting. */
    fun onAppBackground() {
        backgroundSince = now()
    }

    /** The app is back on screen: lock it if it was away for the timeout or longer. */
    fun onAppForeground() {
        val since = backgroundSince ?: return
        backgroundSince = null
        val awayMillis = now() - since
        if (settings.appLockEnabled.value && awayMillis >= settings.lockTimeout.value.millis) {
            lock()
        }
    }

    /**
     * Follows MainActivity going to the background and coming back (decision 29): its own stop
     * starts the count, so "Immediately" locks on every return, however quick. The process-wide
     * lifecycle would only report the app stopped 0.7 seconds after its last screen went.
     *
     * Turning the phone also stops the activity, to rebuild it; [isChangingConfigurations] is
     * true then, and that stop does not count. Each new activity calls this with its own
     * [activityLifecycle], which ends with that activity.
     */
    fun watch(activityLifecycle: Lifecycle, isChangingConfigurations: () -> Boolean) {
        // An object expression makes a one-off object, like an inline class in Java or a
        // literal object with methods in JavaScript.
        activityLifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) = onAppForeground()

                override fun onStop(owner: LifecycleOwner) {
                    if (!isChangingConfigurations()) onAppBackground()
                }
            },
        )
    }
}

/**
 * True when the lock screen shows instead of the app: while the settings are still being read,
 * since the app cannot yet know whether the lock is on (decision 15: the lock fails closed), and
 * while the lock is on and not passed.
 */
fun lockScreenShows(settingsLoaded: Boolean, lockOn: Boolean, locked: Boolean): Boolean =
    !settingsLoaded || (lockOn && locked)
