package io.github.hisham1404.kanakku.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Embedded
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

// Room entities, DAOs, Flow and suspend functions are explained at the top of Accounts.kt.

/**
 * One credit card statement: what was due, by when, and when it was paid. Amounts are whole paise.
 * A bill SMS does not always give every value, so most of them may be null.
 *
 * There is one row per card and due date, however many bill SMS mention it: a statement SMS and
 * the payment-due reminders after it all join one row ([joinBill]). Statements with no due date,
 * such as Jupiter's "bill generated", are one row each.
 *
 * @property rawMessageId the earliest statement or reminder SMS about it (CLAUDE.md rule 4), or
 *   null for one you typed in.
 */
@Entity(
    tableName = "card_cycles",
    foreignKeys = [
        // A card's statements go when the card is deleted.
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["account_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        // The SMS cannot be deleted while a statement still points at it.
        ForeignKey(
            entity = RawMessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["raw_message_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        // One statement per card and due date. SQLite counts every NULL as different here, so
        // statements with no due date never clash.
        Index(value = ["account_id", "due_date"], unique = true),
        Index(value = ["raw_message_id"]),
    ],
)
data class CardCycleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "account_id") val accountId: Long,
    @ColumnInfo(name = "statement_date") val statementDate: LocalDate?,
    @ColumnInfo(name = "total_due_paise") val totalDuePaise: Long?,
    @ColumnInfo(name = "min_due_paise") val minDuePaise: Long?,
    @ColumnInfo(name = "due_date") val dueDate: LocalDate?,
    @ColumnInfo(name = "paid_on") val paidOn: LocalDate? = null,
    @ColumnInfo(name = "raw_message_id") val rawMessageId: Long?,
) {
    // toString() leaves the amounts out, so a stray log line cannot leak them.
    override fun toString() = "CardCycleEntity(id=$id, accountId=$accountId)"
}

/**
 * The [statement] after another bill SMS for the same card and due date was read into [bill]. It
 * stays the same statement: its id, its statement date and the day you paid it are kept.
 *
 * The earliest SMS about a statement is its evidence (CLAUDE.md rule 4), and the evidence's
 * amounts come first, so the screen shows what that SMS says wherever it says it. When
 * [billIsEvidence] is true (the bill's SMS is already the evidence, or arrived before it), the
 * bill's SMS becomes the evidence and its amounts replace the statement's. Otherwise the bill only
 * fills in amounts the statement lacks; a statement you typed in also takes the bill's SMS as its
 * evidence, and keeps your amounts.
 */
fun joinBill(statement: CardCycleEntity, bill: CardCycleEntity, billIsEvidence: Boolean): CardCycleEntity =
    if (billIsEvidence) {
        statement.copy(
            rawMessageId = bill.rawMessageId,
            totalDuePaise = bill.totalDuePaise ?: statement.totalDuePaise,
            minDuePaise = bill.minDuePaise ?: statement.minDuePaise,
        )
    } else {
        statement.copy(
            rawMessageId = statement.rawMessageId ?: bill.rawMessageId,
            totalDuePaise = statement.totalDuePaise ?: bill.totalDuePaise,
            minDuePaise = statement.minDuePaise ?: bill.minDuePaise,
        )
    }

/** Reads and writes card statements. */
@Dao
interface CardCycleDao {
    /** One card's statements, latest due date first. */
    @Query("SELECT * FROM card_cycles WHERE account_id = :accountId ORDER BY due_date DESC, id DESC")
    fun observeForAccount(accountId: Long): Flow<List<CardCycleEntity>>

    /** Adds a statement and returns its new id. */
    @Insert
    suspend fun insert(cycle: CardCycleEntity): Long

    /** Saves changes to a statement, matched by its id. */
    @Update
    suspend fun update(cycle: CardCycleEntity)

    /** Records the day a statement was paid, or clears it. */
    @Query("UPDATE card_cycles SET paid_on = :paidOn WHERE id = :id")
    suspend fun setPaidOn(id: Long, paidOn: LocalDate?)

    /** Every statement with the time its SMS came, as they change, for the cards' bills (decision 21). */
    @Query(BILLS_WITH_DATES)
    fun observeAllWithDates(): Flow<List<CardBillWithDate>>

    /** One card's statements with the time each SMS came. */
    @Query("$BILLS_WITH_DATES WHERE card_cycles.account_id = :accountId")
    suspend fun billsWithDates(accountId: Long): List<CardBillWithDate>
}

/** A statement and its SMS's received time; a LEFT JOIN, so a statement with no SMS still comes. */
private const val BILLS_WITH_DATES =
    "SELECT card_cycles.*, raw_messages.received_at AS bill_received_at FROM card_cycles " +
        "LEFT JOIN raw_messages ON raw_messages.id = card_cycles.raw_message_id"

/**
 * A card statement with the time its SMS came, in epoch milliseconds, or null when it has none.
 * `@Embedded` puts the statement's own columns in this class, like a spread in JavaScript.
 */
data class CardBillWithDate(
    @Embedded val cycle: CardCycleEntity,
    @ColumnInfo(name = "bill_received_at") val billReceivedAt: Long?,
)
