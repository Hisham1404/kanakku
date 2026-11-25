package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountCardEntity
import io.github.hisham1404.kanakku.data.db.AccountDao
import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.AccountWithCards
import io.github.hisham1404.kanakku.data.db.CardBillWithDate
import io.github.hisham1404.kanakku.data.db.CardCycleDao
import io.github.hisham1404.kanakku.data.db.CardCycleEntity
import io.github.hisham1404.kanakku.data.db.CategoryDao
import io.github.hisham1404.kanakku.data.db.CategoryEntity
import io.github.hisham1404.kanakku.data.db.MerchantMemoryDao
import io.github.hisham1404.kanakku.data.db.MerchantMemoryEntity
import io.github.hisham1404.kanakku.data.db.ParseDao
import io.github.hisham1404.kanakku.data.db.ParseRecord
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageDao
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.data.db.RuleDao
import io.github.hisham1404.kanakku.data.db.RuleEntity
import io.github.hisham1404.kanakku.data.db.SettingEntity
import io.github.hisham1404.kanakku.data.db.SettingsDao
import io.github.hisham1404.kanakku.data.db.TransactionDao
import io.github.hisham1404.kanakku.data.db.TransactionEntity
import io.github.hisham1404.kanakku.data.db.TransactionWithMessage
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.parser.categories.MemoryKeyType
import io.github.hisham1404.kanakku.parser.categories.MerchantDictionary
import io.github.hisham1404.kanakku.parser.categories.RuleField
import io.github.hisham1404.kanakku.parser.categories.RuleMatch
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate

// In-memory stand-ins for the DAOs, for tests that run on the laptop without a database.
// `internal` makes them visible to every test in the app module.

/** The bundled merchant dictionary, read once for every test. */
internal val TEST_DICTIONARY: Lazy<MerchantDictionary> = lazy { MerchantDictionary.bundled() }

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

    override fun observeCountNotKept(status: ParseStatus) = flowOf(rows.count { it.parseStatus == status && !it.kept })

    override suspend fun moveStatus(id: Long, from: ParseStatus, to: ParseStatus): Int {
        val index = rows.indexOfFirst { it.id == id && it.parseStatus == from }
        if (index < 0) return 0
        rows[index] = rows[index].copy(parseStatus = to)
        return 1
    }

    override suspend fun markKept(id: Long, status: ParseStatus): Int {
        val index = rows.indexOfFirst { it.id == id && it.parseStatus == status }
        if (index < 0) return 0
        rows[index] = rows[index].copy(kept = true)
        return 1
    }

    override suspend fun idsWithStatus(status: ParseStatus, limit: Int) =
        rows.filter { it.parseStatus == status }.sortedBy { it.receivedAt }.take(limit).map { it.id }

    override suspend fun markParsed(id: Long, status: ParseStatus, parserSet: String?, parserVersion: Int?, parsedAt: Long) {
        val index = rows.indexOfFirst { it.id == id }
        rows[index] = rows[index].copy(
            parseStatus = status,
            parserSet = parserSet,
            parserVersion = parserVersion,
            parsedAt = parsedAt,
            saveFailures = 0,
            failureReason = null,
        )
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

    override suspend fun all() = accounts.sortedBy { it.id }.map { withCards(it) }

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

    /** When each statement's SMS came, by raw message id, for the joined reads below. */
    val receivedAt = mutableMapOf<Long, Long>()

    override fun observeAllWithDates() = flowOf(cycles.map { CardBillWithDate(it, it.rawMessageId?.let(receivedAt::get)) })

    override suspend fun billsWithDates(accountId: Long) =
        cycles.filter { it.accountId == accountId }.map { CardBillWithDate(it, it.rawMessageId?.let(receivedAt::get)) }
}

/** Settings in a map. */
internal class FakeSettingsDao : SettingsDao {
    val values = mutableMapOf<String, String>()

    /** Runs before each read, with its key: a test can change a setting just as another one is read. */
    var beforeGet: (String) -> Unit = {}

    /** Runs before each write, with its key: a test can make one write fail, as a full disk would. */
    var beforePut: (String) -> Unit = {}

    override fun observe(key: String): Flow<String?> = flowOf(values[key])

    override suspend fun get(key: String): String? {
        beforeGet(key)
        return values[key]
    }

    override suspend fun put(setting: SettingEntity) {
        beforePut(setting.key)
        values[setting.key] = setting.value
    }

    override suspend fun remove(key: String) {
        values.remove(key)
    }
}

