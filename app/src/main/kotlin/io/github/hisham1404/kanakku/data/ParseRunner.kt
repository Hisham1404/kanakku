package io.github.hisham1404.kanakku.data

import android.util.Log
import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.ParseDao
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.SenderIds
import io.github.hisham1404.kanakku.parser.Sms
import io.github.hisham1404.kanakku.parser.SmsOutcome
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.LedgerPipeline
import io.github.hisham1404.kanakku.parser.ledger.SmsTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

/**
 * Runs the parser on stored SMS and saves what it found through [writer]. Each ParseWorker hands
 * it the row ids it was given; the app container holds the one ParseRunner the whole app shares.
 *
 * Only one parse runs at a time in the app: [parse] holds a Mutex, the coroutine version of a lock
 * (a coroutine that has to wait is paused, and no thread is blocked). So a row is never parsed by
 * two workers at once, even when an inbox scan's batch and a live message's own work both name it,
 * and a ledger rebuild never runs beside a parse.
 *
 * @param inputs builds the ledger pipeline for each batch and each rebuild.
 * @param now the clock for parsed_at, in epoch milliseconds. Tests pass a fixed one.
 * @param queueRebuild queues the work that rebuilds the ledger, after a batch asked for a rebuild.
 *   In the app this queues RebuildWorker.
 */
