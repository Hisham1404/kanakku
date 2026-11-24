package io.github.hisham1404.kanakku.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Relation
import androidx.room3.Transaction
import androidx.room3.Update
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.TxnHint
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

// Room entities, DAOs, Flow and suspend functions are explained at the top of Accounts.kt.

/** Where a ledger row came from. */
enum class TxnSource {
    /** Read from a stored SMS. */
    SMS,

    /** Typed in by you, such as a cash payment. */
    MANUAL,
}

/**
 * What a transaction is. Only [SPEND] is spending; self-transfers, card bill payments and
 * investments only move money (CLAUDE.md rule 6). The ledger decides it. The names match the
 * ledger's enum in the parser module, and a later step maps one onto the other.
 */
enum class TxnKind { SPEND, INCOME, SELF_TRANSFER, CARD_PAYMENT, REFUND, FEE, INVESTMENT, CASH_WITHDRAWAL }

/**
 * Which step chose the category, so the app can show why (CLAUDE.md, "Categorisation layers"):
 * your rules, your past corrections, the merchant dictionary, a fuzzy match, the small model, the
 * default for payments to people, your own choice on this transaction, or nothing yet.
 */
enum class CategoryLayer { USER_RULE, CORRECTION, DICTIONARY, FUZZY, MODEL, PERSON_DEFAULT, MANUAL, NONE }

/**
 * One row of the ledger.
 *
 * Amounts are whole paise in a Long, never a decimal (CLAUDE.md rule 2), and always zero or more:
 * [direction] says which way the money went. The amount, date, account digits and direction are
 * copied from the parser's result and nothing else writes them (rule 3).
 *
 * @property rawMessageId the SMS this row was read from (rule 4). Null only for manual entries.
 * @property accountId your account it belongs to, or null until matching finds it.
 * @property bank the parser's bank, kept for matching. Null for manual entries.
 * @property instrument the parser's instrument: bank account, debit card or credit card.
 * @property accountDigits the digits as the SMS printed them, kept for matching.
 * @property kindReason why the ledger chose [kind], for the detail screen.
 * @property kindSure false when the ledger had to guess [kind].
 * @property counterparty the merchant or person as the SMS wrote it, before cleaning.
 * @property vpa the UPI ID, when the SMS gave one.
 * @property reference the UPI reference, RRN or UTR, used to find duplicates and the other side of a transfer.
 * @property hints facts the parser saw in the wording, such as REFUND or CARD_BILL_PAYMENT.
 * @property txnDate the transaction's date in India (IST).
 * @property receivedAt when its SMS arrived, or when a manual entry was made, in epoch
 *   milliseconds. It orders rows within a day.
 * @property merchantKey the cleaned merchant name used to look up categories.
 * @property categoryScore how sure the deciding layer was, from 0 to 1. A confidence, not money.
 * @property needsReview true while the row waits in the review inbox.
 * @property linkedTxnId the other side of a self-transfer or card bill payment (rule 6).
 * @property derived true when the ledger made this row from another one instead of reading it from
 *   an SMS of its own, such as the second side of a transfer that only one bank reported.
 * @property excluded true when you chose to leave this row out of totals and the spendline.
 */
