package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountCardEntity
import io.github.hisham1404.kanakku.data.db.AccountDao
import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.AccountType
import io.github.hisham1404.kanakku.data.db.AccountWithCards
import io.github.hisham1404.kanakku.data.db.CardCycleDao
import io.github.hisham1404.kanakku.data.db.CardCycleEntity
import io.github.hisham1404.kanakku.data.db.ParseDao
import io.github.hisham1404.kanakku.data.db.ParseRecord
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageDao
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.data.db.SettingEntity
import io.github.hisham1404.kanakku.data.db.SettingsDao
import io.github.hisham1404.kanakku.data.db.TransactionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate

// In-memory stand-ins for the DAOs, for tests that run on the laptop without a database.
// `internal` makes them visible to every test in the app module.

/** Keeps the one rule that matters for storing: one row per dedupe key. */
internal class FakeRawMessageDao : RawMessageDao {
    val rows = mutableListOf<RawMessageEntity>()

    override suspend fun insertIfNew(message: RawMessageEntity): Long {
        if (rows.any { it.dedupeKey == message.dedupeKey }) return -1
        val id = rows.size + 1L
        rows += message.copy(id = id)
        return id
    }

    override suspend fun insertAllIfNew(messages: List<RawMessageEntity>) = messages.map { insertIfNew(it) }

    override suspend fun get(id: Long) = rows.firstOrNull { it.id == id }

    override fun observe(id: Long): Flow<RawMessageEntity?> = flowOf(rows.firstOrNull { it.id == id })

    override fun observeWithStatus(status: ParseStatus) = flowOf(rows.filter { it.parseStatus == status })

    override fun observeCountWithStatus(status: ParseStatus) = flowOf(rows.count { it.parseStatus == status })

    override suspend fun idsWithStatus(status: ParseStatus, limit: Int) =
        rows.filter { it.parseStatus == status }.sortedBy { it.receivedAt }.take(limit).map { it.id }

    override suspend fun markParsed(id: Long, status: ParseStatus, parserSet: String?, parserVersion: Int?, parsedAt: Long) {
        val index = rows.indexOfFirst { it.id == id }
        rows[index] = rows[index].copy(parseStatus = status, parserSet = parserSet, parserVersion = parserVersion, parsedAt = parsedAt)
    }

    override suspend fun latestReceivedAt() = rows.maxOfOrNull { it.receivedAt }

    override suspend fun parseRecords() =
        rows.sortedBy { it.id }.map { ParseRecord(it.id, it.parseStatus, it.parserSet, it.parserVersion) }

    override suspend fun delete(id: Long) {
        rows.removeAll { it.id == id }
    }
}

/** Accounts and their debit cards in lists. insertWithCards and updateWithCards are the interface's own code. */
internal class FakeAccountDao : AccountDao {
    val accounts = mutableListOf<AccountEntity>()
    val cards = mutableListOf<AccountCardEntity>()

    private fun withCards(account: AccountEntity) = AccountWithCards(account, cards.filter { it.accountId == account.id })

    override fun observeActive() = flowOf(accounts.filter { !it.archived }.map { withCards(it) })

    override fun observeAll() = flowOf(accounts.map { withCards(it) })

    override fun observe(id: Long) = flowOf(accounts.firstOrNull { it.id == id }?.let { withCards(it) })

    override suspend fun active() = accounts.filter { !it.archived }.map { withCards(it) }

    override suspend fun insert(account: AccountEntity): Long {
        val id = accounts.size + 1L
        accounts += account.copy(id = id)
        return id
    }

    override suspend fun update(account: AccountEntity) {
        accounts[accounts.indexOfFirst { it.id == account.id }] = account
    }

    override suspend fun insertCards(cards: List<AccountCardEntity>) {
        this.cards += cards
    }

    override suspend fun deleteCards(accountId: Long) {
        cards.removeAll { it.accountId == accountId }
    }

    override suspend fun setArchived(id: Long, archived: Boolean) {
        val index = accounts.indexOfFirst { it.id == id }
        accounts[index] = accounts[index].copy(archived = archived)
    }
}

/** Card statements in a list. */
internal class FakeCardCycleDao : CardCycleDao {
    val cycles = mutableListOf<CardCycleEntity>()

    override fun observeForAccount(accountId: Long) = flowOf(cycles.filter { it.accountId == accountId })

    override suspend fun insert(cycle: CardCycleEntity): Long {
        val id = cycles.size + 1L
        cycles += cycle.copy(id = id)
        return id
    }

    override suspend fun update(cycle: CardCycleEntity) {
        cycles[cycles.indexOfFirst { it.id == cycle.id }] = cycle
    }

    override suspend fun setPaidOn(id: Long, paidOn: LocalDate?) {
        val index = cycles.indexOfFirst { it.id == id }
        cycles[index] = cycles[index].copy(paidOn = paidOn)
    }
}

/** Settings in a map. */
internal class FakeSettingsDao : SettingsDao {
    val values = mutableMapOf<String, String>()

    override fun observe(key: String): Flow<String?> = flowOf(values[key])

    override suspend fun get(key: String) = values[key]

    override suspend fun put(setting: SettingEntity) {
        values[setting.key] = setting.value
    }

