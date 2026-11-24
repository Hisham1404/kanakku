package io.github.hisham1404.kanakku.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.lock.AppLock
import io.github.hisham1404.kanakku.ui.model.LockSetupUiState
import io.github.hisham1404.kanakku.ui.model.SettingsStore
import io.github.hisham1404.kanakku.ui.model.buildLockSetupUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Step 4's state holder. The two privacy switches change their settings at once. The lock
 * switch is only a choice until "Turn on lock" and the fingerprint pass, so it lives here.
 */
class LockSetupViewModel(
    private val settings: SettingsStore,
    private val appLock: AppLock,
) : ViewModel() {

    private val lockChoice = MutableStateFlow(true)

    /** The three switches. It starts from the current settings, so the step never draws empty. */
    val state: StateFlow<LockSetupUiState> = combine(
        lockChoice,
        settings.hideAmounts,
        settings.amountsInNotifications,
    ) { lock, hide, amountsShown -> buildLockSetupUiState(lock, hide, amountsShown) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            initialValue = buildLockSetupUiState(
                lockChoice = lockChoice.value,
                hideAmounts = settings.hideAmounts.value,
                amountsInNotifications = settings.amountsInNotifications.value,
            ),
        )

    /** "Lock when I open Kanakku". */
    fun setLockChoice(on: Boolean) {
        lockChoice.value = on
    }

    /** "Hide amounts until I tap": the same switch as the eye button on Home. */
    fun setHideAmounts(hidden: Boolean) {
        settings.setHideAmounts(hidden)
    }

    /** "No amounts in notifications": the opposite of Settings' "Amounts in notifications". */
    fun setNoAmountsInNotifications(noAmounts: Boolean) {
        settings.setAmountsInNotifications(!noAmounts)
    }

    /** The fingerprint or screen lock passed: the lock goes on, and setup is done. */
    fun finishWithLock() {
        appLock.turnOn()
        settings.setSetupFinished(true)
    }

    /** Setup is done without the lock. It can be turned on later in Settings. */
    fun finishWithoutLock() {
        settings.setSetupFinished(true)
    }
}
