package io.github.hisham1404.kanakku.ui.model

import kotlinx.coroutines.flow.StateFlow

/**
 * The app settings the screens share. The app uses the saved store (data/SavedSettingsStore.kt),
 * which keeps them in the encrypted database; previews and tests use [FakeSettingsStore].
 *
 * An `interface` lists what a store offers without saying how, like a TypeScript interface, so
 * the screens work the same with either one.
 *
 * A StateFlow always holds a current value and tells its collectors when it changes, like a
 * small observable store.
 */
interface SettingsStore {
    /** True while the eye button on Home hides every amount (design kit 5). */
    val hideAmounts: StateFlow<Boolean>

    /**
     * True once the settings have been read. Until then the app shows the lock screen and nothing
     * else (decision 15), so the ledger never shows before the app knows whether the lock is on. A
     * store that cannot read its settings stays false: the lock fails closed.
     */
    val loaded: StateFlow<Boolean>

    /** True when Kanakku asks for your fingerprint or screen lock when it opens. */
    val appLockEnabled: StateFlow<Boolean>

    /** How long Kanakku can stay in the background before the lock asks again. */
    val lockTimeout: StateFlow<LockTimeout>

    /** True when notifications may show amounts. Off unless you turn it on. */
    val amountsInNotifications: StateFlow<Boolean>

    /** True when cash taken out at an ATM counts as spend on the day it is withdrawn. On by default. */
    val countCashWithdrawalsAsSpend: StateFlow<Boolean>

    /** True once the four setup steps are done, so the app opens on Home. */
    val setupFinished: StateFlow<Boolean>

    /**
     * The names your banks print for you, used to spot transfers between your own accounts
     * (decision 16). Nothing is prefilled: empty until you add one.
     */
    val selfNames: StateFlow<List<String>>

    /** Your own UPI IDs, used the same way as [selfNames]. Empty until you add one. */
    val ownUpiIds: StateFlow<List<String>>

    /**
     * True after a switch or choice could not be saved. The switch has gone back to the value that
     * is saved, and a screen shows a short message, then calls [clearSaveFailed].
     */
    val saveFailed: StateFlow<Boolean>

    /** Hides or shows every amount in the app. */
    fun setHideAmounts(hidden: Boolean)

    /**
     * Turns the app lock on or off. To turn it on, call `AppLock.turnOn` instead: it unlocks
     * first, so the lock screen never covers the screen that just turned it on.
     */
    fun setAppLockEnabled(enabled: Boolean)

    /** Sets how long Kanakku can stay in the background before the lock asks again. */
    fun setLockTimeout(timeout: LockTimeout)

    /** Lets notifications show amounts, or not. */
    fun setAmountsInNotifications(shown: Boolean)

    /** Counts cash withdrawals as spend, or not. The sums read it at once; no rebuild is needed. */
    fun setCountCashWithdrawalsAsSpend(counted: Boolean)

    /** Marks the setup steps as done, so the app opens on Home from now on. */
    fun setSetupFinished(finished: Boolean)

    /** The message about a failed save has been shown. */
    fun clearSaveFailed()

    /**
     * Saves the names you go by, with the ledger rebuild they need (decision 41). `suspend` means
     * it waits for the save; it throws when the save fails, so the screen can say so and keep
     * what you typed.
     */
    suspend fun setSelfNames(names: List<String>)

    /** Saves your own UPI IDs, like [setSelfNames]. Throws when the save fails. */
    suspend fun setOwnUpiIds(upiIds: List<String>)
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
