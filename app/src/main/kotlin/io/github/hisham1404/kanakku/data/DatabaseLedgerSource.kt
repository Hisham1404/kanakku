package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.categories.Category
import io.github.hisham1404.kanakku.ui.model.BankAccount
import io.github.hisham1404.kanakku.ui.model.CardAccount
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.LedgerTransaction
import io.github.hisham1404.kanakku.ui.model.UnknownMessage
import io.github.hisham1404.kanakku.ui.model.cumulativeSpend
import io.github.hisham1404.kanakku.ui.model.month
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * The ledger the screens read, from the encrypted database (decision 14).
 *
 * Every repository comes as a lambda, such as `{ container.ledger }`, because making one opens the
 * database and unwraps its key. The lambdas are only called on [io], never on the main thread
 * (decision 27); until the first rows arrive, the screens show their loading state.
 *
 * The rows are read and worked out once per change, on [work], and shared by every screen that
 * watches: `shareIn` keeps one copy of the latest view while anyone watches, and for 5 seconds
 * after, so turning the phone does not read the database again.
 */
class DatabaseLedgerSource(
    private val ledger: () -> LedgerRepository,
    private val accounts: () -> AccountRepository,
    private val categoryList: () -> CategoryRepository,
    private val settings: () -> SettingsRepository,
    private val messages: () -> RawMessageRepository,
    private val clock: Clock,
    scope: CoroutineScope,
    manualLabels: ManualRowLabels,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    work: CoroutineDispatcher = Dispatchers.Default,
) : LedgerSource {

    /** A flow from the database, opened on [io] when something starts watching it. */
    private fun <T> fromDatabase(read: () -> Flow<T>): Flow<T> = flow { emitAll(read()) }.flowOn(io)

    private val view: Flow<LedgerView> = combine(
        fromDatabase { ledger().allWithMessages() },
        fromDatabase { accounts().all() },
        fromDatabase { settings().observeCountCashWithdrawals() },
    ) { rows, accounts, countCash -> LedgerView.of(rows, accounts, countCash, manualLabels) }
        .flowOn(work)
        .shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    override val transactions: Flow<List<LedgerTransaction>> = view.map { it.transactions }

    override val categories: Flow<List<Category>> = fromDatabase { categoryList().activeCategories() }
        .map { list -> list.map { Category(it.key, it.displayName, it.description) } }

    override val months: Flow<List<YearMonth>> = view.map { it.months }

    override val cards: Flow<List<CardAccount>> =
        combine(view, fromDatabase { accounts().billsWithDates() }) { view, bills -> cards(view, bills, LocalDate.now(clock)) }
            .flowOn(work)

    override val bankAccounts: Flow<List<BankAccount>> = view.map { bankAccounts(it) }.flowOn(work)

    override val unknownMessages: Flow<List<UnknownMessage>> = fromDatabase { messages().unknownQueue() }.map { list ->
        list.map { message ->
            UnknownMessage(
                id = message.id,
                sender = message.sender,
                receivedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(message.receivedAt), IST),
                body = message.body,
                kept = message.kept,
            )
        }
    }

    override val unknownMessageCount: Flow<Int> = fromDatabase { messages().unknownWaitingCount() }

    /**
     * The running spend of [month], up to today for this month and to its last day for a past one;
     * empty when no row of that month shows in the lists.
     */
    override fun cumulativeSpend(month: YearMonth): Flow<List<Long>> = view.map { view ->
        val today = LocalDate.now(clock)
        val lastDay = if (month == YearMonth.from(today)) today.dayOfMonth else month.lengthOfMonth()
        if (view.transactions.none { it.month == month && it.counting.showsInLists }) {
            emptyList()
        } else {
            cumulativeSpend(view.transactions, month, lastDay)
        }
    }

    // Changes. Each one runs on [io] and throws if it cannot be saved; the ViewModels catch that
    // and show it (decision 41).

    override suspend fun confirmCategory(ids: List<Long>, categoryKey: String, always: Boolean) =
        withContext(io) { ledger().setCategory(ids, categoryKey, always) }

    override suspend fun setCountedInSpend(transactionId: Long, counted: Boolean) =
        withContext(io) { ledger().setCounted(transactionId, counted) }

    override suspend fun addCashSpend(amountPaise: Long, categoryKey: String, at: LocalDateTime): Long =
        withContext(io) { ledger().addCashSpend(amountPaise, categoryKey, at) }

    override suspend fun markNotMoney(messageId: Long) = withContext(io) { messages().markNotMoney(messageId) }

    override suspend fun keepMessage(messageId: Long) = withContext(io) { messages().keep(messageId) }

    override suspend fun setLastBillPaid(cardId: Long, paid: Boolean) {
        withContext(io) { accounts().setLastBillPaid(cardId, paid, LocalDate.now(clock)) }
    }
}
