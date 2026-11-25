package io.github.hisham1404.kanakku.data.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Update
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import java.time.LocalDate

// Room entities, DAOs, Flow and suspend functions are explained at the top of Accounts.kt.

/**
 * Everything the parse step reads and writes. It spans several tables so that one database
 * transaction can save a whole parse result: the message's status, its ledger rows and its card
 * statement are saved together, or not at all.
 *
 * Call it through ParseRunner, which decides what to save, and LedgerWriter, which saves the
 * ledger rows.
 */
@Dao
interface ParseDao {
    /** One stored message, or null when there is none with this id. */
    @Query("SELECT * FROM raw_messages WHERE id = :id")
    suspend fun message(id: Long): RawMessageEntity?

    /** Accounts of one type that are not archived. The parse step looks for credit cards here. */
    @Query("SELECT * FROM accounts WHERE type = :type AND archived = 0 ORDER BY id")
    suspend fun activeAccounts(type: AccountType): List<AccountEntity>

    /** The ledger rows read from one message: its own, then the card side derived from it, if any (decision 5). */
    @Query("SELECT * FROM transactions WHERE raw_message_id = :rawMessageId ORDER BY derived, id")
    suspend fun transactionsFrom(rawMessageId: Long): List<TransactionEntity>

    /** Deletes the ledger rows read from one message. A row linked to one of them loses its link. */
    @Query("DELETE FROM transactions WHERE raw_message_id = :rawMessageId")
    suspend fun deleteTransactionsFrom(rawMessageId: Long)

    /**
     * Every ledger row read from a message stored with [status] whose SMS arrived at [since] or
     * later, in epoch milliseconds, newer ones included, but never a row kept set aside. With
     * TRANSACTION, these are the rows the ledger rules compare a new message with: a row kept set
     * aside counts nowhere, so it is left out (decision 38, LedgerPipeline.setAside). Its own column
     * says so, since a rebuild can set a row aside while its message still has its old status.
     */
    @Query(
        "SELECT transactions.* FROM transactions JOIN raw_messages ON raw_messages.id = transactions.raw_message_id " +
            "WHERE raw_messages.parse_status = :status AND transactions.kept_aside = 0 AND transactions.received_at >= :since " +
            "ORDER BY transactions.received_at, transactions.id",
    )
    suspend fun smsTransactionsSince(since: Long, status: ParseStatus): List<TransactionEntity>

    /** Every ledger row, for a rebuild: the rows kept set aside and the rows you entered by hand too. */
    @Query("SELECT * FROM transactions ORDER BY received_at, id")
    suspend fun ledgerRows(): List<TransactionEntity>

    /** These ledger rows, by id. */
    @Query("SELECT * FROM transactions WHERE id IN (:ids) ORDER BY id")
    suspend fun transactionsWithIds(ids: List<Long>): List<TransactionEntity>

    /** The highest ledger row id in use, or null when there are no rows. New rows take the ids above it. */
    @Query("SELECT MAX(id) FROM transactions")
    suspend fun maxTransactionId(): Long?

    /** Deletes these ledger rows. A row linked to one of them loses that link. */
    @Query("DELETE FROM transactions WHERE id IN (:ids)")
    suspend fun deleteTransactions(ids: List<Long>)

    /**
     * Adds a ledger row and returns its id. The ledger chooses each new row's id itself, so a row
     * and the card side it links to can point at each other before both are saved; an id of 0
     * would let the database choose.
     */
    @Insert
    suspend fun insertTransaction(transaction: TransactionEntity): Long

    /** Saves a whole ledger row, matched by its id. */
    @Update
    suspend fun updateTransaction(transaction: TransactionEntity)

    /** The card statement whose evidence is this message, or null. */
    @Query("SELECT * FROM card_cycles WHERE raw_message_id = :rawMessageId ORDER BY id LIMIT 1")
    suspend fun cardCycleFrom(rawMessageId: Long): CardCycleEntity?