/** Categories in a list. */
internal class FakeCategoryDao : CategoryDao {
    val categories = mutableListOf<CategoryEntity>()

    override fun observeActive() = flowOf(categories.filter { !it.archived }.sortedBy { it.sortOrder })

    override fun observeAll() = flowOf(categories.sortedWith(compareBy({ it.archived }, { it.sortOrder })))

    override suspend fun upsert(category: CategoryEntity) {
        categories.removeAll { it.key == category.key }
        categories += category
    }

    override suspend fun setArchived(key: String, archived: Boolean) {
        categories.replaceAll { if (it.key == key) it.copy(archived = archived) else it }
    }
}

/** The screens' view of [parse]'s transactions: the same list, so both DAOs see every change. */
internal class FakeTransactionDao(private val parse: FakeParseDao) : TransactionDao {
    private val rows get() = parse.transactions
    private val newestFirst = compareByDescending<TransactionEntity> { it.txnDate }.thenByDescending { it.receivedAt }.thenByDescending { it.id }

    override suspend fun insert(transaction: TransactionEntity) = parse.insertTransaction(transaction)

    override suspend fun update(transaction: TransactionEntity) = parse.updateTransaction(transaction)

    override suspend fun delete(id: Long) = parse.deleteTransactions(listOf(id))

    override suspend fun get(id: Long) = rows.firstOrNull { it.id == id }

    override fun observeWithMessage(id: Long) =
        flowOf(rows.firstOrNull { it.id == id }?.let { row -> TransactionWithMessage(row, row.rawMessageId?.let { parse.messages[it] }) })

    override fun observeAllWithMessages() =
        flowOf(rows.sortedWith(newestFirst).map { row -> TransactionWithMessage(row, row.rawMessageId?.let { parse.messages[it] }) })

    override fun observeBetween(from: LocalDate, until: LocalDate) =
        flowOf(rows.filter { it.txnDate >= from && it.txnDate < until }.sortedWith(newestFirst))

    override fun observeForAccount(accountId: Long) = flowOf(rows.filter { it.accountId == accountId }.sortedWith(newestFirst))

    override fun observeNeedingReview() = flowOf(rows.filter { it.needsReview }.sortedWith(newestFirst))

    override fun observeNeedingReviewCount() = flowOf(rows.count { it.needsReview })

    override suspend fun forRawMessage(rawMessageId: Long) = parse.transactionsFrom(rawMessageId)

    override suspend fun setNote(id: Long, note: String?, now: Long) {
        rows.replaceAll { if (it.id == id) it.copy(note = note, updatedAt = now) else it }
    }
}

/** Rules in a list, with ids handed out as the database would. */
internal class FakeRuleDao : RuleDao {
    val rules = mutableListOf<RuleEntity>()

    private fun ordered() = rules.sortedWith(compareByDescending<RuleEntity> { it.priority }.thenBy { it.createdAt }.thenBy { it.id })

    override fun observeAll() = flowOf(ordered())

    override suspend fun enabledRules() = ordered().filter { it.enabled }

    override suspend fun find(field: RuleField, match: RuleMatch, pattern: String) =
        rules.filter { it.field == field && it.match == match && it.pattern.equals(pattern, ignoreCase = true) }.minByOrNull { it.id }

    override suspend fun insert(rule: RuleEntity): Long {
        val id = (rules.maxOfOrNull { it.id } ?: 0) + 1
        rules += rule.copy(id = id)
        return id
    }

    override suspend fun update(rule: RuleEntity) {
        rules[rules.indexOfFirst { it.id == rule.id }] = rule
    }

    override suspend fun delete(id: Long) {
        rules.removeAll { it.id == id }
    }
}

/** Correction memory in a map keyed like the table: by the key's type and normalised form. */
internal class FakeMerchantMemoryDao : MerchantMemoryDao {
    val entries = mutableMapOf<Pair<MemoryKeyType, String>, MerchantMemoryEntity>()

    override suspend fun get(keyType: MemoryKeyType, key: String) = entries[keyType to key]

    override suspend fun all() = entries.values.sortedWith(compareBy({ it.labelledOn }, { it.updatedAt }))

    override suspend fun upsert(memory: MerchantMemoryEntity) {
        entries[memory.keyType to memory.key] = memory
    }

    override suspend fun delete(keyType: MemoryKeyType, key: String) {
        entries.remove(keyType to key)
    }
}

