package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.ParseDao
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.TransactionEntity
import io.github.hisham1404.kanakku.data.db.toEntity
import io.github.hisham1404.kanakku.data.db.toLedgerEntry
import io.github.hisham1404.kanakku.data.db.toLedgerRow
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.ledger.ByHand
import io.github.hisham1404.kanakku.parser.ledger.LedgerEntry
import io.github.hisham1404.kanakku.parser.ledger.LedgerPipeline
import io.github.hisham1404.kanakku.parser.ledger.LedgerRow
import io.github.hisham1404.kanakku.parser.ledger.SmsTransaction

/**
 * Saves what the parser's LedgerPipeline decides, one database transaction per message: the
 * message's status and card statement, its ledger rows, and the stored rows they change, all
 * together or not at all (decisions 4 to 8).
 *
 * - A new transaction goes through [LedgerPipeline.add], with every row whose SMS arrived in the
 *   pipeline's lookback, read inside the same database transaction so no edit is lost. It may make
 *   two rows for one SMS: its own and a derived card side (decision 5).
 * - A message read again (a newer parser, decision 5) that reads as before keeps its rows as they
 *   are. One that reads differently, or reports money only now, asks for a rebuild, which works
 *   every row out again and keeps each row's id and what you set by hand (decision 4).
 * - A message that is no longer a transaction loses its rows, except one you set something on
 *   besides a link to another row (that link goes). Such a row stays, set aside so it counts
 *   nowhere (LedgerPipeline.setAside), and comes back with its id and what you set if the message
 *   reads as a transaction again. Either way a rebuild puts right the rows that were linked to them.
 *
 * Inside a parse, a rebuild is only asked for; ParseRunner queues the work that runs it once its
 * batch is saved (RebuildWorker).
 *
 * Rows store the ids the pipeline gave them, so the links between new rows hold.
 *
 * @param inTransaction runs a block in one database transaction: everything in it is saved, or
 *   nothing is. In the app this is Room's withWriteTransaction.
 * @param now the clock for created_at and updated_at, in epoch milliseconds.
 */
