package io.github.hisham1404.kanakku.data

import android.util.Log
import io.github.hisham1404.kanakku.ui.model.LockTimeout
import io.github.hisham1404.kanakku.ui.model.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The settings the screens share, kept in the encrypted database's settings table (decision 14).
 *
 * It reads every setting once, on [io], and only then turns [loaded] true (decision 15). Until
 * then the app shows the lock screen; if the read fails, [loaded] stays false and the app stays on
 * the lock screen, so a broken read never shows the ledger unlocked.
 *
 * A switch shows its new value at once and is saved in the background. If the save fails, the
 * switch goes back to the value the database holds and [saveFailed] turns true: a lock that shows
 * "on" but was never saved would be off again after a restart.
 *
 * @param repository makes the settings repository. Making it opens the database and unwraps its
 * key, so it is only ever called on [io], never on the main thread (decision 27).
 * @param scope where the first read and the saves run. It lasts as long as the app.
 * @param io the thread pool for disk work; tests pass their own.
 */
class SavedSettingsStore(
    private val repository: () -> SettingsRepository,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SettingsStore {
    // One save at a time, in the order they were asked for, so the last switch you flip wins.
    private val writes = Mutex()

    private val loadedFlow = MutableStateFlow(false)
    private val saveFailedFlow = MutableStateFlow(false)
    private val selfNamesFlow = MutableStateFlow(emptyList<String>())
    private val ownUpiIdsFlow = MutableStateFlow(emptyList<String>())

    private val hideAmountsSetting = Setting(KEY_HIDE_AMOUNTS, false) { it == "true" }
    private val appLockSetting = Setting(KEY_APP_LOCK, false) { it == "true" }
    private val lockTimeoutSetting = Setting(KEY_LOCK_TIMEOUT, LockTimeout.Default) { stored ->
        LockTimeout.entries.firstOrNull { it.name == stored } ?: LockTimeout.Default
    }
    private val amountsInNotificationsSetting = Setting(KEY_AMOUNTS_IN_NOTIFICATIONS, false) { it == "true" }

    // The same key the ledger reads (SettingsRepository): on unless it says "false".
    private val countCashSetting = Setting(SettingsRepository.KEY_COUNT_CASH, true) { it != "false" }
    private val setupFinishedSetting = Setting(KEY_SETUP_FINISHED, false) { it == "true" }

    private val switches = listOf(
        hideAmountsSetting,
        appLockSetting,
        lockTimeoutSetting,
        amountsInNotificationsSetting,
        countCashSetting,
        setupFinishedSetting,
    )

    override val loaded: StateFlow<Boolean> = loadedFlow.asStateFlow()
    override val saveFailed: StateFlow<Boolean> = saveFailedFlow.asStateFlow()
    override val hideAmounts: StateFlow<Boolean> = hideAmountsSetting.flow.asStateFlow()
    override val appLockEnabled: StateFlow<Boolean> = appLockSetting.flow.asStateFlow()
    override val lockTimeout: StateFlow<LockTimeout> = lockTimeoutSetting.flow.asStateFlow()
    override val amountsInNotifications: StateFlow<Boolean> = amountsInNotificationsSetting.flow.asStateFlow()
    override val countCashWithdrawalsAsSpend: StateFlow<Boolean> = countCashSetting.flow.asStateFlow()
    override val setupFinished: StateFlow<Boolean> = setupFinishedSetting.flow.asStateFlow()
    override val selfNames: StateFlow<List<String>> = selfNamesFlow.asStateFlow()
    override val ownUpiIds: StateFlow<List<String>> = ownUpiIdsFlow.asStateFlow()

    // `init` runs when the store is made: start the first read at once.
    init {
        scope.launch { load() }
    }

    override fun setHideAmounts(hidden: Boolean) = hideAmountsSetting.change(hidden)

    override fun setAppLockEnabled(enabled: Boolean) = appLockSetting.change(enabled)

    override fun setLockTimeout(timeout: LockTimeout) = lockTimeoutSetting.change(timeout)

    override fun setAmountsInNotifications(shown: Boolean) = amountsInNotificationsSetting.change(shown)

    override fun setCountCashWithdrawalsAsSpend(counted: Boolean) = countCashSetting.change(counted)

    override fun setSetupFinished(finished: Boolean) = setupFinishedSetting.change(finished)

    override fun clearSaveFailed() {
        saveFailedFlow.value = false
    }

    override suspend fun setSelfNames(names: List<String>) {
        // setSelfNames saves the names and the rebuild request together, and throws if it fails.
        selfNamesFlow.value = withContext(io) {
            val settings = repository()
            settings.setSelfNames(names)
            settings.selfNames()
        }
    }

    override suspend fun setOwnUpiIds(upiIds: List<String>) {
        ownUpiIdsFlow.value = withContext(io) {
            val settings = repository()
            settings.setOwnUpiIds(upiIds)
            settings.ownUpiIds()
        }
    }

    /** Reads every setting, then turns [loaded] true. A failed read leaves it false. */
    private suspend fun load() {
        try {
            val names = withContext(io) {
                val settings = repository()
                switches.forEach { it.read(settings) }
                settings.selfNames() to settings.ownUpiIds()
            }
            switches.forEach { it.show() }
            selfNamesFlow.value = names.first
            ownUpiIdsFlow.value = names.second
            loadedFlow.value = true
        } catch (e: CancellationException) {
            // A cancelled coroutine must stay cancelled: pass it on.
            throw e
        } catch (e: Exception) {
            // The class name only: an error's message could hold stored text.
            Log.w(TAG, "Settings could not be read, so the app stays locked: ${e.javaClass.simpleName}")
        }
    }

    /**
     * One switch or choice: what the screens see ([flow]) and what the database last held
     * ([stored]). `inner` lets it use the store's own scope, lock and repository.
     *
     * @param parse turns the stored text, or null when nothing is stored, into the value.
     */
    private inner class Setting<T>(private val key: String, default: T, private val parse: (String?) -> T) {
        val flow = MutableStateFlow(default)
        private var stored: T = default

        /** Reads the stored value. Runs on [io]. */
        suspend fun read(settings: SettingsRepository) {
            stored = parse(settings.get(key))
        }

        /** Shows the stored value. */
        fun show() {
            flow.value = stored
        }

        /** Shows [value] at once and saves it in the background. */
        fun change(value: T) {
            flow.value = value
            scope.launch { save() }
        }

        private suspend fun save() {
            writes.withLock {
                // The value now showing, which is the latest one asked for.
                val value = flow.value
                try {
                    // An enum's toString is its name, and a Boolean's is "true" or "false".
                    withContext(io) { repository().put(key, value.toString()) }
                    stored = value
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "A setting was not saved: ${e.javaClass.simpleName}")
                    flow.value = stored
                    saveFailedFlow.value = true
                }
            }
        }
    }

    companion object {
        private const val TAG = "SavedSettingsStore"

        /** "true" while every amount is hidden. */
        const val KEY_HIDE_AMOUNTS = "ui.hide_amounts"

        /** "true" while the app lock is on. */
        const val KEY_APP_LOCK = "lock.enabled"

        /** The lock timeout's name, such as "OneMinute". */
        const val KEY_LOCK_TIMEOUT = "lock.timeout"

        /** "true" when notifications may show amounts. */
        const val KEY_AMOUNTS_IN_NOTIFICATIONS = "notifications.amounts"

        /** "true" once the setup steps are done. */
        const val KEY_SETUP_FINISHED = "setup.finished"
    }
}