@Entity(
    tableName = "transactions",
    foreignKeys = [
        // The SMS cannot be deleted while a transaction still points at it (rule 4).
        ForeignKey(
            entity = RawMessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["raw_message_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        // Deleting an account leaves its transactions unmatched instead of deleting them.
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["account_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        // Deleting one side of a transfer clears the link on the other.
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["linked_txn_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["account_id", "txn_date"]),
        Index(value = ["txn_date"]),
        Index(value = ["reference"]),
        Index(value = ["linked_txn_id"]),
        Index(value = ["raw_message_id"]),
    ],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "raw_message_id") val rawMessageId: Long?,
    val source: TxnSource,
    @ColumnInfo(name = "account_id") val accountId: Long? = null,
    val bank: Bank?,
    val instrument: Instrument?,
    @ColumnInfo(name = "account_digits") val accountDigits: String?,
    @ColumnInfo(name = "amount_paise") val amountPaise: Long,
    val direction: Direction,
    val kind: TxnKind,
    @ColumnInfo(name = "kind_reason") val kindReason: String? = null,
    @ColumnInfo(name = "kind_sure") val kindSure: Boolean = false,
    val channel: Channel?,
    val counterparty: String? = null,
    val vpa: String? = null,
    val reference: String? = null,
    val hints: Set<TxnHint> = emptySet(),
    @ColumnInfo(name = "txn_date") val txnDate: LocalDate,
    @ColumnInfo(name = "received_at") val receivedAt: Long,
    @ColumnInfo(name = "merchant_key") val merchantKey: String? = null,
    @ColumnInfo(name = "merchant_name") val merchantName: String? = null,
    @ColumnInfo(name = "category_key") val categoryKey: String? = null,
    @ColumnInfo(name = "category_layer") val categoryLayer: CategoryLayer = CategoryLayer.NONE,
    @ColumnInfo(name = "category_score") val categoryScore: Double? = null,
    @ColumnInfo(name = "needs_review") val needsReview: Boolean = false,
    @ColumnInfo(name = "linked_txn_id") val linkedTxnId: Long? = null,
    val derived: Boolean = false,
    val excluded: Boolean = false,
    val note: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    init {
        require((source == TxnSource.SMS) == (rawMessageId != null)) {
            "An SMS transaction keeps a reference to its raw SMS, and a manual one has none (CLAUDE.md rule 4)"
        }
        require(amountPaise >= 0) { "amount_paise is never negative: direction says which way the money went" }
    }

    // A data class prints every property in toString(). This one prints no amount, name or digits,
    // so a stray log line cannot leak them.
    override fun toString() = "TransactionEntity(id=$id, source=$source, kind=$kind)"
}

/**
 * The ledger row [existing] after its SMS was parsed again into [fresh]. It stays the same row,
 * with the same id, so your category, note and exclusion, its account and its transfer link all
 * stay with it.
 *
 * Only what the parser reads is taken from [fresh] (CLAUDE.md rule 3): the bank, instrument,
 * digits, amount, direction, channel, counterparty, UPI ID, reference, hints and date. The kind is
 * taken too while it is still TransactionWriter's placeholder; once the ledger is sure of it
 * ([TransactionEntity.kindSure]), it stays. When the parser read nothing new, [existing] comes back
 * unchanged, so nothing needs writing.
 */
fun reparsedRow(existing: TransactionEntity, fresh: TransactionEntity): TransactionEntity {
    val keepKind = existing.kindSure
    val corrected = existing.copy(
        bank = fresh.bank,
        instrument = fresh.instrument,
        accountDigits = fresh.accountDigits,
        amountPaise = fresh.amountPaise,
        direction = fresh.direction,
        channel = fresh.channel,
        counterparty = fresh.counterparty,
        vpa = fresh.vpa,
        reference = fresh.reference,
        hints = fresh.hints,
        txnDate = fresh.txnDate,
        kind = if (keepKind) existing.kind else fresh.kind,
        kindReason = if (keepKind) existing.kindReason else fresh.kindReason,
        kindSure = if (keepKind) existing.kindSure else fresh.kindSure,
    )
    return if (corrected == existing) existing else corrected.copy(updatedAt = fresh.updatedAt)
}

/** A transaction with the SMS it was read from, for the detail screen. [message] is null for manual entries. */
data class TransactionWithMessage(
    @Embedded val transaction: TransactionEntity,
    @Relation(parentColumns = ["raw_message_id"], entityColumns = ["id"])
    val message: RawMessageEntity?,
)

/** Reads and writes the ledger. Lists come newest first. */
@Dao
interface TransactionDao {
    /** Adds a ledger row and returns its new id. */
    @Insert
    suspend fun insert(transaction: TransactionEntity): Long

    /** Saves a whole row, matched by its id. */
    @Update
    suspend fun update(transaction: TransactionEntity)

    /** Deletes one row. A row linked to it loses its link. */
    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun delete(id: Long)

    /** One row, or null when there is none with this id. */
    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun get(id: Long): TransactionEntity?

    /** One row with its SMS, as it changes; null once it is gone. */
    @Transaction
    @Query("SELECT * FROM transactions WHERE id = :id")
    fun observeWithMessage(id: Long): Flow<TransactionWithMessage?>

    /** Transactions dated from [from] up to, but not including, [until]. A month is its first day to the next month's first day. */
    @Query(
        "SELECT * FROM transactions WHERE txn_date >= :from AND txn_date < :until " +
            "ORDER BY txn_date DESC, received_at DESC, id DESC",
    )
    fun observeBetween(from: LocalDate, until: LocalDate): Flow<List<TransactionEntity>>

    /** One account's transactions. */
    @Query("SELECT * FROM transactions WHERE account_id = :accountId ORDER BY txn_date DESC, received_at DESC, id DESC")
    fun observeForAccount(accountId: Long): Flow<List<TransactionEntity>>

    /** The review inbox. */
    @Query("SELECT * FROM transactions WHERE needs_review = 1 ORDER BY txn_date DESC, received_at DESC, id DESC")
    fun observeNeedingReview(): Flow<List<TransactionEntity>>

    /** How many rows wait in the review inbox, as it changes. */
    @Query("SELECT COUNT(*) FROM transactions WHERE needs_review = 1")
    fun observeNeedingReviewCount(): Flow<Int>

    /** The rows read from one SMS, for parsing it again. */
    @Query("SELECT * FROM transactions WHERE raw_message_id = :rawMessageId ORDER BY id")
    suspend fun forRawMessage(rawMessageId: Long): List<TransactionEntity>

    /** Rows with this bank reference: candidates for duplicates and for the other side of a transfer. */
    @Query("SELECT * FROM transactions WHERE reference = :reference ORDER BY id")
    suspend fun withReference(reference: String): List<TransactionEntity>

    /** Sets one side of a link only. Use [link] and [unlink], which keep both sides in step. */
    @Query("UPDATE transactions SET linked_txn_id = :linkedTxnId, updated_at = :now WHERE id = :id")
    suspend fun setLinkedTxnId(id: Long, linkedTxnId: Long?, now: Long)

    /**
     * Joins the two sides of a self-transfer or card bill payment, each pointing at the other
     * (CLAUDE.md rule 6). Any earlier link of either side is cleared first. One transaction: both
     * links are saved, or neither.
     */
    @Transaction
    suspend fun link(firstId: Long, secondId: Long, now: Long) {
        require(firstId != secondId) { "A transaction cannot be linked to itself" }
        unlink(firstId, now)
        unlink(secondId, now)
        setLinkedTxnId(firstId, secondId, now)
        setLinkedTxnId(secondId, firstId, now)
    }

    /** Clears the link on this transaction and on the one it pointed at. */
    @Transaction
    suspend fun unlink(id: Long, now: Long) {
        val other = get(id)?.linkedTxnId ?: return
        setLinkedTxnId(id, null, now)
        setLinkedTxnId(other, null, now)
    }

    /** Records a category, the layer that chose it and how sure it was, and whether the row still needs review. */
    @Query(
        "UPDATE transactions SET category_key = :categoryKey, category_layer = :layer, category_score = :score, " +
            "needs_review = :needsReview, updated_at = :now WHERE id = :id",
    )
    suspend fun setCategory(id: Long, categoryKey: String?, layer: CategoryLayer, score: Double?, needsReview: Boolean, now: Long)

    /** Sets or clears your note on a row. */
    @Query("UPDATE transactions SET note = :note, updated_at = :now WHERE id = :id")
    suspend fun setNote(id: Long, note: String?, now: Long)

    /** Leaves a row out of totals and the spendline, or puts it back. */
    @Query("UPDATE transactions SET excluded = :excluded, updated_at = :now WHERE id = :id")
    suspend fun setExcluded(id: Long, excluded: Boolean, now: Long)

    /** Puts a row in the review inbox, or takes it out. */
    @Query("UPDATE transactions SET needs_review = :needsReview, updated_at = :now WHERE id = :id")
    suspend fun setNeedsReview(id: Long, needsReview: Boolean, now: Long)
}
