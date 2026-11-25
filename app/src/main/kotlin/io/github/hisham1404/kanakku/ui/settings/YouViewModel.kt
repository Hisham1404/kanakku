package io.github.hisham1404.kanakku.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import io.github.hisham1404.kanakku.ui.SaveFailure
import io.github.hisham1404.kanakku.ui.model.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/** A UPI ID: something, an @, then the bank's handle, with no spaces: "nikhil@okexample". */
private val UPI_ID = Regex("[^\\s@]+@[^\\s@]+")

/**
 * Settings > You (decision 16): the names your banks print for you and your own UPI IDs. The
 * ledger reads them to tell a payment to yourself from one to someone else. Nothing is prefilled:
 * the lists start empty until you add to them.
 *
 * Each change is saved with a ledger rebuild request, and throws if it cannot be saved; the field
 * then keeps what you typed (decision 41).
 *
 * @param appScope a coroutine scope that lives as long as the app, for the saves.
 */
class YouViewModel(
    private val settings: SettingsStore,
    private val appScope: CoroutineScope,
) : ViewModel() {

    /** The names your banks print for you, as saved. */
    val names: StateFlow<List<String>> = settings.selfNames

    /** Your own UPI IDs, as saved. */
    val upiIds: StateFlow<List<String>> = settings.ownUpiIds

    /**
     * The name being typed. Compose state, so each key press reaches its field at once.
     * `private set` lets only this class change it.
     */
    var nameDraft: String by mutableStateOf("")
        private set

    /** The UPI ID being typed. */
    var upiIdDraft: String by mutableStateOf("")
        private set

    private val saving = SaveFailure()

    /** True after a change failed to save (decision 41): the screen says so, then calls [clearSaveFailed]. */
    val saveFailed: StateFlow<Boolean> = saving.failed

    /** The screen has shown that a change failed to save. */
    fun clearSaveFailed() = saving.clear()

    /** True when Add can save the name typed: it is not blank. */
    val canAddName: Boolean get() = nameDraft.isNotBlank()

    /** True when Add can save the UPI ID typed: it reads like one, such as "nikhil@okexample". */
    val canAddUpiId: Boolean get() = UPI_ID.matches(upiIdDraft.trim())

    fun onNameDraftChange(text: String) {
        nameDraft = text
    }

    fun onUpiIdDraftChange(text: String) {
        upiIdDraft = text
    }

    /**
     * Adds the name typed. The field empties once it is saved. A name already there, in any
     * case, is not added twice: banks print names in capitals, and the ledger ignores case.
     */
    fun addName() {
        val name = nameDraft.trim()
        if (name.isEmpty()) return
        val current = names.value
        if (current.any { it.equals(name, ignoreCase = true) }) {
            nameDraft = ""
            return
        }
        saving.launchIn(appScope) {
            settings.setSelfNames(current + name)
            nameDraft = ""
        }
    }

    /** Takes [name] off the list. */
    fun removeName(name: String) {
        val current = names.value
        saving.launchIn(appScope) { settings.setSelfNames(current - name) }
    }

    /** Adds the UPI ID typed, the same way as [addName]. */
    fun addUpiId() {
        val upiId = upiIdDraft.trim()
        if (!UPI_ID.matches(upiId)) return
        val current = upiIds.value
        if (current.any { it.equals(upiId, ignoreCase = true) }) {
            upiIdDraft = ""
            return
        }
        saving.launchIn(appScope) {
            settings.setOwnUpiIds(current + upiId)
            upiIdDraft = ""
        }
    }

    /** Takes [upiId] off the list. */
    fun removeUpiId(upiId: String) {
        val current = upiIds.value
        saving.launchIn(appScope) { settings.setOwnUpiIds(current - upiId) }
    }
}