class LedgerWriter(
    private val dao: ParseDao,
    private val settings: SettingsRepository,
    private val inTransaction: suspend (suspend () -> Unit) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /**
     * Saves [decision], the parse of message [messageId] made at [parsedAt], with [pipeline] for its
     * ledger rows. [reread] is true when the message had been parsed before, as after a parser
     * update. A rebuild this asks for is only marked: the caller queues it once its batch is saved.
     */
    suspend fun save(messageId: Long, decision: ParseDecision.Save, pipeline: LedgerPipeline, parsedAt: Long, reread: Boolean = false) = inTransaction {
        // Read before the save records the new status.
        val wasTransaction = dao.message(messageId)?.parseStatus == ParseStatus.TRANSACTION
        dao.saveResult(messageId, decision.status, decision.parserSet, decision.parserVersion, parsedAt, decision.cardCycle)
        saveRows(messageId, decision.transaction, pipeline, reread, wasTransaction)
    }

    /** Forgets message [messageId] with everything read from it (CLAUDE.md rule 5), and asks for a rebuild if it had rows. */
    suspend fun forget(messageId: Long) = inTransaction {
        if (dao.transactionsFrom(messageId).isNotEmpty()) settings.markLedgerRebuildNeeded()
        dao.forgetMessage(messageId)
    }

    /** The rebuild request waiting now, or null when there is none. */
    suspend fun rebuildRequest(): String? = settings.ledgerRebuildRequest()

    /**
     * Saves the ledger made again from [transactions], every SMS transaction there is, with
     * [pipeline], and clears the request it [answers] (decision 3), unless a newer request came in
     * meanwhile. Read the request before reading the transactions and the pipeline's inputs, so a
     * change made after that read is never cleared unseen. Each row keeps its id and what you set
     * by hand. One database transaction: the old ledger stays until the new one is saved.
     *
     * [forget] are stored messages the parser now reads as OTPs, or as not financial at all: they go
     * first, with everything read from them (CLAUDE.md rule 5), in the same database transaction.
     */
    suspend fun rebuild(transactions: List<SmsTransaction>, pipeline: LedgerPipeline, answers: String, forget: List<Long> = emptyList()) = inTransaction {
        for (id in forget) dao.forgetMessage(id)
        val stored = dao.smsTransactions()
        val nextId = (dao.maxTransactionId() ?: 0) + 1
        val rebuilt = pipeline.rebuild(transactions, stored.map { it.toLedgerRow() }, nextId)
        val time = now()
        val byId = stored.associateBy { it.id }
        for (row in rebuilt.rows) {
            val old = byId[row.entry.id]
            if (old == null) dao.insertTransaction(row.toEntity(time, time)) else saveOver(old, row, time)
        }
        // Last: no row saved above links to one of these any more, by the rules or by hand.
        if (rebuilt.removedIds.isNotEmpty()) dao.deleteTransactions(rebuilt.removedIds.toList())
        settings.clearLedgerRebuildRequest(answers)
    }

    /**
     * Saves what you set by hand on the rows [ids], as [change] gives it for each stored row, and
     * has [pipeline] work each row out again. Every one is a row read from an SMS. When
     * [othersMayChange], as for a kind, a link or whether a row counts, a rebuild is asked for, since
     * that can free or take other rows, and queued once the edit is saved. Returns the rows as they
     * were before.
     */
    suspend fun editByHand(
        ids: List<Long>,
        pipeline: LedgerPipeline,
        othersMayChange: Boolean,
        change: (TransactionEntity) -> ByHand,
    ): List<TransactionEntity> {
        var before = emptyList<TransactionEntity>()
        inTransaction {
            before = dao.transactionsWithIds(ids)
            val time = now()
            for (old in before) saveOver(old, pipeline.refresh(old.toLedgerRow().copy(byHand = change(old))), time)
            if (othersMayChange) settings.markLedgerRebuildNeeded()
        }
        if (othersMayChange) settings.queueLedgerRebuild()
        return before
    }

    /**
     * Saves the ledger rows of message [messageId], which now reads as [sms], or as no transaction
     * when that is null. [wasTransaction] says whether it read as a transaction until now.
     */
    private suspend fun saveRows(messageId: Long, sms: SmsTransaction?, pipeline: LedgerPipeline, reread: Boolean, wasTransaction: Boolean) {
        val stored = dao.transactionsFrom(messageId)
        when {
            stored.isEmpty() -> if (sms != null) {
                add(sms, pipeline)
                // A message read before that reports money only now, as after a parser update, may
                // be the other side of rows already in the ledger, or repeat one of them.
                if (reread) settings.markLedgerRebuildNeeded()
            }
            // No longer a transaction. Rows kept from before it stopped being one stay as they are.
            sms == null -> if (wasTransaction) {
                setAsideOrDelete(stored, pipeline)
                settings.markLedgerRebuildNeeded()
            }
            // A transaction again, with rows kept while it was not one; or one that reads differently.
            !wasTransaction || !readsAsStored(sms, stored) -> settings.markLedgerRebuildNeeded()
        }
    }

    /**
     * The rows of a message that is no longer a transaction: each is set aside
     * (LedgerPipeline.setAside) and saved when something you set is left on it (decision 4), and
     * deleted when nothing is, as when you set nothing or only linked it to another row.
     */
    private suspend fun setAsideOrDelete(stored: List<TransactionEntity>, pipeline: LedgerPipeline) {
        val time = now()
        val gone = mutableListOf<Long>()
        for (old in stored) {
            val aside = pipeline.setAside(old.toLedgerRow())
            if (aside.byHand == ByHand.NONE) gone += old.id else saveOver(old, aside, time)
        }
        if (gone.isNotEmpty()) dao.deleteTransactions(gone)
    }

    private suspend fun add(sms: SmsTransaction, pipeline: LedgerPipeline) {
        // Only rows of messages that read as transactions now: a row kept, set aside, counts nowhere.
        val since = LedgerPipeline.lookbackStart(sms.receivedAt).toEpochMilli()
        val recent = dao.smsTransactionsSince(since, ParseStatus.TRANSACTION)
        val rowId = (dao.maxTransactionId() ?: 0) + 1
        val update = pipeline.add(sms, recent.map { it.toLedgerRow() }, rowId = rowId, derivedId = rowId + 1)
        val time = now()
        for (row in update.added) dao.insertTransaction(row.toEntity(time, time))
        val byId = recent.associateBy { it.id }
        for (row in update.changed) saveOver(byId.getValue(row.entry.id), row, time)
    }

    /** Saves [row] over the stored [old] row with its id, keeping its created_at. A row that did not change is not written. */
    private suspend fun saveOver(old: TransactionEntity, row: LedgerRow, time: Long) {
        val new = row.toEntity(old.createdAt, old.updatedAt)
        if (new != old) dao.updateTransaction(new.copy(updatedAt = time))
    }

    /**
     * True when [sms] reads as its stored own row says it did: the same amount, date, direction,
     * account digits, payee and so on. What the ledger decided (the account, kind and links) is not
     * compared, and neither is a payee, UPI ID or account digits that a duplicate alert filled in
     * where the SMS had none, with the hint that goes with such a payee (see fillFromDuplicate).
     */
    private fun readsAsStored(sms: SmsTransaction, stored: List<TransactionEntity>): Boolean {
        val own = stored.firstOrNull { !it.derived }?.toLedgerEntry() ?: return false
        val read = LedgerEntry.fromParsed(own.id, sms.rawSmsId, sms.bank, sms.txn, sms.receivedAt, account = null, kind = own.kind)
        val ledgerDecided = read.copy(
            accountId = own.accountId,
            accountType = own.accountType,
            linkedId = own.linkedId,
            excluded = own.excluded,
            counterparty = own.counterparty,
            vpa = own.vpa,
            accountDigits = own.accountDigits,
            hints = own.hints,
        )
        val partyFilledIn = own.counterparty != read.counterparty
        return ledgerDecided == own &&
            sameOrFilledIn(own.counterparty, read.counterparty) &&
            sameOrFilledIn(own.vpa, read.vpa) &&
            sameOrFilledIn(own.accountDigits, read.accountDigits) &&
            (own.hints == read.hints || (partyFilledIn && own.hints == read.hints + TxnHint.COUNTERPARTY_IS_ACCOUNT))
    }

    private fun sameOrFilledIn(stored: String?, read: String?): Boolean =
        stored == read || (read.isNullOrBlank() && !stored.isNullOrBlank())
}