class ParseRunner(
    private val dao: ParseDao,
    private val writer: LedgerWriter,
    private val inputs: LedgerInputs,
    private val parser: SmsParser = SmsParser(),
    private val now: () -> Long = System::currentTimeMillis,
    private val queueRebuild: () -> Unit = {},
) {
    private val lock = Mutex()

    /**
     * Parses each stored message in [ids] and saves the result. A message that is gone is skipped.
     * A message that cannot be saved does not stop the others: it stays as it was, and a later
     * catch-up queues it again, up to its third failure ([countFailure]). If a message read
     * differently than before asked for a ledger rebuild, the rebuild is queued as work of its own,
     * which waits for the parsing to finish (RebuildWorker), so a long scan or parser update leads
     * to one rebuild, not one per batch. Returns how many messages could not be saved.
     */
    suspend fun parse(ids: List<Long>): Int = lock.withLock {
        val requestBefore = writer.rebuildRequest()
        // Read once per batch: a card bill needs your credit cards to find its card, and the
        // pipeline needs your accounts, names, rules and labels.
        val creditCards = dao.activeAccounts(AccountType.CREDIT_CARD)
        val pipeline = inputs.pipeline()
        var failed = 0
        for (id in ids) {
            try {
                parseOne(id, creditCards, pipeline)
            } catch (e: CancellationException) {
                throw e // the worker was stopped: stop here too, and it runs again later
            } catch (e: Exception) {
                failed++
                // The class name only: a message could hold an amount or a name.
                Log.w(TAG, "Could not save the parse of message $id: ${e.javaClass.simpleName}")
                countFailure(id, e)
            }
        }
        // Each message's save is its own database transaction, all done by now, so the work
        // finds the request when it looks.
        val requestAfter = writer.rebuildRequest()
        if (requestAfter != null && requestAfter != requestBefore) queueRebuild()
        failed
    }

    /**
     * Rebuilds the ledger if something asked for it: a message read differently, an edit that can
     * change other rows, a change to your accounts, names or UPI IDs, or a full inbox scan
     * (decision 3). Returns true when it rebuilt. It waits for the parse running now, if any.
     */
    suspend fun rebuildLedgerIfNeeded(): Boolean = lock.withLock { rebuildIfNeeded() }

    /**
     * Sets every card bill that has no card statement back to PENDING, and returns their ids for
     * the parse queue. Call it after you add a credit card or change one: a bill parsed before its
     * card was known got no statement, and parsing it again as it stands would change nothing.
     *
     * It waits for the parse running now, if any. A batch reads your cards once, when it starts,
     * so one that started before the change could still file a bill without its statement; once it
     * has finished, this finds that bill too.
     */
    suspend fun resetBillsWithoutStatement(): List<Long> = lock.withLock { dao.resetBillsWithoutCardCycle() }

    private suspend fun parseOne(id: Long, creditCards: List<AccountEntity>, pipeline: LedgerPipeline) {
        val message = dao.message(id) ?: return
        // null: the parser failed on a message it had read before, which keeps what it had.
        val outcome = readSafely(message) ?: return
        when (val decision = ParseDecision.of(message, outcome, creditCards)) {
            ParseDecision.Unchanged -> Unit
            ParseDecision.Forget -> writer.forget(id)
            is ParseDecision.Save -> writer.save(id, decision, pipeline, parsedAt = now(), reread = message.parseStatus != ParseStatus.PENDING)
        }
    }

    /**
     * Counts a failed save of message [id] (decision 10). At the third failure of a message waiting
     * for its first parse, it moves to the unknown queue with the error's class name as its reason,
     * never the error's text, which could quote the SMS. So one message that always fails is not
     * queued again at every catch-up, and its SMS is still kept. A message parsed before keeps what
     * it has. The count is saved on its own, after the failed save was rolled back.
     */
    private suspend fun countFailure(id: Long, error: Exception) {
        try {
            dao.recordSaveFailure(id, reason = error.javaClass.simpleName, giveUpAfter = MAX_SAVE_FAILURES, parsedAt = now())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not count the failed save of message $id: ${e.javaClass.simpleName}")
        }
    }

    /**
     * Rebuilds when asked to. A failure is logged, not thrown: the request stays, and the next
     * rebuild or catch-up tries again. Call it holding the lock.
     *
     * The request is read first, before the transactions and the pipeline's inputs, and only that
     * request is cleared: a change made while the rebuild runs asks again with a new one.
     */
    private suspend fun rebuildIfNeeded(): Boolean {
        val request = writer.rebuildRequest() ?: return false
        return try {
            val read = readEveryTransaction()
            writer.rebuild(read.transactions, inputs.pipeline(), answers = request, forget = read.forget, statuses = read.statuses)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not rebuild the ledger: ${e.javaClass.simpleName}")
            false
        }
    }

    /**
     * What a rebuild starts from: the SMS transactions, the stored messages to [forget] instead, and
     * the new status of each message that no longer reads as a transaction ([statuses]).
     */
    private class EveryTransaction(
        val transactions: List<SmsTransaction>,
        val forget: List<Long>,
        val statuses: Map<Long, ParseStatus>,
    )

    /**
     * Every stored transaction message, read again by the parser: what a rebuild starts from. A
     * message that no longer reads as a transaction is left out, so the rebuild deletes its rows,
     * but for those you set something on, which stay set aside (decision 38), as a parse of it would
     * do; its new status goes with the rebuild, so no message stays marked TRANSACTION without a
     * row that counts. A message that must not be kept, because the parser now reads it as an OTP
     * or as not financial, or because its sender sends only OTPs, is to be forgotten, with its rows
     * (CLAUDE.md rule 5), as a parse of it would do too, even when no template set's version
     * changed. If the parser fails on any message, this throws and the rebuild waits: leaving the
     * message out would delete its rows and what you set on them.
     */
    private suspend fun readEveryTransaction(): EveryTransaction {
        val transactions = mutableListOf<SmsTransaction>()
        val forget = mutableListOf<Long>()
        val statuses = mutableMapOf<Long, ParseStatus>()
        for (message in dao.messagesWithStatus(ParseStatus.TRANSACTION)) {
            val outcome = parser.parse(message.toSms())
            val status = ParseStatus.of(outcome)
            if (RawMessageGate.isOtpOnlySender(message.sender) || status == null) {
                forget += message.id
                continue
            }
            val recognised = outcome as? SmsOutcome.Recognised
            val found = recognised?.message as? BankMessage.Transaction
            if (recognised == null || found == null) {
                statuses[message.id] = status
                continue
            }
            transactions += SmsTransaction(message.id, recognised.bank, found.txn, Instant.ofEpochMilli(message.receivedAt))
        }
        return EveryTransaction(transactions, forget, statuses)
    }

    /**
     * The parser's verdict on [message], read with the time it was received, never the clock, so
     * the same message always reads the same way.
     *
     * If the parser fails on a message waiting for its first parse, the message goes to the unknown
     * queue instead of vanishing (CLAUDE.md rule 5). If it fails on a message it had read before,
     * such as when a parser update is checked, the answer is null: the message keeps what the
     * earlier parse found, with its ledger rows and your edits, and the next check tries again.
     */
    private fun readSafely(message: RawMessageEntity): SmsOutcome? = try {
        parser.parse(message.toSms())
    } catch (e: Exception) {
        Log.w(TAG, "The parser failed on message ${message.id}: ${e.javaClass.simpleName}")
        if (message.parseStatus == ParseStatus.PENDING) SmsOutcome.Unknown(SenderIds.bankOf(message.sender)) else null
    }

    private fun RawMessageEntity.toSms() = Sms(sender = sender, body = body, receivedAt = Instant.ofEpochMilli(receivedAt))

    private companion object {
        const val TAG = "ParseRunner"

        /** Failed saves after which a message waiting for its first parse goes to the unknown queue (decision 10). */
        const val MAX_SAVE_FAILURES = 3
    }
}
