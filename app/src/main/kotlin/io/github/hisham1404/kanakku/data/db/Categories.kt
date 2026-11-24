package io.github.hisham1404.kanakku.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import androidx.room3.Upsert
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.CategoryRule
import io.github.hisham1404.kanakku.parser.categories.MemoryEntry
import io.github.hisham1404.kanakku.parser.categories.MemoryKey
import io.github.hisham1404.kanakku.parser.categories.MemoryKeyType
import io.github.hisham1404.kanakku.parser.categories.RuleField
import io.github.hisham1404.kanakku.parser.categories.RuleMatch
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

// Room entities, DAOs, Flow and suspend functions are explained at the top of Accounts.kt.

/**
 * A spending category, such as food or travel. There is one list, the parser's
 * ([Categories.DEFAULT]), and the database is filled from it each time it opens (decision 13): see
 * [categorySeed].
 *
 * @property key the parser's category key, such as "food". Transactions, rules and memory refer
 *   to it, and it never changes; rename [displayName] instead.
 * @property description what belongs in it, in a few words.
 * @property sortOrder the position in lists, smallest first.
 */
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val key: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    val description: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    val archived: Boolean = false,
)

/** The parser's categories as rows, in the parser's order. */
fun categorySeed(): List<CategoryEntity> = Categories.DEFAULT.mapIndexed { index, category ->
    CategoryEntity(key = category.key, displayName = category.name, description = category.description, sortOrder = index)
}

/**
 * Adds one category unless its key is there already, so a key added in an app update appears and
 * a category you renamed or archived stays as you left it. The database runs it for each row of
 * [categorySeed] when it opens, binding the values in this order: key, display name, description,
 * sort order, archived. It names every column, because INSERT OR IGNORE would also skip, without a
 * word, a row that leaves out a column that cannot be empty.
 */
const val CATEGORY_SEED_SQL =
    "INSERT OR IGNORE INTO categories (`key`, display_name, description, sort_order, archived) VALUES (?, ?, ?, ?, ?)"

/**
 * One of your rules: "if the merchant is RIVERSIDE CAFE, use food". Rules are the first
 * categoriser layer; [field] and [match] are the parser's enums, stored by name. "Always put X in
 * Y" on a review answer makes one (CategoryRepository.learn).
 */
@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val field: RuleField,
    val match: RuleMatch,
    val pattern: String,
    @ColumnInfo(name = "category_key") val categoryKey: String,
    val priority: Int = 0,
    val enabled: Boolean = true,
    @ColumnInfo(name = "created_at") val createdAt: Long,
) {
    /** The rule as the categoriser reads it. */
    fun toRule(): CategoryRule = CategoryRule(id, field, match, pattern, categoryKey, priority, Instant.ofEpochMilli(createdAt))

    // The pattern can be a person's name or UPI ID, so toString() leaves it out.
    override fun toString() = "RuleEntity(id=$id, field=$field, match=$match)"
}

/**
 * Correction memory, the second categoriser layer: your latest label for one UPI ID or merchant
 * key. Its primary key is the key's type and normalised form ([MemoryKey.normalised]), so two
 * spellings of one key share a row.
 *
 * @property key the normalised key, such as rohan.mehra@okexample or RIVERSIDECAFE.
 * @property givenKey the key as it was given, such as RIVERSIDE CAFE. The fuzzy layer compares
 *   payees with it.
 * @property labelledOn the day you gave the label.
 * @property conflicted true when you labelled the key two different ways without "Always", so the
 *   label is only a suggestion.
 * @property fromPerson true when the payee looked like a person: then only the exact key finds it.
 */