    /** One card's statement for one due date, or null. */
    @Query("SELECT * FROM card_cycles WHERE account_id = :accountId AND due_date = :dueDate")
    suspend fun cardCycleFor(accountId: Long, dueDate: LocalDate): CardCycleEntity?

    /** Deletes the card statements whose evidence is one message. */
    @Query("DELETE FROM card_cycles WHERE raw_message_id = :rawMessageId")
    suspend fun deleteCardCyclesFrom(rawMessageId: Long)

    /** Deletes one card statement. */
    @Query("DELETE FROM card_cycles WHERE id = :id")
    suspend fun deleteCardCycle(id: Long)

    /** Adds a card statement and returns its new id. */
    @Insert
    suspend fun insertCardCycle(cycle: CardCycleEntity): Long

    /** Saves a whole card statement, matched by its id. */
    @Update
    suspend fun updateCardCycle(cycle: CardCycleEntity)

    /** Records what the parser decided about one message. It saved, so any count of failed saves starts again. */
    @Query(
        "UPDATE raw_messages SET parse_status = :status, parser_set = :parserSet, " +
            "parser_version = :parserVersion, parsed_at = :parsedAt, save_failures = 0, failure_reason = NULL WHERE id = :id",
    )
    suspend fun markParsed(id: Long, status: ParseStatus, parserSet: String?, parserVersion: Int?, parsedAt: Long)

    /** Adds one to the failed saves of message [id], with [reason]: the error's class name, never its text. */
    @Query("UPDATE raw_messages SET save_failures = save_failures + 1, failure_reason = :reason WHERE id = :id")
    suspend fun addSaveFailure(id: Long, reason: String)

    /**
     * Moves message [id] to the [unknown] status when it still has the [pending] status and has
     * failed to save [giveUpAfter] times or more. Returns how many rows changed: 1 or 0.
     */
    @Query(
        "UPDATE raw_messages SET parse_status = :unknown, parser_set = NULL, parser_version = NULL, parsed_at = :parsedAt " +
            "WHERE id = :id AND parse_status = :pending AND save_failures >= :giveUpAfter",
    )
    suspend fun moveToUnknownAfterFailures(id: Long, giveUpAfter: Int, parsedAt: Long, pending: ParseStatus, unknown: ParseStatus): Int

    /** Deletes one stored message. It fails while a ledger row or card statement still refers to it. */
    @Query("DELETE FROM raw_messages WHERE id = :id")
    suspend fun deleteMessage(id: Long)

    /** Ids of the messages with [status] that no card statement points at, oldest first. */
    @Query(
        "SELECT id FROM raw_messages WHERE parse_status = :status AND NOT EXISTS " +
            "(SELECT 1 FROM card_cycles WHERE card_cycles.raw_message_id = raw_messages.id) ORDER BY id",
    )
    suspend fun idsWithoutCardCycle(status: ParseStatus): List<Long>

    /** The stored messages with [status], oldest id first. A ledger rebuild reads every TRANSACTION message again. */
    @Query("SELECT * FROM raw_messages WHERE parse_status = :status ORDER BY id")
    suspend fun messagesWithStatus(status: ParseStatus): List<RawMessageEntity>

    /** Sets the status of these messages, leaving what the parser recorded about them as it is. */
    @Query("UPDATE raw_messages SET parse_status = :status WHERE id IN (:ids)")
    suspend fun setStatus(ids: List<Long>, status: ParseStatus)

    /**
     * Saves one parse result, apart from the ledger rows, in a single transaction: the message's
     * card statement, then the status it records and the parser that decided it. [cardCycle] may
     * be null. LedgerWriter saves the ledger rows in the same database transaction.
     *
     * Parsing a message again keeps its card statement's id and the day you paid it ([joinBill]).
     */
    @Transaction
    suspend fun saveResult(
        messageId: Long,
        status: ParseStatus,
        parserSet: String?,
        parserVersion: Int?,
        parsedAt: Long,
        cardCycle: CardCycleEntity?,
    ) {
        require(cardCycle == null || cardCycle.rawMessageId == messageId) { "The card statement must point at its own message" }
        saveCardCycle(messageId, status, cardCycle)
        markParsed(messageId, status, parserSet, parserVersion, parsedAt)
    }