    override suspend fun remove(key: String) {
        values.remove(key)
    }
}

/**
 * The parse step's tables in lists. Its transactions (saveResult, forgetMessage and
 * resetBillsWithoutCardCycle) are the interface's own code, run against these lists. It keeps the
 * database's rules that the tests rely on: like the RESTRICT foreign keys, it refuses to delete a
 * message that a ledger row or card statement still points at; like ON DELETE SET NULL, deleting a
 * ledger row clears the link on its other side; and like the unique index, it refuses a second
 * statement for one card and due date.
 */
internal class FakeParseDao : ParseDao {
    val messages = mutableMapOf<Long, RawMessageEntity>()
    val accounts = mutableListOf<AccountEntity>()
    val transactions = mutableListOf<TransactionEntity>()
    val cardCycles = mutableListOf<CardCycleEntity>()
    private var nextTransactionId = 1L
    private var nextCardCycleId = 1L

    /** When set, saving the result for this message fails, as a full disk would. */
    var failSavingMessageId: Long? = null

    fun add(message: RawMessageEntity) {
        messages[message.id] = message
    }

    override suspend fun saveResult(
        messageId: Long,
        status: ParseStatus,
        parserSet: String?,
        parserVersion: Int?,
        parsedAt: Long,
        transaction: TransactionEntity?,
        cardCycle: CardCycleEntity?,
    ) {
        check(messageId != failSavingMessageId) { "disk full" }
        super.saveResult(messageId, status, parserSet, parserVersion, parsedAt, transaction, cardCycle)
    }

    override suspend fun message(id: Long) = messages[id]

    override suspend fun activeAccounts(type: AccountType) = accounts.filter { it.type == type && !it.archived }

    override suspend fun deleteTransactionsFrom(rawMessageId: Long) {
        val gone = transactions.filter { it.rawMessageId == rawMessageId }.map { it.id }.toSet()
        transactions.removeAll { it.id in gone }
        // Like the database's ON DELETE SET NULL: a row linked to a deleted one loses its link.
        transactions.replaceAll { if (it.linkedTxnId in gone) it.copy(linkedTxnId = null) else it }
    }

    override suspend fun deleteCardCyclesFrom(rawMessageId: Long) {
        cardCycles.removeAll { it.rawMessageId == rawMessageId }
    }

    override suspend fun insertTransaction(transaction: TransactionEntity): Long {
        val id = nextTransactionId++
        transactions += transaction.copy(id = id)
        return id
    }

    override suspend fun transactionsFrom(rawMessageId: Long) =
        transactions.filter { it.rawMessageId == rawMessageId }.sortedBy { it.id }

    override suspend fun updateTransaction(transaction: TransactionEntity) {
        transactions[transactions.indexOfFirst { it.id == transaction.id }] = transaction
    }

    override suspend fun cardCycleFrom(rawMessageId: Long) =
        cardCycles.filter { it.rawMessageId == rawMessageId }.minByOrNull { it.id }

    override suspend fun cardCycleFor(accountId: Long, dueDate: LocalDate) =
        cardCycles.firstOrNull { it.accountId == accountId && it.dueDate == dueDate }

    override suspend fun deleteCardCycle(id: Long) {
        cardCycles.removeAll { it.id == id }
    }

    override suspend fun updateCardCycle(cycle: CardCycleEntity) {
        checkOneStatementPerDueDate(cycle)
        cardCycles[cardCycles.indexOfFirst { it.id == cycle.id }] = cycle
    }

    override suspend fun idsWithoutCardCycle(status: ParseStatus) =
        messages.values.filter { message -> message.parseStatus == status && cardCycles.none { it.rawMessageId == message.id } }
            .map { it.id }
            .sorted()

    override suspend fun setStatus(ids: List<Long>, status: ParseStatus) {
        ids.forEach { id -> messages[id] = messages.getValue(id).copy(parseStatus = status) }
    }

    override suspend fun insertCardCycle(cycle: CardCycleEntity): Long {
        checkOneStatementPerDueDate(cycle)
        val id = nextCardCycleId++
        cardCycles += cycle.copy(id = id)
        return id
    }

    /** Like the unique index on (account_id, due_date). Rows with no due date never clash, as in SQLite. */
    private fun checkOneStatementPerDueDate(cycle: CardCycleEntity) {
        val clash = cycle.dueDate != null &&
            cardCycles.any { it.id != cycle.id && it.accountId == cycle.accountId && it.dueDate == cycle.dueDate }
        check(!clash) { "UNIQUE constraint failed: card_cycles.account_id, card_cycles.due_date" }
    }

    override suspend fun markParsed(id: Long, status: ParseStatus, parserSet: String?, parserVersion: Int?, parsedAt: Long) {
        val message = messages.getValue(id)
        messages[id] = message.copy(parseStatus = status, parserSet = parserSet, parserVersion = parserVersion, parsedAt = parsedAt)
    }

    override suspend fun deleteMessage(id: Long) {
        check(transactions.none { it.rawMessageId == id } && cardCycles.none { it.rawMessageId == id }) {
            "FOREIGN KEY constraint failed"
        }
        messages.remove(id)
    }
}
