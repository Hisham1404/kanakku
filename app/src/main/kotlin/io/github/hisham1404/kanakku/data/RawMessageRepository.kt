package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.MessageSource
import io.github.hisham1404.kanakku.data.db.ParseRecord
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageDao
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.data.db.dedupeKey
import io.github.hisham1404.kanakku.parser.OtpDetector
import io.github.hisham1404.kanakku.parser.SenderIds
import io.github.hisham1404.kanakku.parser.Sms
import io.github.hisham1404.kanakku.parser.TransactionLikeness
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/**
 * One SMS as the phone gave it, before Kanakku decides whether to keep it.
 *
 * @property receivedAt when the phone received it, in epoch milliseconds: the inbox's `date`
 *   column for a scanned message, or the moment a live message arrived.
 * @property sentAt the SMS centre's timestamp, in epoch milliseconds: the inbox's `date_sent`
 *   column for a scanned message, or SmsMessage.getTimestampMillis() for a live one. Both come from
 *   the same field of the message, so one SMS read both ways is stored once. Zero or less, or null,
 *   means unknown.
 * @property subId the SIM's subscription id, or null (or a negative id) when unknown.
 */
data class IncomingSms(
    val sender: String,
    val body: String,
    val receivedAt: Long,
    val sentAt: Long?,
    val subId: Int?,
    val source: MessageSource,
) {
    // Never print the sender or body (CLAUDE.md: no SMS text in logs).
    override fun toString() = "IncomingSms(source=$source)"
}

/**
 * Decides whether an SMS may be stored at all, before anything is written (CLAUDE.md rule 5).
 * An OTP never is. Otherwise:
 *
 * - From one of Kanakku's bank and card senders, matched by the header inside the sender ID
 *   ([SenderIds.bankOf]), every message is kept, for the parser to sort.
 * - From any other business sender, such as a bank Kanakku has no templates for or a payment app,
 *   a message is kept only when it reads like money moving in an account: the parser's own check,
 *   [TransactionLikeness.looksLikeBankTransaction]. The parser reads it as SmsOutcome.Unknown with
 *   no bank, so it waits in the unknown queue (decision 9) and its money is not lost.
 * - From anyone else, nothing: a phone number is a person, and a short code or a sender that is
 *   not in the header form is not a bank.
 *
 * Senders that send nothing but OTPs are never kept ([isOtpOnlySender]).
 */
object RawMessageGate {
    /**
     * The gate's version. Raise it whenever the gate starts keeping messages it used to drop: the
     * next catch-up then reads the whole inbox again (InboxScanner), so older messages it would now
     * keep are found too. Version 1 kept only our bank and card senders; version 2 also keeps
     * money moving from other business senders.
     */
    const val VERSION = 2

    /**
     * Bank headers that send nothing but OTPs, as the note on the headers in the parser's Banks.kt
     * says. The parser still counts them as bank headers, so an OTP its check misses, such as one
     * that also says "to be debited", would be stored in the unknown queue with its code. Kanakku
     * drops everything from them instead.
     */
    private val OTP_ONLY_HEADERS = setOf("ICICIO", "SBIOTP")

    /**
     * True when [sender] sends nothing but OTPs: one of the bank headers above, or any header with
     * "OTP" in it, such as Federal Bank's FEDOTP. Nothing from them is kept, not even a message that
     * also mentions money.
     */
    fun isOtpOnlySender(sender: String): Boolean {
        val header = SenderIds.header(sender) ?: return false
        return header in OTP_ONLY_HEADERS || "OTP" in header
    }

    /**
     * True for a business sender ID in the TRAI form: an optional two-letter operator prefix, a
     * six-character header with at least one letter, and an optional suffix letter, such as
     * "AX-ABCDEF", "AXABCDEF", "ABCDEF" or "AX-ABCDEF-S". Every bank and card sender is one. A phone
     * number, a short code such as "56767", or a name such as "Mango Pay" is not.
     */
    fun isBusinessHeader(sender: String): Boolean {
        // SenderIds.header gives null for a phone number, the six characters for a sender in the
        // TRAI form, and the whole sender for anything else, which then fails the length check.
        val header = SenderIds.header(sender) ?: return false
        return header.length == 6 && header.all { it in 'A'..'Z' || it in '0'..'9' } && header.any { it in 'A'..'Z' }
    }

    /**
     * True when messages from [sender] may be kept, so an inbox scan reads their text: a business
     * header ([isBusinessHeader]) that does not send only OTPs. Messages from anyone else are
     * skipped unread.
     */
    fun mayKeepSender(sender: String): Boolean = isBusinessHeader(sender) && !isOtpOnlySender(sender)

