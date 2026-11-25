package io.github.hisham1404.kanakku.ui.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Settings kept in memory, for previews and tests. Every save succeeds at once, and the values
 * reset when the process ends. The app itself uses the saved store (data/SavedSettingsStore.kt).
 *
 * The mutable flows stay private, so only this class can change them.
 *
 * @param selfNames the names to start with: the design's sample names, so the Settings preview
 * has something to show. The saved store starts with none (decision 16).
 */
class FakeSettingsStore(selfNames: List<String> = SampleSelfNames) : SettingsStore {
    private val hideAmountsFlow = MutableStateFlow(false)
    private val appLockFlow = MutableStateFlow(false)
    private val lockTimeoutFlow = MutableStateFlow(LockTimeout.Default)
    private val amountsInNotificationsFlow = MutableStateFlow(false)
    private val countCashFlow = MutableStateFlow(true)
    private val setupFinishedFlow = MutableStateFlow(false)
    private val selfNamesFlow = MutableStateFlow(selfNames)
    private val ownUpiIdsFlow = MutableStateFlow(emptyList<String>())

    override val hideAmounts: StateFlow<Boolean> = hideAmountsFlow.asStateFlow()

    /** Always true: there is nothing to read. */
    override val loaded: StateFlow<Boolean> = MutableStateFlow(true).asStateFlow()
    override val appLockEnabled: StateFlow<Boolean> = appLockFlow.asStateFlow()
    override val lockTimeout: StateFlow<LockTimeout> = lockTimeoutFlow.asStateFlow()
    override val amountsInNotifications: StateFlow<Boolean> = amountsInNotificationsFlow.asStateFlow()
    override val countCashWithdrawalsAsSpend: StateFlow<Boolean> = countCashFlow.asStateFlow()
    override val setupFinished: StateFlow<Boolean> = setupFinishedFlow.asStateFlow()
    override val selfNames: StateFlow<List<String>> = selfNamesFlow.asStateFlow()
    override val ownUpiIds: StateFlow<List<String>> = ownUpiIdsFlow.asStateFlow()

    /** Always false: a save in memory cannot fail. */
    override val saveFailed: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()

    override fun setHideAmounts(hidden: Boolean) {
        hideAmountsFlow.value = hidden
    }

    override fun setAppLockEnabled(enabled: Boolean) {
        appLockFlow.value = enabled
    }

    override fun setLockTimeout(timeout: LockTimeout) {
        lockTimeoutFlow.value = timeout
    }

    override fun setAmountsInNotifications(shown: Boolean) {
        amountsInNotificationsFlow.value = shown
    }

    override fun setCountCashWithdrawalsAsSpend(counted: Boolean) {
        countCashFlow.value = counted
    }

    override fun setSetupFinished(finished: Boolean) {
        setupFinishedFlow.value = finished
    }

    override fun clearSaveFailed() = Unit

    override suspend fun setSelfNames(names: List<String>) {
        selfNamesFlow.value = names
    }

    override suspend fun setOwnUpiIds(upiIds: List<String>) {
        ownUpiIdsFlow.value = upiIds
    }
}

/** The Settings board's sample names (invented, from the design's data sheet). */
private val SampleSelfNames = listOf("NIKHIL MENON", "N MENON")
