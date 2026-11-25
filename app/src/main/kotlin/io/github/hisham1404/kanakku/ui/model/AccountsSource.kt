package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update

/**
 * Your accounts and cards, for Settings > Accounts and cards and onboarding's step 3 (decisions 26
 * and 43). The app uses the database-backed one (data/DatabaseAccountsSource.kt); previews and
 * tests use [FakeAccountsSource].
 *
 * Every change is saved with a ledger rebuild request, so a transaction of an account you add or
 * bring back from the archive counts again. A change that cannot be saved throws (decision 41):
 * the screen shows a short message and keeps what you typed.
 */
interface AccountsSource {
    /** Every account and card of yours, archived ones last. */
    val accounts: Flow<List<YourAccount>>

    /**
     * Each group of digits that SMS named but that is not one of your accounts, with how many
     * messages named it and why (decision 43), so no row is left out of the totals without you
     * seeing why. It reads every stored SMS again when a screen starts watching, which takes a
     * moment with a big inbox.
     */
    val notAdded: Flow<List<NotAddedDigits>>

    /** Adds an account and returns its id. Throws when it cannot be saved or is not valid. */
    suspend fun add(account: AccountDraft): Long

    /** Saves changes to account [id]. Throws when it cannot be saved or is not valid. */
    suspend fun update(id: Long, account: AccountDraft)

    /** Archives account [id], or brings it back. Its transactions stay. Throws when it cannot be saved. */
    suspend fun setArchived(id: Long, archived: Boolean)
}

/**
 * One of your accounts or cards.
 *
 * @property digits the account's or card's last digits, as SMS name them.
 * @property cardDigits a bank account's debit cards' last digits.
 * @property statementDay for a card, the day of the month its statement comes.
 * @property dueDay for a card, the day of the month its bill is due.
 */
data class YourAccount(
    val id: Long,
    val name: String,
    val type: AccountType,
    val bank: Bank?,
    val digits: String?,
    val cardDigits: List<String>,
    val statementDay: Int?,
    val dueDay: Int?,
    val archived: Boolean,
) {
    // Like AccountEntity, it prints no name or digits, so a stray log line cannot leak them.
    override fun toString() = "YourAccount(id=$id, type=$type, bank=$bank, archived=$archived)"
}

/** What you typed for an account, to add it or save changes to it. */
data class AccountDraft(
    val name: String,
    val type: AccountType,
    val bank: Bank?,
    val digits: String?,
    val cardDigits: List<String> = emptyList(),
    val statementDay: Int? = null,
    val dueDay: Int? = null,
) {
    // Like AccountEntity, it prints no name or digits, so a stray log line cannot leak them.
    override fun toString() = "AccountDraft(type=$type, bank=$bank)"
}

/**
 * Last digits that SMS named, of [instrument] at [bank], that are not one of your accounts.
 *
 * @property messages how many transaction messages named them.
 */
data class NotAddedDigits(
    val bank: Bank,
    val instrument: Instrument,
    val digits: String,
    val messages: Int,
    val reason: NotAddedReason,
) {
    // Like AccountEntity, it prints no digits, so a stray log line cannot leak them.
    override fun toString() = "NotAddedDigits(bank=$bank, instrument=$instrument, messages=$messages, reason=$reason)"
}

/** Why digits that SMS named are not one of your accounts. The screen words each in strings.xml. */
enum class NotAddedReason {
    /** Fewer than five transactions named them, too few to make an account of. */
    SEEN_TOO_RARELY,

    /** A debit card that could not join a bank account: its bank has none, or more than one, of yours. */
    NO_SINGLE_BANK_ACCOUNT,

    /** They are an account you archived. */
    ARCHIVED,

    /** Named often enough, but no account of yours has them, such as a card first used after setup. */
    NEVER_ADDED,
}

/** Accounts kept in memory, for previews and tests. Every save succeeds. */
class FakeAccountsSource(
    accounts: List<YourAccount> = emptyList(),
    notAdded: List<NotAddedDigits> = emptyList(),
) : AccountsSource {
    private val accountsFlow = MutableStateFlow(accounts)
    override val accounts: Flow<List<YourAccount>> = accountsFlow.asStateFlow()
    override val notAdded: Flow<List<NotAddedDigits>> = flowOf(notAdded)

    override suspend fun add(account: AccountDraft): Long {
        val id = (accountsFlow.value.maxOfOrNull { it.id } ?: 0) + 1
        accountsFlow.update { it + account.toYourAccount(id, archived = false) }
        return id
    }

    override suspend fun update(id: Long, account: AccountDraft) {
        accountsFlow.update { list -> list.map { if (it.id == id) account.toYourAccount(id, it.archived) else it } }
    }

    override suspend fun setArchived(id: Long, archived: Boolean) {
        accountsFlow.update { list -> list.map { if (it.id == id) it.copy(archived = archived) else it } }
    }

    private fun AccountDraft.toYourAccount(id: Long, archived: Boolean) =
        YourAccount(id, name, type, bank, digits, cardDigits, statementDay, dueDay, archived)
}
