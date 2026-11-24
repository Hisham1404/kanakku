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
 * Kanakku keeps a message only when it is not an OTP and comes from one of its bank or card
 * senders, matched by the header inside the sender ID ([SenderIds.bankOf]), leaving out the bank
 * headers that send nothing but OTPs.
 *
 * Messages from any other sender are not stored, as the PRD's first step says ("Keep messages from
 * known bank and card senders"). The parser would send one that reads like a bank transaction to
 * the unknown queue (SmsOutcome.Unknown with no bank, from TransactionLikeness), and its docs say
 * the app stores those; Kanakku does not, so their text never reaches the database.
 */
object RawMessageGate {
    /**
     * Bank headers that send nothing but OTPs, as the note on the headers in the parser's Banks.kt
     * says. The parser still counts them as bank headers, so an OTP its check misses, such as one
     * that also says "to be debited", would be stored in the unknown queue with its code. Kanakku
     * drops everything from them instead.
     */
    private val OTP_ONLY_HEADERS = setOf("ICICIO", "SBIOTP")

    /** True when [sender] is a bank header that sends nothing but OTPs. */
    fun isOtpOnlySender(sender: String): Boolean = SenderIds.header(sender) in OTP_ONLY_HEADERS

    /** True when messages from [sender] may be stored: one of our bank or card senders, and not an OTP-only one. */
    fun keepsSender(sender: String): Boolean = SenderIds.bankOf(sender) != null && !isOtpOnlySender(sender)

    /** True when the SMS from [sender] with this [body] may be stored. */
    fun shouldStore(sender: String, body: String): Boolean {
        if (!keepsSender(sender)) return false
        // The parser's OTP check, on the body as the parser reads it: invisible characters dropped
        // and runs of spaces and line breaks squeezed, so a code split across lines is still found.
        val text = Sms(sender = sender, body = body, receivedAt = Instant.EPOCH).text
        return !OtpDetector.isOtp(text)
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
     * message was dropped (an OTP, or not from one of our senders) or is already stored. Storing
     * the same SMS again is harmless, so inbox scans can repeat.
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

    /** The unknown queue: messages from our banks that no template understood, newest first. */
    fun unknownQueue(): Flow<List<RawMessageEntity>> = dao.observeWithStatus(ParseStatus.UNKNOWN)

    /** How many messages wait in the unknown queue, as it changes. */
    fun unknownCount(): Flow<Int> = dao.observeCountWithStatus(ParseStatus.UNKNOWN)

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
