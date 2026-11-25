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
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import kotlinx.coroutines.flow.Flow

/** Last digits as a person types them: 3 to 6 ASCII digits. Not \d, which takes any script's digits on the phone. */
private val LAST_DIGITS = Regex("[0-9]{3,6}")

/**
 * One of your bank accounts or credit cards, or your cash.
 *
 * A Room entity is a class that Room maps to a table: each property is a column, and Room writes
 * the SQL that creates the table and reads and writes its rows.
 *
 * @property type a bank account, a credit card or cash: the parser's [AccountType], stored as its
 *   name, so the ledger rules and the database use one enum (decision 6).
 * @property bank the parser's [Bank], stored as its name. Null for cash, and for an account at a
 *   bank Kanakku has no templates for.
 * @property digits the last digits as you entered them, 3 to 6 of them. Banks print 3, 4 or 6
 *   digits in their SMS, so matching compares them as a suffix, never with equality.
 * @property statementDay the day of the month a card statement is made. Cards only.
 * @property dueDay the day of the month a card bill is due. Cards only.
 * @property createdAt when the account was added, in epoch milliseconds.
 */
@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: AccountType,
    val bank: Bank?,
    val digits: String?,
    @ColumnInfo(name = "statement_day") val statementDay: Int? = null,
    @ColumnInfo(name = "due_day") val dueDay: Int? = null,
    val archived: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long,
) {
    init {
        require(digits == null || LAST_DIGITS.matches(digits)) { "Account digits must be 3 to 6 digits" }
        require(statementDay == null || statementDay in 1..31) { "statement_day must be from 1 to 31" }
        require(dueDay == null || dueDay in 1..31) { "due_day must be from 1 to 31" }
        require(type != AccountType.CASH || (bank == null && digits == null)) { "Cash has no bank and no digits" }
    }

    // A data class prints every property in toString(). This one prints no digits, so a stray log
    // line cannot leak them.
    override fun toString() = "AccountEntity(id=$id, type=$type)"
}

/**
 * A debit card on a bank account. A card spend's SMS prints the card's digits, not the account's,
 * so matching needs both. Deleting the account deletes its cards.
 */
@Entity(
    tableName = "account_cards",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["account_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["account_id", "digits"], unique = true)],
)
data class AccountCardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "account_id") val accountId: Long,
    val digits: String,
) {
    init {
        require(LAST_DIGITS.matches(digits)) { "Card digits must be 3 to 6 digits" }
    }

    override fun toString() = "AccountCardEntity(id=$id, accountId=$accountId)"
}

/** An account with its debit cards. Room fills [cards] with a second query (the @Relation). */
data class AccountWithCards(
    @Embedded val account: AccountEntity,
    @Relation(parentColumns = ["id"], entityColumns = ["account_id"])
    val cards: List<AccountCardEntity>,
)

/**
 * Reads and writes accounts and their cards.
 *
 * A DAO (data access object) is an interface that Room implements at build time from the SQL in
 * its annotations; KSP checks every query against the schema when the app builds. A function that
 * returns a Flow is a live query: it sends a new list whenever the tables it reads change. A
 * `suspend` function waits for the database without blocking a thread; call it from a coroutine.
 */
@Dao
interface AccountDao {
    /** Accounts that are not archived, with their cards. */
    @Transaction
    @Query("SELECT * FROM accounts WHERE archived = 0 ORDER BY type, name")
    fun observeActive(): Flow<List<AccountWithCards>>

    /** Every account, archived ones last. */
    @Transaction
    @Query("SELECT * FROM accounts ORDER BY archived, type, name")
    fun observeAll(): Flow<List<AccountWithCards>>

    /** One account with its cards, as it changes; null once it is gone. */
    @Transaction
    @Query("SELECT * FROM accounts WHERE id = :id")
    fun observe(id: Long): Flow<AccountWithCards?>

    /**
     * Every account, archived ones too, read once. The ledger rules see them all, archived ones
     * marked, so an archived account's rows keep it as their account and count nowhere until you
     * restore it (decision 26).
     */
    @Transaction
    @Query("SELECT * FROM accounts ORDER BY id")
    suspend fun all(): List<AccountWithCards>

    /** Adds an account and returns its new id. Prefer [insertWithCards]. */
    @Insert
    suspend fun insert(account: AccountEntity): Long

    /** Saves changes to an account, matched by its id. */
    @Update
    suspend fun update(account: AccountEntity)

    /** Adds debit cards to accounts. */
    @Insert
    suspend fun insertCards(cards: List<AccountCardEntity>)

    /** Removes every debit card of one account. */
    @Query("DELETE FROM account_cards WHERE account_id = :accountId")
    suspend fun deleteCards(accountId: Long)

    /** Archives an account, or brings it back. Archived accounts keep their transactions. */
    @Query("UPDATE accounts SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean)

    /** Adds an account and its debit cards together: both are saved, or neither. */
    @Transaction
    suspend fun insertWithCards(account: AccountEntity, cardDigits: List<String>): Long {
        val id = insert(account)
        insertCards(cardDigits.distinct().map { AccountCardEntity(accountId = id, digits = it) })
        return id
    }

    /** Saves changes to an account and replaces its debit cards, all in one transaction. */
    @Transaction
    suspend fun updateWithCards(account: AccountEntity, cardDigits: List<String>) {
        update(account)
        deleteCards(account.id)
        insertCards(cardDigits.distinct().map { AccountCardEntity(accountId = account.id, digits = it) })
    }
}
