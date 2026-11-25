package io.github.hisham1404.kanakku.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.SenderIds
import io.github.hisham1404.kanakku.parser.Sms
import io.github.hisham1404.kanakku.parser.SmsOutcome
import kotlinx.coroutines.flow.Flow
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.time.Instant

// Room entities, DAOs, Flow and suspend functions are explained at the top of Accounts.kt.

/** How a stored SMS reached Kanakku. */
enum class MessageSource {
    /** Read from the phone's SMS inbox, by the first scan or a later catch-up scan. */
    INBOX_SCAN,

    /** Caught as it arrived. */
    LIVE,
}

/** What the parser made of a stored SMS: [PENDING] until it is parsed, then one status per kind of outcome. */
enum class ParseStatus {
    /** Stored, not parsed yet. */
    PENDING,

    /** Money moved. The message has ledger transactions. */
    TRANSACTION,

    /** A bank notice that is not a transaction, such as a mandate or a balance. */
    NOTICE,

    /** A card statement or a payment-due reminder. */
    CARD_BILL,

    /** A payment that failed or was declined. No money moved. */
    DECLINED,

    /**
     * The unknown queue (CLAUDE.md rule 5): no template understood it, whether from one of our banks
     * or from another sender whose message reads like money moving (decision 9); or it could not be
     * saved three times, and its failure_reason says why (decision 10).
     */
    UNKNOWN,

    /** An advert from a bank. */
    PROMOTION,

    /**
     * An unknown message you marked "Not money" (decision 19). It is kept as it came, and no parse
     * changes it again: only an OTP verdict still deletes it (CLAUDE.md rule 5). The parser never
     * gives this status; only you do.
     */
    NOT_MONEY,
    ;

    companion object {
        /**
         * The status for what the parser decided, or null when the message must not be kept at all:
         * an OTP, or a message that is not financial. Such messages are never stored, so a stored
         * row that a newer parser reads that way must be deleted (CLAUDE.md rule 5).
         *
         * The `when` covers every case of the sealed types, so a new outcome makes the build fail here.
         */
        fun of(outcome: SmsOutcome): ParseStatus? = when (outcome) {
            SmsOutcome.Otp, SmsOutcome.NotFinancial -> null
            is SmsOutcome.Promotion -> PROMOTION
            is SmsOutcome.Unknown -> UNKNOWN
            is SmsOutcome.Recognised -> when (outcome.message) {
                is BankMessage.Transaction -> TRANSACTION
                is BankMessage.Notice -> NOTICE
                is BankMessage.CardBill -> CARD_BILL
                is BankMessage.Declined -> DECLINED
            }
        }
    }
}

/**
 * One bank or card SMS exactly as the phone delivered it: the evidence behind every transaction
 * (CLAUDE.md rule 4). Only messages the store gate keeps are stored: those from our bank and card
 * senders, and those from other business senders that read like money moving. Never an OTP
 * (rule 5). RawMessageRepository.save applies the gate (RawMessageGate).
 *
 * Schema version 1 has never shipped, so its columns may still change in place; from the first
 * install on, every change ships with a migration (CLAUDE.md rule 10).
 *
 * @property receivedAt when the phone received it, in epoch milliseconds.
 * @property sentAt the time the SMS centre stamped on it, in epoch milliseconds, or null when unknown.
 * @property subId the SIM it arrived on, or null when unknown.
 * @property dedupeKey a fingerprint of the message, from [dedupeKey]. Its unique index makes storing
 *   the same SMS twice impossible, so inbox scans can repeat safely.
 * @property parserSet the template set that recognised it, such as "icici-bank". Null until it is
 *   parsed, and for messages no template understood.
 * @property parserVersion that template set's version, so messages read by an older one can be parsed again.
 * @property parsedAt when it was last parsed, in epoch milliseconds.
 * @property saveFailures how many times in a row saving its parse failed. A successful save sets it
 *   back to 0. At the third failure of a message waiting for its first parse, it moves to the
 *   unknown queue (decision 10).
 * @property failureReason why the last save failed: the error's class name, such as
 *   "SQLiteConstraintException", never the error's text, which could quote the SMS. Null once a
 *   save succeeds.
 */
