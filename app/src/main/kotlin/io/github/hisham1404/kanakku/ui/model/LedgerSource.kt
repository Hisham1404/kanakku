package io.github.hisham1404.kanakku.ui.model

import kotlinx.coroutines.flow.Flow
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * Where the screens get the ledger from, and where they send your changes. Today
 * [FakeLedgerSource] answers with the design's invented data; the encrypted database will answer
 * later, behind this same interface, so the ViewModels and screens stay as they are.
 *
 * A Flow is a stream of values over time, much like an RxJS Observable: each list here is sent
 * again whenever the data behind it changes, and the screens redraw.
 */
interface LedgerSource {
    /** Every transaction, newest first. */
    val transactions: Flow<List<LedgerTransaction>>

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
     * Files transaction [transactionId] under [category] and takes it out of the review inbox.
     * With [remember], later payments to the same merchant or UPI ID go there too (the
     * correction memory layer).
     */
    suspend fun confirmCategory(transactionId: Long, category: Category, remember: Boolean)

    /** Counts transaction [transactionId] in its month's spend, or leaves it out. */
    suspend fun setCountedInSpend(transactionId: Long, counted: Boolean)

    /**
     * Adds a cash spend you typed in, with no SMS behind it, and returns its id. Its amount comes
     * from your own typing, never from a model (CLAUDE.md rule 3).
     */
    suspend fun addCashSpend(amountPaise: Long, category: Category, at: LocalDateTime): Long

    /** Takes unknown message [messageId] out of the queue: it holds no money. */
    suspend fun markNotMoney(messageId: Long)

    /** Keeps unknown message [messageId] for a future template, and stops asking about it. */
    suspend fun keepMessage(messageId: Long)
}