    /**
     * Deletes a message that must not be kept, such as one a newer parser reads as an OTP
     * (CLAUDE.md rule 5), together with any ledger rows and card statements read from it. One
     * transaction: everything goes, or nothing does.
     */
    @Transaction
    suspend fun forgetMessage(messageId: Long) {
        deleteTransactionsFrom(messageId)
        deleteCardCyclesFrom(messageId)
        deleteMessage(messageId)
    }

    /**
     * Counts a failed save of message [id], with [reason], in one transaction of its own: the save
     * that failed was rolled back, this is not. A message waiting for its first parse that has now
     * failed [giveUpAfter] times moves to the unknown queue, keeping its reason (decision 10), so it
     * is not queued again and again. A message parsed before keeps its status and ledger rows.
     * Returns true when the message moved.
     */
    @Transaction
    suspend fun recordSaveFailure(id: Long, reason: String, giveUpAfter: Int, parsedAt: Long): Boolean {
        addSaveFailure(id, reason)
        return moveToUnknownAfterFailures(id, giveUpAfter, parsedAt, pending = ParseStatus.PENDING, unknown = ParseStatus.UNKNOWN) > 0
    }

    /**
     * Sets every card bill that no card statement points at back to PENDING, and returns their ids,
     * oldest first, for the parse queue. One transaction.
     *
     * These are bills whose card was not known when they were parsed, and reminders that joined a
     * statement whose evidence is another SMS. Parsing a reminder again changes nothing.
     */
    @Transaction
    suspend fun resetBillsWithoutCardCycle(): List<Long> {
        val ids = idsWithoutCardCycle(ParseStatus.CARD_BILL)
        if (ids.isNotEmpty()) setStatus(ids, ParseStatus.PENDING)
        return ids
    }
}

// The helpers below are private extension functions: saveResult calls them as if they were
// ParseDao's own functions, but they live outside the interface, so Room leaves them alone.

/**
 * Saves the card statement read from message [messageId]: [bill], or none. A card has one
 * statement per due date, however many bill SMS mention it ([joinBill]). A bill with no due date,
 * such as Jupiter's "bill generated", is a statement of its own.
 */
private suspend fun ParseDao.saveCardCycle(messageId: Long, status: ParseStatus, bill: CardCycleEntity?) {
    // The statement this message was the evidence for, from an earlier parse.
    val previous = cardCycleFrom(messageId)
    // The statement the bill belongs to now, if there is one yet.
    val statement = when {
        bill == null -> null
        bill.dueDate != null -> cardCycleFor(bill.accountId, bill.dueDate)
        else -> previous?.takeIf { it.accountId == bill.accountId && it.dueDate == null }
    }

    // The earlier statement goes when the message now belongs to another one, or is no bill at
    // all. A bill whose card is not found now (say you archived the card) keeps its statement.
    val billWithNoCard = bill == null && status == ParseStatus.CARD_BILL
    if (previous != null && previous.id != statement?.id && !billWithNoCard) deleteCardCycle(previous.id)

    when {
        bill == null -> Unit
        statement == null -> insertCardCycle(bill)
        else -> {
            val joined = joinBill(statement, bill, billIsEvidence = isEarliestAbout(messageId, statement))
            if (joined != statement) updateCardCycle(joined)
        }
    }
}

/**
 * True when message [messageId] is, or should become, the evidence of [statement]: it already is,
 * or it arrived before the SMS that is. A statement you typed in has no evidence to replace.
 */
private suspend fun ParseDao.isEarliestAbout(messageId: Long, statement: CardCycleEntity): Boolean {
    val evidenceId = statement.rawMessageId ?: return false
    if (evidenceId == messageId) return true
    val candidate = message(messageId) ?: return false
    val evidence = message(evidenceId) ?: return true
    return candidate.receivedAt < evidence.receivedAt ||
        (candidate.receivedAt == evidence.receivedAt && candidate.id < evidence.id)
}
