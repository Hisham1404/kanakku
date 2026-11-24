package io.github.hisham1404.kanakku.data.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Update
import java.time.LocalDate

// Room entities, DAOs, Flow and suspend functions are explained at the top of Accounts.kt.

/**
 * Everything the parse step reads and writes. It spans several tables so that one database
 * transaction can save a whole parse result: the message's status, its ledger row and its card
 * statement are saved together, or not at all.
 *
 * Call it through ParseRunner, which decides what to save.
 */
@Dao
interface ParseDao {
    /** One stored message, or null when there is none with this id. */
    @Query("SELECT * FROM raw_messages WHERE id = :id")
    suspend fun message(id: Long): RawMessageEntity?

    /** Accounts of one type that are not archived. The parse step looks for credit cards here. */
    @Query("SELECT * FROM accounts WHERE type = :type AND archived = 0 ORDER BY id")
    suspend fun activeAccounts(type: AccountType): List<AccountEntity>

    /** The ledger rows read from one message, oldest first. */
    @Query("SELECT * FROM transactions WHERE raw_message_id = :rawMessageId ORDER BY id")
    suspend fun transactionsFrom(rawMessageId: Long): List<TransactionEntity>

    /** Deletes the ledger rows read from one message. A row linked to one of them loses its link. */
    @Query("DELETE FROM transactions WHERE raw_message_id = :rawMessageId")
    suspend fun deleteTransactionsFrom(rawMessageId: Long)

    /** Adds a ledger row and returns its new id. */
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

    /** Records what the parser decided about one message. */
    @Query(
        "UPDATE raw_messages SET parse_status = :status, parser_set = :parserSet, " +
            "parser_version = :parserVersion, parsed_at = :parsedAt WHERE id = :id",
    )
    suspend fun markParsed(id: Long, status: ParseStatus, parserSet: String?, parserVersion: Int?, parsedAt: Long)

    /** Deletes one stored message. It fails while a ledger row or card statement still refers to it. */
    @Query("DELETE FROM raw_messages WHERE id = :id")
    suspend fun deleteMessage(id: Long)

    /** Ids of the messages with [status] that no card statement points at, oldest first. */
    @Query(
        "SELECT id FROM raw_messages WHERE parse_status = :status AND NOT EXISTS " +
            "(SELECT 1 FROM card_cycles WHERE card_cycles.raw_message_id = raw_messages.id) ORDER BY id",
    )
    suspend fun idsWithoutCardCycle(status: ParseStatus): List<Long>

    /** Sets the status of these messages, leaving what the parser recorded about them as it is. */
    @Query("UPDATE raw_messages SET parse_status = :status WHERE id IN (:ids)")
    suspend fun setStatus(ids: List<Long>, status: ParseStatus)

    /**
     * Saves one parse result in a single transaction: the message's ledger row and card statement,
     * then the status it records and the parser that decided it. [transaction] and [cardCycle] may
     * be null.
     *
     * Parsing a message again keeps what you and the ledger decided: its ledger row stays the same
     * row ([reparsedRow]), and its card statement keeps its id and the day you paid it ([joinBill]).
     */
    @Transaction
    suspend fun saveResult(
        messageId: Long,
        status: ParseStatus,
        parserSet: String?,
        parserVersion: Int?,
        parsedAt: Long,
        transaction: TransactionEntity?,
        cardCycle: CardCycleEntity?,
    ) {
        require(transaction == null || transaction.rawMessageId == messageId) { "The ledger row must point at its own message" }
        require(cardCycle == null || cardCycle.rawMessageId == messageId) { "The card statement must point at its own message" }
        saveLedgerRow(messageId, transaction)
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
 * Saves the ledger row read from message [messageId]: [transaction], or none. A row read from it
 * before stays the same row, corrected in place ([reparsedRow]). Rows go only when the message no
 * longer reports money moving. A row the ledger derived from the message is the ledger's to keep.
 */
private suspend fun ParseDao.saveLedgerRow(messageId: Long, transaction: TransactionEntity?) {
    if (transaction == null) {
        deleteTransactionsFrom(messageId)
        return
    }
    val readBefore = transactionsFrom(messageId).firstOrNull { !it.derived }
    if (readBefore == null) {
        insertTransaction(transaction)
        return
    }
    val corrected = reparsedRow(readBefore, transaction)
    if (corrected != readBefore) updateTransaction(corrected)
}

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