    /** True when the SMS from [sender] with this [body] may be stored. */
    fun shouldStore(sender: String, body: String): Boolean {
        if (!mayKeepSender(sender)) return false
        // The parser's checks, on the body as the parser reads it: invisible characters dropped
        // and runs of spaces and line breaks squeezed, so a code split across lines is still found.
        val text = Sms(sender = sender, body = body, receivedAt = Instant.EPOCH).text
        if (OtpDetector.isOtp(text)) return false
        return SenderIds.bankOf(sender) != null || TransactionLikeness.looksLikeBankTransaction(text)
    }
}

/**
 * The stored SMS: the only way messages get into the raw_messages table, the unknown queue for the
 * screens, and the bookkeeping the parse worker needs.
 *
 * A repository is a small class that the screens and workers call instead of the DAOs. It is where
 * rules about the data live, such as the store gate below.
 */
class RawMessageRepository(
    private val dao: RawMessageDao,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /**
     * Stores [sms] when [RawMessageGate] lets it through. Returns the new row id, or null when the
     * message was dropped (an OTP, or a message the gate does not keep) or is already stored.
     * Storing the same SMS again is harmless, so inbox scans can repeat.
     */
    suspend fun save(sms: IncomingSms): Long? {
        if (!RawMessageGate.shouldStore(sms.sender, sms.body)) return null
        return dao.insertIfNew(rowFor(sms)).takeIf { it != -1L }
    }

    /**
     * Stores every message in [messages] that [RawMessageGate] lets through, in one transaction.
     * Returns the ids of the rows it added; messages that were dropped or already stored add none.
     * The inbox scan uses this, so scanning the same messages again adds nothing.
     */
    suspend fun saveAll(messages: List<IncomingSms>): List<Long> {
        val rows = messages.filter { RawMessageGate.shouldStore(it.sender, it.body) }.map(::rowFor)
        if (rows.isEmpty()) return emptyList()
        return dao.insertAllIfNew(rows).filter { it != -1L }
    }

    /** The row to store for one SMS. An unknown SMS centre stamp or SIM is stored as null. */
    private fun rowFor(sms: IncomingSms): RawMessageEntity {
        val sentAt = sms.sentAt?.takeIf { it > 0 }
        return RawMessageEntity(
            sender = sms.sender,
            body = sms.body,
            receivedAt = sms.receivedAt,
            sentAt = sentAt,
            subId = sms.subId?.takeIf { it >= 0 },
            source = sms.source,
            dedupeKey = dedupeKey(sms.sender, sentAt, sms.receivedAt, sms.body),
        )
    }

    /**
     * The unknown queue, newest first: messages no template understood, from our banks or from other
     * senders when they read like money moving, and messages that could not be saved (decision 10).
     */
    fun unknownQueue(): Flow<List<RawMessageEntity>> = dao.observeWithStatus(ParseStatus.UNKNOWN)

    /** How many messages wait in the unknown queue, as it changes. */
    fun unknownCount(): Flow<Int> = dao.observeCountWithStatus(ParseStatus.UNKNOWN)

    /** How many stored messages have [status], as it changes. */
    fun countWithStatus(status: ParseStatus): Flow<Int> = dao.observeCountWithStatus(status)

    /** How many unknown messages still wait for "Not money" or "Keep": the ones you have not kept. */
    fun unknownWaitingCount(): Flow<Int> = dao.observeCountNotKept(ParseStatus.UNKNOWN)

    /**
     * You said unknown message [id] holds no money (decision 19). It leaves the queue with status
     * NOT_MONEY and is kept, as it came. A message that is no longer unknown is left as it is.
     */
    suspend fun markNotMoney(id: Long) {
        dao.moveStatus(id, from = ParseStatus.UNKNOWN, to = ParseStatus.NOT_MONEY)
    }

    /** You kept unknown message [id] for a future template: it stays in the queue and stops asking. */
    suspend fun keep(id: Long) {
        dao.markKept(id, ParseStatus.UNKNOWN)
    }

    /** One stored message as it changes, for showing the original SMS. */
    fun message(id: Long): Flow<RawMessageEntity?> = dao.observe(id)

    /** One stored message, or null. The parse worker reads it by the row id it was given. */
    suspend fun get(id: Long): RawMessageEntity? = dao.get(id)

    /** Ids of up to [limit] messages waiting for the parser, oldest first. */
    suspend fun pendingIds(limit: Int): List<Long> = dao.idsWithStatus(ParseStatus.PENDING, limit)

    /** Records what the parser decided about message [id]. */
    suspend fun markParsed(id: Long, status: ParseStatus, parserSet: String?, parserVersion: Int?) {
        dao.markParsed(id, status, parserSet, parserVersion, parsedAt = now())
    }

    /** When the newest stored message arrived, or null when none is stored. */
    suspend fun latestReceivedAt(): Long? = dao.latestReceivedAt()

    /** What the parser recorded about every stored message, oldest first, for checking a parser update. */
    suspend fun parseRecords(): List<ParseRecord> = dao.parseRecords()
}
