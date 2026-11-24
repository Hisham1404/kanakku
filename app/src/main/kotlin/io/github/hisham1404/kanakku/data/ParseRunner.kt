package io.github.hisham1404.kanakku.data

import android.util.Log
import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.AccountType
import io.github.hisham1404.kanakku.data.db.ParseDao
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.parser.SenderIds
import io.github.hisham1404.kanakku.parser.Sms
import io.github.hisham1404.kanakku.parser.SmsOutcome
import io.github.hisham1404.kanakku.parser.SmsParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

/**
 * Runs the parser on stored SMS and saves what it found. Each ParseWorker hands it the row ids it
 * was given; the app container holds the one ParseRunner the whole app shares.
 *
 * Only one parse runs at a time in the app: [parse] holds a Mutex, the coroutine version of a lock
 * (a coroutine that has to wait is paused, and no thread is blocked). So a row is never parsed by
 * two workers at once, even when an inbox scan's batch and a live message's own work both name it.
 *
 * @param now the clock for parsed_at, in epoch milliseconds. Tests pass a fixed one.
 */
class ParseRunner(
    private val dao: ParseDao,
    private val parser: SmsParser = SmsParser(),
    private val writer: TransactionWriter = TransactionWriter(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()

    /**
     * Parses each stored message in [ids] and saves the result. A message that is gone is skipped.
     * A message that cannot be saved does not stop the others: it stays PENDING, and a later
     * catch-up queues it again. Returns how many could not be saved.
     */
    suspend fun parse(ids: List<Long>): Int = lock.withLock {
        // Read once per batch: a card bill needs your credit cards to find its card.
        val creditCards = dao.activeAccounts(AccountType.CREDIT_CARD)
        var failed = 0
        for (id in ids) {
            try {
                parseOne(id, creditCards)
            } catch (e: CancellationException) {
                throw e // the worker was stopped: stop here too, and it runs again later
            } catch (e: Exception) {
                failed++
                // The class name only: a message could hold an amount or a name.
                Log.w(TAG, "Could not save the parse of message $id: ${e.javaClass.simpleName}")
            }
        }
        failed
    }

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

    private suspend fun parseOne(id: Long, creditCards: List<AccountEntity>) {
        val message = dao.message(id) ?: return
        // null: the parser failed on a message it had read before, which keeps what it had.
        val outcome = readSafely(message) ?: return
        when (val decision = ParseDecision.of(message, outcome, creditCards, writer)) {
            ParseDecision.Unchanged -> Unit
            ParseDecision.Forget -> dao.forgetMessage(id)
            is ParseDecision.Save -> dao.saveResult(
                messageId = id,
                status = decision.status,
                parserSet = decision.parserSet,
                parserVersion = decision.parserVersion,
                parsedAt = now(),
                transaction = decision.transaction,
                cardCycle = decision.cardCycle,
            )
        }
    }

    /**
     * The parser's verdict on [message], read with the time it was received, never the clock, so
     * the same message always reads the same way.
     *
     * If the parser fails on a message waiting for its first parse, the message goes to the unknown
     * queue instead of vanishing (CLAUDE.md rule 5). If it fails on a message it had read before,
     * such as when a parser update is checked, the answer is null: the message keeps what the
     * earlier parse found, with its ledger row and your edits, and the next check tries again.
     */
    private fun readSafely(message: RawMessageEntity): SmsOutcome? {
        val sms = Sms(sender = message.sender, body = message.body, receivedAt = Instant.ofEpochMilli(message.receivedAt))
        return try {
            parser.parse(sms)
        } catch (e: Exception) {
            Log.w(TAG, "The parser failed on message ${message.id}: ${e.javaClass.simpleName}")
            if (message.parseStatus == ParseStatus.PENDING) SmsOutcome.Unknown(SenderIds.bankOf(message.sender)) else null
        }
    }

    private companion object {
        const val TAG = "ParseRunner"
    }
}
