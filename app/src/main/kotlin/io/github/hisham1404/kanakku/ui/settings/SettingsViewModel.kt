package io.github.hisham1404.kanakku.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.lock.AppLock
import io.github.hisham1404.kanakku.ui.model.InboxReader
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.LockTimeout
import io.github.hisham1404.kanakku.ui.model.SettingsStore
import io.github.hisham1404.kanakku.ui.model.SettingsUiState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Settings' state holder. Every switch reads and writes [SettingsStore], so a change here shows
 * everywhere at once: "Hide amounts" is the same switch as the eye button on Home.
 */
class SettingsViewModel(
    private val settings: SettingsStore,
    private val appLock: AppLock,
    ledger: LedgerSource,
    private val inbox: InboxReader,
) : ViewModel() {

    // The switches, gathered first: `combine` takes at most five typed streams at a time.
    private val switches = combine(
        settings.hideAmounts,
        settings.appLockEnabled,
        settings.lockTimeout,
        settings.amountsInNotifications,
        settings.countCashWithdrawalsAsSpend,
    ) { hideAmounts, appLockOn, lockTimeout, amountsInNotifications, countCash ->
        Switches(hideAmounts, appLockOn, lockTimeout, amountsInNotifications, countCash)
    }

    // Your names and your own UPI IDs, for the You section (decision 16), as one pair.
    private val you = combine(settings.selfNames, settings.ownUpiIds) { names, upiIds -> names to upiIds }

    /** What Settings shows, or null until every source has answered once. */
    val state: StateFlow<SettingsUiState?> = combine(
        switches,
        you,
        ledger.unknownMessageCount,
        inbox.templates,
        inbox.scan,
    ) { switches, (selfNames, ownUpiIds), unknownMessages, templates, scan ->
        // `(selfNames, ownUpiIds)` takes the pair apart, like destructuring in JavaScript.
        SettingsUiState(
            hideAmounts = switches.hideAmounts,
            appLockOn = switches.appLockOn,
            lockTimeout = switches.lockTimeout,
            amountsInNotifications = switches.amountsInNotifications,
            countCashWithdrawals = switches.countCash,
            selfNames = selfNames.joinToString(", "),
            ownUpiIds = ownUpiIds.joinToString(", "),
            unknownMessages = unknownMessages,
            templates = templates,
            scan = scan,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /**
     * True after a switch could not be saved (decision 41). The switch has gone back to what is
     * saved; the screen says so, then calls [clearSaveFailed].
     */
    val saveFailed: StateFlow<Boolean> = settings.saveFailed

    /** The screen has said that a switch could not be saved. */
    fun clearSaveFailed() = settings.clearSaveFailed()

    /** "Hide amounts". */
    fun setHideAmounts(hidden: Boolean) {
        settings.setHideAmounts(hidden)
    }

    /** "App lock" on, after the fingerprint or screen lock passed. */
    fun turnOnLock() {
        appLock.turnOn()
    }

    /** "App lock" off. You are already in the app, so it needs no fingerprint. */
    fun turnOffLock() {
        appLock.turnOff()
    }

    /** "Lock again after". */
    fun setLockTimeout(timeout: LockTimeout) {
        settings.setLockTimeout(timeout)
    }

    /** "Amounts in notifications". */
    fun setAmountsInNotifications(shown: Boolean) {
        settings.setAmountsInNotifications(shown)
    }

    /** "Count cash withdrawals as spend". */
    fun setCountCashWithdrawals(counted: Boolean) {
        settings.setCountCashWithdrawalsAsSpend(counted)
    }

    /** "Scan the inbox again". Does nothing while a read is running. */
    fun scanAgain() {
        inbox.startScan()
    }

    /** The five switches, as one value. */
    private data class Switches(
        val hideAmounts: Boolean,
        val appLockOn: Boolean,
        val lockTimeout: LockTimeout,
        val amountsInNotifications: Boolean,
        val countCash: Boolean,
    )
}
