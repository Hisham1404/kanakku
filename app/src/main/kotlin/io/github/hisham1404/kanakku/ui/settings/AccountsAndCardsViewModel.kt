package io.github.hisham1404.kanakku.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.SaveFailure
import io.github.hisham1404.kanakku.ui.model.AccountForm
import io.github.hisham1404.kanakku.ui.model.AccountsSource
import io.github.hisham1404.kanakku.ui.model.NotAddedDigits
import io.github.hisham1404.kanakku.ui.model.YourAccount
import io.github.hisham1404.kanakku.ui.model.addForm
import io.github.hisham1404.kanakku.ui.model.restoreTarget
import io.github.hisham1404.kanakku.ui.model.toForm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn

/**
 * Settings > Accounts and cards (decisions 26 and 43): your accounts and cards, the form that adds
 * or changes one, and the digits SMS named that are not one of yours.
 *
 * @param appScope a coroutine scope that lives as long as the app. Saves run there, so leaving the
 * screen while one runs does not cut it short.
 */
class AccountsAndCardsViewModel(
    private val accounts: AccountsSource,
    private val appScope: CoroutineScope,
) : ViewModel() {

    /** Your accounts and cards, archived ones last, or null until they load. */
    val yours: StateFlow<List<YourAccount>?> = accounts.accounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /**
     * Each group of digits SMS named that is not one of yours, or null while the stored SMS are
     * read, which takes a moment with a big inbox.
     */
    val notAdded: StateFlow<List<NotAddedDigits>?> = accounts.notAdded
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /**
     * The form, or null while the list shows. It is Compose state rather than a flow, so each key
     * press reaches its field at once; a flow can arrive a frame late and move the cursor.
     * `private set` lets only this class change it.
     */
    var form: AccountForm? by mutableStateOf(null)
        private set

    private val saving = SaveFailure()

    /** True after a change failed to save (decision 41): the screen says so, then calls [clearSaveFailed]. */
    val saveFailed: StateFlow<Boolean> = saving.failed

    /** The screen has shown that a change failed to save. */
    fun clearSaveFailed() = saving.clear()

    // The save in progress, if any, so a second tap on Save does not save twice.
    private var savingJob: Job? = null

    /** "Add an account or card": an empty form. */
    fun startAdding() {
        form = AccountForm()
    }

    /**
     * The button on digits SMS named (decision 43). "Restore", on the digits of an account you
     * archived, brings that account back at once rather than adding a second one. "Add" opens the
     * form filled in from them: a debit card's form is your bank account there with the card added,
     * when that bank has one ([addForm]).
     */
    fun addOrRestore(group: NotAddedDigits) {
        saving.launchIn(appScope) {
            // Read from the source, not [yours], which may not have loaded yet.
            val yours = accounts.accounts.first()
            val archived = restoreTarget(group, yours)
            if (archived != null) accounts.setArchived(archived.id, archived = false) else form = group.addForm(yours)
        }
    }

    /** A tap on one of your accounts: the form, filled in from everything stored on it. */
    fun startEditing(account: YourAccount) {
        form = account.toForm()
    }

    /** You typed or chose something in the form. */
    fun onFormChange(changed: AccountForm) {
        form = changed
    }

    /** The form's close button, or Back. */
    fun closeForm() {
        form = null
    }

    /**
     * Saves the form: adds the account, or saves the changes to it. The form closes once it is
     * saved; a save that fails leaves it open with what you typed (decision 41).
     */
    fun save() {
        val current = form ?: return
        val draft = current.toDraft() ?: return
        if (savingJob?.isActive == true) return
        savingJob = saving.launchIn(appScope) {
            val id = current.id
            if (id == null) accounts.add(draft) else accounts.update(id, draft)
            form = null
        }
    }

    /**
     * Archive, or Restore, in the form of an account you have. Its transactions stay; an archived
     * account's are kept but not counted until you bring it back (decision 26).
     */
    fun setArchived(archived: Boolean) {
        val id = form?.id ?: return
        saving.launchIn(appScope) {
            accounts.setArchived(id, archived)
            form = null
        }
    }

    /** "Restore" on digits that are an account you archived: brings that account back. */
    fun restore(account: YourAccount) {
        saving.launchIn(appScope) { accounts.setArchived(account.id, archived = false) }
    }
}