@Entity(
    tableName = "raw_messages",
    indices = [
        Index(value = ["dedupe_key"], unique = true),
        Index(value = ["parse_status"]),
    ],
)
data class RawMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val body: String,
    @ColumnInfo(name = "received_at") val receivedAt: Long,
    @ColumnInfo(name = "sent_at") val sentAt: Long?,
    @ColumnInfo(name = "sub_id") val subId: Int?,
    val source: MessageSource,
    @ColumnInfo(name = "dedupe_key") val dedupeKey: String,
    @ColumnInfo(name = "parse_status") val parseStatus: ParseStatus = ParseStatus.PENDING,
    @ColumnInfo(name = "parser_set") val parserSet: String? = null,
    @ColumnInfo(name = "parser_version") val parserVersion: Int? = null,
    @ColumnInfo(name = "parsed_at") val parsedAt: Long? = null,
    @ColumnInfo(name = "save_failures") val saveFailures: Int = 0,
    @ColumnInfo(name = "failure_reason") val failureReason: String? = null,
    @ColumnInfo(defaultValue = "0") val kept: Boolean = false,
) {
    // A data class prints every property in toString(). This one prints no sender or body, so a
    // stray log line cannot leak the SMS.
    override fun toString() = "RawMessageEntity(id=$id, source=$source, parseStatus=$parseStatus)"
}

/**
 * The fingerprint that tells two copies of one SMS apart from two different messages: a SHA-256
 * of the sender, a time and the text, as 64 hex characters.
 *
 * A message caught live is read from the radio's parts, and its inbox copy from what the phone's
 * SMS app saved, which may differ a little: AOSP's SMS app saves a form feed as a line break, and
 * an app may change line endings or the way it writes the sender. So the key reads both the way
 * the parser does. The sender is its six-character header ("ICICIT" for "JX-ICICIT-S" or
 * "VMICICIT"), or the trimmed, upper-cased sender when it has none. The text is [Sms.text], with
 * invisible characters dropped and every run of spaces and line breaks squeezed to one space.
 *
 * The time is [sentAt], the SMS centre's stamp, when there is one. A message caught live and the
 * same message found later by an inbox scan carry the same stamp (the PDU timestamp, and the
 * inbox's date_sent column), while the moment each saw it differs by a little. Only when there is
 * no stamp is [receivedAt] used. A [sentAt] of zero or less counts as none.
 *
 * Changing this formula after the first install would make the next catch-up store its 3-day
 * window again under new keys. Checking on the phone that a live bank SMS and its inbox copy get
 * the same key is still to do.
 *
 * Each part is written with its length in front, so "AB" + "C" and "A" + "BC" never collide.
 */
fun dedupeKey(sender: String, sentAt: Long?, receivedAt: Long, body: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    fun addPart(bytes: ByteArray) {
        digest.update(ByteBuffer.allocate(Int.SIZE_BYTES).putInt(bytes.size).array())
        digest.update(bytes)
    }
    val senderKey = SenderIds.header(sender) ?: sender.trim().uppercase()
    val time = sentAt?.takeIf { it > 0 } ?: receivedAt
    val text = Sms(sender = sender, body = body, receivedAt = Instant.EPOCH).text
    addPart(senderKey.toByteArray(Charsets.UTF_8))
    addPart(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(time).array())
    addPart(text.toByteArray(Charsets.UTF_8))
    return digest.digest().joinToString(separator = "") { "%02x".format(it) }
}

/**
 * What the parser recorded about one stored message, without its sender or text: enough to tell
 * whether an updated parser may read it differently (ParserUpgrade).
 */
data class ParseRecord(
    val id: Long,
    @ColumnInfo(name = "parse_status") val parseStatus: ParseStatus,
    @ColumnInfo(name = "parser_set") val parserSet: String?,
    @ColumnInfo(name = "parser_version") val parserVersion: Int?,
)