/**
 * The parse step's tables in lists. Its transactions (saveResult, forgetMessage and
 * resetBillsWithoutCardCycle) are the interface's own code, run against these lists. It keeps the
 * database's rules that the tests rely on: like the RESTRICT foreign keys, it refuses to delete a
 * message that a ledger row or card statement still points at; like ON DELETE SET NULL, deleting a
 * ledger row clears every link to it; like the unique indexes, it refuses a second row of the same
 * sort for one message and a second statement for one card and due date. Credit cards come from
 * [accountDao], which the ledger inputs read too.
 */
internal class FakeParseDao(val accountDao: FakeAccountDao = FakeAccountDao()) : ParseDao {
    val messages = mutableMapOf<Long, RawMessageEntity>()
    val transactions = mutableListOf<TransactionEntity>()
    val cardCycles = mutableListOf<CardCycleEntity>()
    private var nextTransactionId = 1L
    private var nextCardCycleId = 1L

    /** Your accounts, kept in [accountDao]. */
    val accounts: MutableList<AccountEntity> get() = accountDao.accounts

    /** When set, saving the result for this message fails, as a full disk would. */
    var failSavingMessageId: Long? = null

    fun add(message: RawMessageEntity) {
        messages[message.id] = message
    }

    /** The tables as they are now, for [restore]. */
    fun snapshot(): List<Any> =
        listOf(messages.toMap(), transactions.toList(), cardCycles.toList(), nextTransactionId, nextCardCycleId)

    /** Puts the tables back as [snapshot] saw them, as a rolled-back transaction leaves them. */
    @Suppress("UNCHECKED_CAST")
    fun restore(saved: List<Any>) {
        messages.clear()
        messages.putAll(saved[0] as Map<Long, RawMessageEntity>)
        transactions.clear()
        transactions.addAll(saved[1] as List<TransactionEntity>)
        cardCycles.clear()
        cardCycles.addAll(saved[2] as List<CardCycleEntity>)
        nextTransactionId = saved[3] as Long
        nextCardCycleId = saved[4] as Long
    }

    /** Like the deferred foreign keys, checked as a transaction ends: every link points at a row that is there. */
    fun checkLinks() {
        val ids = transactions.map { it.id }.toSet()
        val dangling = transactions.any { row ->
            listOfNotNull(row.linkedTxnId, row.duplicateOf, row.handLinkedId).any { it !in ids }
        }
        check(!dangling) { "FOREIGN KEY constraint failed" }
    }

    override suspend fun saveResult(
        messageId: Long,
        status: ParseStatus,
        parserSet: String?,
        parserVersion: Int?,
        parsedAt: Long,
        cardCycle: CardCycleEntity?,
    ) {
        check(messageId != failSavingMessageId) { "disk full" }
        super.saveResult(messageId, status, parserSet, parserVersion, parsedAt, cardCycle)
    }

    override suspend fun message(id: Long) = messages[id]

    override suspend fun activeAccounts(type: AccountType) = accounts.filter { it.type == type && !it.archived }

    override suspend fun transactionsFrom(rawMessageId: Long) =
        transactions.filter { it.rawMessageId == rawMessageId }.sortedWith(compareBy({ it.derived }, { it.id }))

    override suspend fun deleteTransactionsFrom(rawMessageId: Long) =
        deleteTransactions(transactions.filter { it.rawMessageId == rawMessageId }.map { it.id })

    override suspend fun smsTransactionsSince(since: Long, status: ParseStatus) =
        transactions.filter { row ->
            row.rawMessageId?.let { messages[it]?.parseStatus } == status && !row.keptAside && row.receivedAt >= since
        }.sortedWith(compareBy({ it.receivedAt }, { it.id }))

    override suspend fun ledgerRows() = transactions.sortedWith(compareBy({ it.receivedAt }, { it.id }))

    override suspend fun transactionsWithIds(ids: List<Long>) = transactions.filter { it.id in ids }.sortedBy { it.id }

    override suspend fun maxTransactionId() = transactions.maxOfOrNull { it.id }

    override suspend fun deleteTransactions(ids: List<Long>) {
        val gone = ids.toSet()
        transactions.removeAll { it.id in gone }
        // Like the database's ON DELETE SET NULL: every link to a deleted row is cleared.
        transactions.replaceAll { row ->
            row.copy(
                linkedTxnId = row.linkedTxnId?.takeIf { it !in gone },
                duplicateOf = row.duplicateOf?.takeIf { it !in gone },
                handLinkedId = row.handLinkedId?.takeIf { it !in gone },
            )
        }
    }

