package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountWithCards
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.ui.model.AccountDraft
import io.github.hisham1404.kanakku.ui.model.AccountsSource
import io.github.hisham1404.kanakku.ui.model.NotAddedDigits
import io.github.hisham1404.kanakku.ui.model.YourAccount
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Your accounts and cards from the database (decisions 26 and 43). Each change goes through
 * AccountRepository, which saves it with its rebuild request and throws if it cannot (decision 41).
 * The repositories come as lambdas that are only called on [io] (decision 27).
 */
class DatabaseAccountsSource(
    private val repository: () -> AccountRepository,
    private val found: () -> FoundAccounts,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AccountsSource {

    override val accounts: Flow<List<YourAccount>> = flow { emitAll(repository().all()) }
        .map { list -> list.filter { it.account.type != AccountType.CASH }.map { it.toYourAccount() } }
        .flowOn(io)

    /** Reads every stored SMS once when a screen starts watching, then follows your accounts. */
    override val notAdded: Flow<List<NotAddedDigits>> = flow {
        val inferred = found().infer()
        emitAll(repository().all().map { list -> notAddedDigits(inferred, list.map { it.toAccount() }) })
    }.flowOn(io)

    override suspend fun add(account: AccountDraft): Long = withContext(io) {
        repository().add(
            name = account.name,
            type = account.type,
            bank = account.bank,
            digits = account.digits,
            cardDigits = account.cardDigits,
            statementDay = account.statementDay,
            dueDay = account.dueDay,
        )
    }

    override suspend fun update(id: Long, account: AccountDraft) = withContext(io) {
        val repository = repository()
        val stored = repository.account(id).first() ?: throw IllegalArgumentException("There is no such account")
        // copy() checks the digits and days again (AccountEntity's init), so a bad one throws here.
        val changed = stored.account.copy(
            name = account.name.trim(),
            type = account.type,
            bank = account.bank,
            digits = account.digits?.trim()?.takeIf { it.isNotEmpty() },
            statementDay = account.statementDay,
            dueDay = account.dueDay,
        )
        repository.update(changed, account.cardDigits)
    }

    override suspend fun setArchived(id: Long, archived: Boolean) = withContext(io) { repository().setArchived(id, archived) }
}

/** An account as the screens show it. */
private fun AccountWithCards.toYourAccount() = YourAccount(
    id = account.id,
    name = account.name,
    type = account.type,
    bank = account.bank,
    digits = account.digits,
    cardDigits = cards.map { it.digits },
    statementDay = account.statementDay,
    dueDay = account.dueDay,
    archived = account.archived,
)