/** Reads and writes stored SMS. */
@Dao
interface RawMessageDao {
    /**
     * Stores a message. Returns its new row id, or -1 when the same SMS is already stored.
     * Call RawMessageRepository.save instead: it also applies the store gate, which drops OTPs.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfNew(message: RawMessageEntity): Long

    /**
     * Stores several messages in one transaction, which is much faster than one at a time for an
     * inbox scan. Returns one id per message, in order, with -1 for each one already stored.
     * Call RawMessageRepository.saveAll instead: it also applies the store gate, which drops OTPs.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfNew(messages: List<RawMessageEntity>): List<Long>

    /** One message, or null when there is none with this id. */
    @Query("SELECT * FROM raw_messages WHERE id = :id")
    suspend fun get(id: Long): RawMessageEntity?

    /** One message as it changes; null once it is gone. */
    @Query("SELECT * FROM raw_messages WHERE id = :id")
    fun observe(id: Long): Flow<RawMessageEntity?>

    /** Messages with one status, newest first. With [ParseStatus.UNKNOWN] this is the unknown queue. */
    @Query("SELECT * FROM raw_messages WHERE parse_status = :status ORDER BY received_at DESC, id DESC")
    fun observeWithStatus(status: ParseStatus): Flow<List<RawMessageEntity>>

    /** How many messages have one status, as it changes. */
    @Query("SELECT COUNT(*) FROM raw_messages WHERE parse_status = :status")
    fun observeCountWithStatus(status: ParseStatus): Flow<Int>

    /** How many messages with [status] you have not kept, as they change. */
    @Query("SELECT COUNT(*) FROM raw_messages WHERE parse_status = :status AND kept = 0")
    fun observeCountNotKept(status: ParseStatus): Flow<Int>

    /**
     * Moves message [id] from status [from] to [to], and only from [from], so a message a newer
     * parser has just read is not marked by a tap on its old state. Returns how many rows changed.
     */
    @Query("UPDATE raw_messages SET parse_status = :to WHERE id = :id AND parse_status = :from")
    suspend fun moveStatus(id: Long, from: ParseStatus, to: ParseStatus): Int

    /** Marks message [id] kept, if it still has [status]. Returns how many rows changed. */
    @Query("UPDATE raw_messages SET kept = 1 WHERE id = :id AND parse_status = :status")
    suspend fun markKept(id: Long, status: ParseStatus): Int

    /** Ids of up to [limit] messages with one status, oldest first. With [ParseStatus.PENDING] these wait for the parser. */
    @Query("SELECT id FROM raw_messages WHERE parse_status = :status ORDER BY received_at, id LIMIT :limit")
    suspend fun idsWithStatus(status: ParseStatus, limit: Int): List<Long>

    /** Records what the parser decided about one message. It saved, so any count of failed saves starts again. */
    @Query(
        "UPDATE raw_messages SET parse_status = :status, parser_set = :parserSet, " +
            "parser_version = :parserVersion, parsed_at = :parsedAt, save_failures = 0, failure_reason = NULL WHERE id = :id",
    )
    suspend fun markParsed(id: Long, status: ParseStatus, parserSet: String?, parserVersion: Int?, parsedAt: Long)

    /** When the newest stored message arrived, or null when none is stored. A catch-up scan starts from here. */
    @Query("SELECT MAX(received_at) FROM raw_messages")
    suspend fun latestReceivedAt(): Long?

    /** What the parser recorded about every stored message, oldest first. Reads no SMS text. */
    @Query("SELECT id, parse_status, parser_set, parser_version FROM raw_messages ORDER BY id")
    suspend fun parseRecords(): List<ParseRecord>

    /**
     * Deletes one message, for example one a newer parser reads as an OTP. It fails while a
     * transaction or card cycle still refers to it: the evidence stays (CLAUDE.md rule 4).
     */
    @Query("DELETE FROM raw_messages WHERE id = :id")
    suspend fun delete(id: Long)
}
