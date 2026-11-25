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
import io.github.hisham1404.kanakku.parser.categories.CategoryLayer
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.PairStrength
import io.github.hisham1404.kanakku.parser.ledger.PairType
import io.github.hisham1404.kanakku.parser.ledger.ReviewReason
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
 * One row of the ledger, as the parser's LedgerPipeline works it out (decisions 4 to 8). The kind,
 * account type, category layer, pair type and review reasons are the parser's own enums, stored by
 * name (decision 6). LedgerRows.kt turns a row into the pipeline's LedgerRow and back; a row read
 * back equals the one the pipeline made, apart from its category, which the pipeline always works
 * out again.
 *
 * Amounts are whole paise in a Long, never a decimal (CLAUDE.md rule 2), and always zero or more:
 * [direction] says which way the money went. The amount, date, account digits and direction come
 * only from the parser (rule 3).
 *
 * Schema version 1 has never shipped, so these columns may still change in place. From the first
 * install on, every change ships with a migration (rule 10).
 *
 * @property rawMessageId the SMS this row was read from (rule 4). Null only for manual entries. A
 *   card side the ledger derived shares the SMS of its bank row, so one SMS has at most two rows:
 *   its own and, with [derived] true, the derived one (decision 5).
 * @property accountId your account it belongs to, or null when none matched.
 * @property accountType that account's type, or null with no account.
 * @property bank the parser's bank, kept for matching. Null for manual entries.
 * @property instrument the parser's instrument: bank account, debit card or credit card.
 * @property accountDigits the digits as the SMS printed them, kept for matching.
 * @property kindReason why the row has its kind, for the detail screen.
 * @property kindSure false when the kind rules had to guess.
 * @property counterparty the merchant or person as the SMS wrote it, before cleaning.
 * @property vpa the UPI ID, when the SMS gave one.
 * @property reference the UPI reference, RRN or UTR, used to find duplicates and the other side of a transfer.
 * @property hints facts the parser saw in the wording, such as REFUND or CARD_BILL_PAYMENT.
 * @property balancePaise the balance the SMS printed after this money moved, if any.
 * @property availableLimitPaise the card's available limit the SMS printed, if any. With
 *   [balancePaise] it tells two equal payments minutes apart from one payment reported twice.
 * @property txnDate the transaction's date in India (IST).
 * @property receivedAt when its SMS arrived, or when a manual entry was made, in epoch milliseconds.
 * @property linkStrength how sure the link to [linkedTxnId] is; set whenever the row has a link.
 *   [linkType] says what the two rows are, and is null for a link no pair rule made: a derived card
 *   side, or a link you made. [linkReason] says why, in plain words.
 * @property duplicateOf the earlier row this one repeats, or may repeat; [duplicateSure] and
 *   [duplicateReason] say how sure and why. A sure duplicate is [excluded]; a possible one waits
 *   for review.
 * @property merchantKey the cleaned merchant name the categoriser looked at.
 * @property categoryLayer the categoriser layer that chose [categoryKey], or MANUAL when you chose
 *   it. Null for kinds that get no category: income, transfers, card bill payments, investments.
 * @property categoryScore how sure that layer was, from 0 to 1. A confidence, not money.
 * @property reviewReasons why the row waits in the review inbox (decision 7). Empty for history:
 *   rows dated before the cut-off set at the first scan (decision 8).
 * @property needsReview true exactly when [reviewReasons] is not empty, for the inbox queries.
 * @property linkedTxnId the other side of a transfer, card bill payment, reversal or derived card
 *   side (rule 6).
 * @property derived true for a row the ledger made itself because no SMS reports that side.
 * @property excluded true when the ledger set the row aside: a sure duplicate alert, or a row kept
 *   aside ([keptAside]). Whether a row counts is LedgerRow's counts(), which also reads [handCounted].
 * @property keptAside true for a row kept, set aside, for what you set on it, while its SMS no longer
 *   reads as a transaction or its card side is no longer made (decision 38). It counts nowhere,
 *   shows in no list and is never one of the rows a new transaction looks through.
 * @property notAdded true when the row's SMS names card or account digits that are none of your
 *   accounts, or its account is one you archived (decision 26). The row is kept, shown muted with
 *   the reason "Card or account not added", and counts nowhere until you add or restore the account.
 * @property handKind the kind you set by hand. With [handLinkedId], [handUnlinked],
 *   [handCategoryKey], [handCounted] and [note], it is the parser's ByHand: what you set by hand
 *   (decision 4). Null, or false for [handUnlinked], when you set nothing. Parsing again and
 *   rebuilding the ledger never change them.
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
        // The three links between rows: deleting the row pointed at clears the link. They are
        // checked when the database transaction ends rather than at each write (`deferred`),
        // because a new row and its card side point at each other, so whichever is saved first
        // points at a row that is not there yet.
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["linked_txn_id"],
            onDelete = ForeignKey.SET_NULL,
            deferred = true,
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["duplicate_of"],
            onDelete = ForeignKey.SET_NULL,
            deferred = true,
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["hand_linked_id"],
            onDelete = ForeignKey.SET_NULL,
            deferred = true,
        ),
    ],
    indices = [
        Index(value = ["account_id", "txn_date"]),
        Index(value = ["txn_date"]),
        Index(value = ["received_at"]),
        Index(value = ["reference"]),
        Index(value = ["linked_txn_id"]),
        Index(value = ["duplicate_of"]),
        Index(value = ["hand_linked_id"]),
        // At most two rows per SMS: its own and the card side derived from it (decision 5).
        // Manual rows have no SMS, and SQLite lets any number of rows share a NULL here.
        Index(value = ["raw_message_id", "derived"], unique = true),
    ],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "raw_message_id") val rawMessageId: Long?,
    val source: TxnSource,
    @ColumnInfo(name = "account_id") val accountId: Long? = null,
    @ColumnInfo(name = "account_type") val accountType: AccountType? = null,
    val bank: Bank?,
    val instrument: Instrument?,
    @ColumnInfo(name = "account_digits") val accountDigits: String?,
    @ColumnInfo(name = "amount_paise") val amountPaise: Long,
    val direction: Direction,
    val kind: Kind,
    @ColumnInfo(name = "kind_reason") val kindReason: String,
    @ColumnInfo(name = "kind_sure") val kindSure: Boolean,
    val channel: Channel = Channel.OTHER,
    val counterparty: String? = null,
    val vpa: String? = null,
    val reference: String? = null,
    val hints: Set<TxnHint> = emptySet(),
    @ColumnInfo(name = "balance_paise") val balancePaise: Long? = null,
    @ColumnInfo(name = "available_limit_paise") val availableLimitPaise: Long? = null,
    @ColumnInfo(name = "txn_date") val txnDate: LocalDate,
    @ColumnInfo(name = "received_at") val receivedAt: Long,
    @ColumnInfo(name = "link_type") val linkType: PairType? = null,
    @ColumnInfo(name = "link_strength") val linkStrength: PairStrength? = null,
    @ColumnInfo(name = "link_reason") val linkReason: String? = null,
    @ColumnInfo(name = "duplicate_of") val duplicateOf: Long? = null,
    @ColumnInfo(name = "duplicate_sure") val duplicateSure: Boolean? = null,
    @ColumnInfo(name = "duplicate_reason") val duplicateReason: String? = null,
    @ColumnInfo(name = "merchant_key") val merchantKey: String? = null,
    @ColumnInfo(name = "merchant_name") val merchantName: String? = null,
    @ColumnInfo(name = "category_key") val categoryKey: String? = null,
    @ColumnInfo(name = "category_layer") val categoryLayer: CategoryLayer? = null,
    @ColumnInfo(name = "category_score") val categoryScore: Double? = null,
    @ColumnInfo(name = "category_reason") val categoryReason: String? = null,
    @ColumnInfo(name = "review_reasons") val reviewReasons: Set<ReviewReason> = emptySet(),
    @ColumnInfo(name = "needs_review") val needsReview: Boolean = false,
    @ColumnInfo(name = "linked_txn_id") val linkedTxnId: Long? = null,
    val derived: Boolean = false,
    val excluded: Boolean = false,
    @ColumnInfo(name = "kept_aside") val keptAside: Boolean = false,
    @ColumnInfo(name = "not_added") val notAdded: Boolean = false,
    @ColumnInfo(name = "hand_kind") val handKind: Kind? = null,
    @ColumnInfo(name = "hand_linked_id") val handLinkedId: Long? = null,
    @ColumnInfo(name = "hand_unlinked") val handUnlinked: Boolean = false,
    @ColumnInfo(name = "hand_category_key") val handCategoryKey: String? = null,
    @ColumnInfo(name = "hand_counted") val handCounted: Boolean? = null,
    val note: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    init {
        require((source == TxnSource.SMS) == (rawMessageId != null)) {
            "An SMS transaction keeps a reference to its raw SMS, and a manual one has none (CLAUDE.md rule 4)"
        }
        require(amountPaise >= 0) { "amount_paise is never negative: direction says which way the money went" }
        require(needsReview == reviewReasons.isNotEmpty()) { "needs_review is true exactly when the row has a review reason" }
        require(handLinkedId == null || !handUnlinked) { "A row is linked by hand or unlinked by hand, not both" }
    }

    // A data class prints every property in toString(). This one prints no amount, name or digits,
    // so a stray log line cannot leak them.
    override fun toString() = "TransactionEntity(id=$id, source=$source, kind=$kind)"
}

