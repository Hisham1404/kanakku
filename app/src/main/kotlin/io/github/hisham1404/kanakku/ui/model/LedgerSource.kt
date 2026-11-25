package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.categories.Category
import kotlinx.coroutines.flow.Flow
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * Where the screens get the ledger from, and where they send your changes. The app reads the
 * encrypted database (data/DatabaseLedgerSource.kt); previews and tests use [FakeLedgerSource],
 * with the design's invented data, behind this same interface.
 *
 * A Flow is a stream of values over time, much like an RxJS Observable: each list here is sent
 * again whenever the data behind it changes, and the screens redraw.
 */
interface LedgerSource {
    /**
     * Every transaction, newest first, each with its [Counting] worked out by the parser's rules
     * (decision 40). Rows the lists must not show are in it too, marked
     * ([Counting.showsInLists] false): the screens leave them out.
     */
    val transactions: Flow<List<LedgerTransaction>>

    /**
     * The categories you can choose, in the order the app lists them (decision 13): keyed by the
     * parser's category keys, with the names you see. A transaction carries its own category, so
     * one in a category you no longer list still shows its name.
     */
    val categories: Flow<List<Category>>

    /**
     * The months that have at least one transaction the lists show, newest first: what the month
     * picker offers, so past months can be checked against the bank statements (decision 17).
     */
    val months: Flow<List<YearMonth>>

    /** The credit cards, in the order they were added. */
    val cards: Flow<List<CardAccount>>

    /** The bank accounts, in the order they were added. */
    val bankAccounts: Flow<List<BankAccount>>

    /**
     * The bank SMS no template could read yet, newest first: the unknown queue (CLAUDE.md rule
     * 5). A message you marked "Not money" leaves it; one you kept stays, marked kept.
     */
    val unknownMessages: Flow<List<UnknownMessage>>

    /** How many unknown messages still wait for you to say "Not money" or "Keep". */
    val unknownMessageCount: Flow<Int>

    /**
     * The running spend for [month] in paise, one entry per day: entry 0 is the spend by the end
     * of day 1. Empty when the ledger has nothing for that month.
     */
    fun cumulativeSpend(month: YearMonth): Flow<List<Long>>

    // Changes. `suspend` marks a function that may wait, for the database say, without blocking
    // the screen; a ViewModel calls it from a coroutine (Kotlin's version of an async task).

    /**
     * Files the transactions [ids] under the category [categoryKey], as set by you, which answers
     * their category question. The categoriser learns it for each of their payees (decision 13),
     * so the payees' other transactions that you did not set by hand take it too, history
     * included (decision 18). Review passes every waiting transaction of one merchant (the same
     * [LedgerTransaction.payeeKey]), so one answer files them all.
     *
     * With [always] ("Always put X in Y") your answer wins even over a different earlier one, and
     * a rule is saved as well.
     */
    suspend fun confirmCategory(ids: List<Long>, categoryKey: String, always: Boolean)

    /** Counts transaction [transactionId] in its month's spend, or leaves it out. */
    suspend fun setCountedInSpend(transactionId: Long, counted: Boolean)

    /**
     * Adds a cash spend you typed in, with no SMS behind it, in the category [categoryKey], and
     * returns its id. Its amount comes from your own typing, never from a model (CLAUDE.md rule 3).
     */
    suspend fun addCashSpend(amountPaise: Long, categoryKey: String, at: LocalDateTime): Long

    /** Takes unknown message [messageId] out of the queue: it holds no money. */
    suspend fun markNotMoney(messageId: Long)

    /** Keeps unknown message [messageId] for a future template, and stops asking about it. */
    suspend fun keepMessage(messageId: Long)

    /**
     * "Mark paid" on card [cardId]'s last bill (decision 21): marks it paid today, at once; with
     * [paid] false, takes that mark off again (Undo). A bill payment the ledger detects marks the
     * bill by itself, with no mark stored.
     */
    suspend fun setLastBillPaid(cardId: Long, paid: Boolean)
}
