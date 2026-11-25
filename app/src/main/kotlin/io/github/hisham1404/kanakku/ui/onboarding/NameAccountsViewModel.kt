package io.github.hisham1404.kanakku.ui.onboarding

import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.SaveFailure
import io.github.hisham1404.kanakku.ui.model.AccountNameRow
import io.github.hisham1404.kanakku.ui.model.AccountsSource
import io.github.hisham1404.kanakku.ui.model.FoundAccount
import io.github.hisham1404.kanakku.ui.model.InboxReader
import io.github.hisham1404.kanakku.ui.model.NotAddedDigits
import io.github.hisham1404.kanakku.ui.model.addForm
import io.github.hisham1404.kanakku.ui.model.buildAccountNameRows
import io.github.hisham1404.kanakku.ui.model.chosenNames
import io.github.hisham1404.kanakku.ui.model.restoreTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn

/**
 * Step 3's state holder: the accounts and cards the read found, the names you type for them, and
 * the digits SMS named that are not one of them (decision 43).
 *
 * @param yourAccounts your accounts and cards, for the digits that are not one of them and their
 * Add button.
 * @param appScope a coroutine scope that lives as long as the app. The save runs there, not in
 * this ViewModel's own scope, so it finishes even if you leave the step while it runs.
 */
class NameAccountsViewModel(
    private val inbox: InboxReader,
    private val yourAccounts: AccountsSource,
    private val appScope: CoroutineScope,
) : ViewModel() {

    /** What the read found, or null until the reader's first answer arrives. */
    val accounts: StateFlow<List<FoundAccount>?> = inbox.foundAccounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /**
     * Each group of digits SMS named that is not one of your accounts, with how many messages
     * named it, or null while the stored SMS are read (decision 43).
     */
    val notAdded: StateFlow<List<NotAddedDigits>?> = yourAccounts.notAdded
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    // What you have typed, by account id. It is Compose state rather than a flow, so each key
    // press reaches its field at once; a flow can arrive a frame late and move the cursor.
    private val typed = mutableStateMapOf<Long, String>()

    // A MutableStateFlow holds one current value and tells its collectors when it changes; only
    // this class can change it, and the screen reads the read-only [saved] below.
    private val savedFlow = MutableStateFlow(false)

    /** True once Continue has saved the names, until the screen has moved on to step 4. */
    val saved: StateFlow<Boolean> = savedFlow.asStateFlow()

    // The save in progress, if any. A Job is a handle on a running coroutine: it says whether
    // that coroutine is still running, so a second tap on Continue does not save twice.
    private var savingJob: Job? = null

    private val saving = SaveFailure()

    /** True after a change failed to save (decision 41): the screen says so, then calls [clearSaveFailed]. */
    val saveFailed: StateFlow<Boolean> = saving.failed

    /** The screen has shown that a change failed to save. */
    fun clearSaveFailed() = saving.clear()

    /** The rows to show for [accounts]: each with the name in its field. */
    fun rows(accounts: List<FoundAccount>): List<AccountNameRow> = buildAccountNameRows(accounts, typed)

    /** You typed in the field for account [id]. */
    fun onNameChange(id: Long, name: String) {
        typed[id] = name
    }

    /** Saves a name for each of [accounts]. [saved] turns true when that is done. */
    fun save(accounts: List<FoundAccount>) {
        if (savingJob?.isActive == true) return
        val names = chosenNames(accounts, typed)
        // A failed save leaves step 3 on screen with what you typed, and says so (decision 41).
        savingJob = saving.launchIn(appScope) {
            inbox.nameAccounts(names)
            savedFlow.value = true
        }
    }

    /**
     * "Add" on digits SMS named: they become one of your accounts, named after their bank, and
     * join the list above to be named (decision 43). A debit card goes on your bank account at
     * that bank when it has one ([addForm]). Digits of an account you archived bring that account
     * back instead of adding a second one.
     */
    fun add(group: NotAddedDigits) {
        saving.launchIn(appScope) {
            val yours = yourAccounts.accounts.first()
            val archived = restoreTarget(group, yours)
            if (archived != null) {
                yourAccounts.setArchived(archived.id, archived = false)
                // return@launchIn leaves only this block, like `return` in a JavaScript arrow function.
                return@launchIn
            }
            val form = group.addForm(yours)
            // toDraft() is never null here: the form from SMS digits, or from your account, has a name and a bank.
            val draft = form.toDraft() ?: return@launchIn
            val id = form.id
            if (id == null) yourAccounts.add(draft) else yourAccounts.update(id, draft)
        }
    }

    /**
     * The screen has moved on to step 4. Step 3 stays on the back stack under it, so this turns
     * [saved] off again: Back then shows step 3 instead of moving straight on.
     */
    fun onMovedOn() {
        savedFlow.value = false
    }
}