/** A transaction with the SMS it was read from, for the detail screen. [message] is null for manual entries. */
data class TransactionWithMessage(
    @Embedded val transaction: TransactionEntity,
    @Relation(parentColumns = ["raw_message_id"], entityColumns = ["id"])
    val message: RawMessageEntity?,
)

/**
 * Reads the ledger for the screens. Lists come newest first. What you set by hand on a row goes
 * through LedgerRepository, which has the ledger rules work the row out again; only the note,
 * which no rule reads, is saved here directly.
 */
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

    /**
     * Every transaction with the SMS it was read from, newest first, as they change: what the
     * screens read (decision 14). Room reads the messages in a second query, in the same
     * transaction, so a row and its message always agree.
     */
    @Transaction
    @Query("SELECT * FROM transactions ORDER BY txn_date DESC, received_at DESC, id DESC")
    fun observeAllWithMessages(): Flow<List<TransactionWithMessage>>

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

    /** The rows read from one SMS: its own, then the card side derived from it, if any (decision 5). */
    @Query("SELECT * FROM transactions WHERE raw_message_id = :rawMessageId ORDER BY derived, id")
    suspend fun forRawMessage(rawMessageId: Long): List<TransactionEntity>

    /** Sets or clears your note on a row. */
    @Query("UPDATE transactions SET note = :note, updated_at = :now WHERE id = :id")
    suspend fun setNote(id: Long, note: String?, now: Long)
}