@Entity(tableName = "merchant_memory", primaryKeys = ["key_type", "key"])
data class MerchantMemoryEntity(
    @ColumnInfo(name = "key_type") val keyType: MemoryKeyType,
    val key: String,
    @ColumnInfo(name = "given_key") val givenKey: String,
    @ColumnInfo(name = "category_key") val categoryKey: String,
    @ColumnInfo(name = "labelled_on") val labelledOn: LocalDate,
    val conflicted: Boolean = false,
    @ColumnInfo(name = "from_person") val fromPerson: Boolean = false,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    /** The entry as the categoriser reads it. */
    fun toEntry(): MemoryEntry = MemoryEntry(MemoryKey(keyType, givenKey), categoryKey, labelledOn, conflicted, fromPerson)

    // The key can be a UPI ID or a person's name, so toString() leaves it out.
    override fun toString() = "MerchantMemoryEntity(keyType=$keyType, categoryKey=$categoryKey, conflicted=$conflicted)"

    // A companion object holds what belongs to the class rather than to one row, like a static
    // method in a JavaScript class: call it as MerchantMemoryEntity.of(...).
    companion object {
        /** The row to store for [entry], saved at [updatedAt] in epoch milliseconds. */
        fun of(entry: MemoryEntry, updatedAt: Long) = MerchantMemoryEntity(
            keyType = entry.key.type,
            key = entry.key.normalised,
            givenKey = entry.key.value,
            categoryKey = entry.categoryKey,
            labelledOn = entry.labelledOn,
            conflicted = entry.conflicted,
            fromPerson = entry.fromPerson,
            updatedAt = updatedAt,
        )
    }
}

/** Reads and writes categories. */
@Dao
interface CategoryDao {
    /** Categories that are not archived, in their sort order. */
    @Query("SELECT * FROM categories WHERE archived = 0 ORDER BY sort_order, display_name")
    fun observeActive(): Flow<List<CategoryEntity>>

    /** Every category, archived ones last. */
    @Query("SELECT * FROM categories ORDER BY archived, sort_order, display_name")
    fun observeAll(): Flow<List<CategoryEntity>>

    /** Adds the category, or replaces the one with the same key. */
    @Upsert
    suspend fun upsert(category: CategoryEntity)

    /** Archives a category, or brings it back. Transactions keep their category either way. */
    @Query("UPDATE categories SET archived = :archived WHERE `key` = :key")
    suspend fun setArchived(key: String, archived: Boolean)
}

/** Reads and writes your rules. */
@Dao
interface RuleDao {
    /** Every rule, in the order the categoriser runs them, as they change. */
    @Query("SELECT * FROM rules ORDER BY priority DESC, created_at, id")
    fun observeAll(): Flow<List<RuleEntity>>

    /** The rules the categoriser runs. It puts them in its own order. */
    @Query("SELECT * FROM rules WHERE enabled = 1 ORDER BY priority DESC, created_at, id")
    suspend fun enabledRules(): List<RuleEntity>

    /** The oldest rule that reads [field] the [match] way for [pattern], ignoring case, or null. */
    @Query("SELECT * FROM rules WHERE field = :field AND `match` = :match AND pattern = :pattern COLLATE NOCASE ORDER BY id LIMIT 1")
    suspend fun find(field: RuleField, match: RuleMatch, pattern: String): RuleEntity?

    /** Adds a rule and returns its new id. */
    @Insert
    suspend fun insert(rule: RuleEntity): Long

    /** Saves changes to a rule, matched by its id. */
    @Update
    suspend fun update(rule: RuleEntity)

    /** Deletes one rule. */
    @Query("DELETE FROM rules WHERE id = :id")
    suspend fun delete(id: Long)
}

/** Reads and writes correction memory. */
@Dao
interface MerchantMemoryDao {
    /** Your label for one key, by its type and normalised form, or null. */
    @Query("SELECT * FROM merchant_memory WHERE key_type = :keyType AND `key` = :key")
    suspend fun get(keyType: MemoryKeyType, key: String): MerchantMemoryEntity?

    /** Every label, for the categoriser. */
    @Query("SELECT * FROM merchant_memory ORDER BY labelled_on, updated_at")
    suspend fun all(): List<MerchantMemoryEntity>

    /** Saves the label for its key, replacing any earlier one. */
    @Upsert
    suspend fun upsert(memory: MerchantMemoryEntity)

    /** Forgets the label for one key. */
    @Query("DELETE FROM merchant_memory WHERE key_type = :keyType AND `key` = :key")
    suspend fun delete(keyType: MemoryKeyType, key: String)
}
