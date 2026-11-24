package io.github.hisham1404.kanakku.ui.onboarding

import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.model.AccountNameRow
import io.github.hisham1404.kanakku.ui.model.FoundAccount
import io.github.hisham1404.kanakku.ui.model.InboxReader
import io.github.hisham1404.kanakku.ui.model.buildAccountNameRows
import io.github.hisham1404.kanakku.ui.model.chosenNames
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Step 3's state holder: the accounts and cards the read found, and the names you type for them.
 *
 * @param appScope a coroutine scope that lives as long as the app. The save runs there, not in
 * this ViewModel's own scope, so it finishes even if you leave the step while it runs.
 */
class NameAccountsViewModel(
    private val inbox: InboxReader,
    private val appScope: CoroutineScope,
) : ViewModel() {

    /** What the read found, or null until the reader's first answer arrives. */
    val accounts: StateFlow<List<FoundAccount>?> = inbox.foundAccounts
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
    private var saving: Job? = null

    /** The rows to show for [accounts]: each with the name in its field. */
    fun rows(accounts: List<FoundAccount>): List<AccountNameRow> = buildAccountNameRows(accounts, typed)

    /** You typed in the field for account [id]. */
    fun onNameChange(id: Long, name: String) {
        typed[id] = name
    }

    /** Saves a name for each of [accounts]. [saved] turns true when that is done. */
    fun save(accounts: List<FoundAccount>) {
        if (saving?.isActive == true) return
        val names = chosenNames(accounts, typed)
        saving = appScope.launch {
            inbox.nameAccounts(names)
            savedFlow.value = true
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
