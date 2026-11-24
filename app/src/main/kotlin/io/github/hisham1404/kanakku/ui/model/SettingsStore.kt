package io.github.hisham1404.kanakku.ui.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The app settings the screens share. For now it keeps them in memory only, so they reset when
 * the app's process ends; a saved settings file replaces it later.
 *
 * Replace it before the real ledger is connected. When Android ends the process in the
 * background, this store comes back with the lock off and setup not done, so the app would show
 * the ledger unlocked. The saved store (not `androidx.security:security-crypto`, CLAUDE.md
 * rule 7) starts with [loaded] false and reads the app lock, its timeout and [setupFinished]
 * before it turns [loaded] true.
 *
 * A StateFlow always holds a current value and tells its collectors when it changes, like a
 * small observable store. The mutable one stays private, so only this class can change it.
 */
class SettingsStore {
    private val hideAmountsFlow = MutableStateFlow(false)
    private val appLockFlow = MutableStateFlow(false)
    private val lockTimeoutFlow = MutableStateFlow(LockTimeout.Default)
    private val amountsInNotificationsFlow = MutableStateFlow(false)
    private val countCashFlow = MutableStateFlow(true)
    private val setupFinishedFlow = MutableStateFlow(false)
    private val selfNamesFlow = MutableStateFlow(SampleSelfNames)

    /** True while the eye button on Home hides every amount (design kit 5). */
    val hideAmounts: StateFlow<Boolean> = hideAmountsFlow.asStateFlow()

    /**
     * True once the settings have been read. This store keeps them in memory, so it is always
     * true. A store that reads a file starts at false, and the app shows nothing until it turns
     * true, so the ledger never shows before the app knows whether the lock is on.
     */
    val loaded: StateFlow<Boolean> = MutableStateFlow(true).asStateFlow()

    /** True when Kanakku asks for your fingerprint or screen lock when it opens. */
    val appLockEnabled: StateFlow<Boolean> = appLockFlow.asStateFlow()

    /** How long Kanakku can stay in the background before the lock asks again. */
    val lockTimeout: StateFlow<LockTimeout> = lockTimeoutFlow.asStateFlow()

    /** True when notifications may show amounts. Off unless you turn it on. */
    val amountsInNotifications: StateFlow<Boolean> = amountsInNotificationsFlow.asStateFlow()

    /** True when cash taken out at an ATM counts as spend on the day it is withdrawn. */
    val countCashWithdrawalsAsSpend: StateFlow<Boolean> = countCashFlow.asStateFlow()

    /** True once the four setup steps are done, so the app opens on Home. */
    val setupFinished: StateFlow<Boolean> = setupFinishedFlow.asStateFlow()

    /** The names your banks print for you, used to spot transfers between your own accounts. */
    val selfNames: StateFlow<List<String>> = selfNamesFlow.asStateFlow()

    /** Hides or shows every amount in the app. */
    fun setHideAmounts(hidden: Boolean) {
        hideAmountsFlow.value = hidden
    }

    /**
     * Turns the app lock on or off. To turn it on, call `AppLock.turnOn` instead: it unlocks
     * first, so the lock screen never covers the screen that just turned it on.
     */
    fun setAppLockEnabled(enabled: Boolean) {
        appLockFlow.value = enabled
    }

    /** Sets how long Kanakku can stay in the background before the lock asks again. */
    fun setLockTimeout(timeout: LockTimeout) {
        lockTimeoutFlow.value = timeout
    }

    /** Lets notifications show amounts, or not. */
    fun setAmountsInNotifications(shown: Boolean) {
        amountsInNotificationsFlow.value = shown
    }

    /** Counts cash withdrawals as spend, or not. */
    fun setCountCashWithdrawalsAsSpend(counted: Boolean) {
        countCashFlow.value = counted
    }

    /** Marks the setup steps as done, so the app opens on Home from now on. */
    fun setSetupFinished(finished: Boolean) {
        setupFinishedFlow.value = finished
    }
}

/** How long Kanakku can stay in the background before the lock asks again. */
enum class LockTimeout(val seconds: Int) {
    Immediately(0),
    ThirtySeconds(30),
    OneMinute(60),
    FiveMinutes(300),
    ;

    /** The same time in milliseconds, the unit the app's clock counts in. */
    val millis: Long get() = seconds * 1_000L

    // A companion object holds what belongs to the type itself, like a static member in Java or TypeScript.
    companion object {
        /** One minute, until you choose another. */
        val Default = OneMinute
    }
}

/** The Settings board's sample names (invented, from the design's data sheet). */
private val SampleSelfNames = listOf("NIKHIL MENON", "N MENON")