    override suspend fun insertTransaction(transaction: TransactionEntity): Long {
        // An id of 0 lets the database choose, as Room's insert does.
        val id = if (transaction.id == 0L) nextTransactionId else transaction.id
        check(transactions.none { it.id == id }) { "UNIQUE constraint failed: transactions.id" }
        check(transaction.rawMessageId == null || transactions.none { it.rawMessageId == transaction.rawMessageId && it.derived == transaction.derived }) {
            "UNIQUE constraint failed: transactions.raw_message_id, transactions.derived"
        }
        transactions += transaction.copy(id = id)
        nextTransactionId = maxOf(nextTransactionId, id + 1)
        return id
    }

    override suspend fun updateTransaction(transaction: TransactionEntity) {
        transactions[transactions.indexOfFirst { it.id == transaction.id }] = transaction
    }

    override suspend fun cardCycleFrom(rawMessageId: Long) =
        cardCycles.filter { it.rawMessageId == rawMessageId }.minByOrNull { it.id }

    override suspend fun cardCycleFor(accountId: Long, dueDate: LocalDate) =
        cardCycles.firstOrNull { it.accountId == accountId && it.dueDate == dueDate }

    override suspend fun deleteCardCyclesFrom(rawMessageId: Long) {
        cardCycles.removeAll { it.rawMessageId == rawMessageId }
    }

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

    override suspend fun messagesWithStatus(status: ParseStatus) = messages.values.filter { it.parseStatus == status }.sortedBy { it.id }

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
        messages[id] = message.copy(
            parseStatus = status,
            parserSet = parserSet,
            parserVersion = parserVersion,
            parsedAt = parsedAt,
            saveFailures = 0,
            failureReason = null,
        )
    }

    override suspend fun addSaveFailure(id: Long, reason: String) {
        val message = messages[id] ?: return
        messages[id] = message.copy(saveFailures = message.saveFailures + 1, failureReason = reason)
    }

    override suspend fun moveToUnknownAfterFailures(id: Long, giveUpAfter: Int, parsedAt: Long, pending: ParseStatus, unknown: ParseStatus): Int {
        val message = messages[id] ?: return 0
        if (message.parseStatus != pending || message.saveFailures < giveUpAfter) return 0
        messages[id] = message.copy(parseStatus = unknown, parserSet = null, parserVersion = null, parsedAt = parsedAt)
        return 1
    }

    override suspend fun deleteMessage(id: Long) {
        check(transactions.none { it.rawMessageId == id } && cardCycles.none { it.rawMessageId == id }) {
            "FOREIGN KEY constraint failed"
        }
        messages.remove(id)
    }
}

/**
 * The parse step and the ledger wired together on the fakes, as AppContainer wires them on Room.
 * Its transactions behave like the database's: when one fails, or leaves a link pointing at no
 * row, the tables and settings go back to how they were. Queuing a rebuild only counts it in
 * [rebuildsQueued]; a test runs the rebuild itself with ParseRunner.rebuildLedgerIfNeeded.
 */
internal class FakeLedger(private val clock: () -> Long) {
    /** How many times a ledger rebuild was queued, by the settings or at the end of a parse batch. */
    var rebuildsQueued = 0

    /** Runs each time a rebuild is queued, so a test can check what was saved by then. */
    var onRebuildQueued: () -> Unit = {}

    val accounts = FakeAccountDao()
    val dao = FakeParseDao(accounts)
    val settingsDao = FakeSettingsDao()
    val settings = SettingsRepository(settingsDao, inTransaction = ::inTransaction, queueRebuildWork = {
        rebuildsQueued++
        onRebuildQueued()
    })
    val rules = FakeRuleDao()
    val memory = FakeMerchantMemoryDao()
    val inputs = LedgerInputs(accounts, rules, memory, settings, TEST_DICTIONARY)
    val writer = LedgerWriter(dao, settings, inTransaction = ::inTransaction, now = clock)
    val categories = CategoryRepository(FakeCategoryDao(), rules, memory, now = clock)
    val repository = LedgerRepository(FakeTransactionDao(dao), writer, inputs::pipeline, categories, now = clock)

    fun runner(parser: SmsParser = SmsParser()) = ParseRunner(dao, writer, inputs, parser, now = clock, queueRebuild = { rebuildsQueued++ })

    private suspend fun inTransaction(block: suspend () -> Unit) {
        val tables = dao.snapshot()
        val savedSettings = settingsDao.values.toMap()
        try {
            block()
            dao.checkLinks()
        } catch (e: Throwable) {
            dao.restore(tables)
            settingsDao.values.clear()
            settingsDao.values.putAll(savedSettings)
            throw e
        }
    }
}
