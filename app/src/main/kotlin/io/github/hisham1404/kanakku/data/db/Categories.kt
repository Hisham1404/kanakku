package io.github.hisham1404.kanakku.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

// Room entities, DAOs, Flow and suspend functions are explained at the top of Accounts.kt.

/**
 * A spending category, such as food or travel.
 *
 * @property key a stable id that transactions, rules and memory refer to. It never changes; rename
 *   [displayName] instead.
 * @property glyph a short symbol the screens show beside the name, such as an emoji.
 * @property sortOrder the position in lists, smallest first.
 */
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val key: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    val glyph: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    val archived: Boolean = false,
)

/** What a rule looks at. */
enum class RuleField {
    /** The cleaned merchant name. */
    MERCHANT,

    /** The merchant or person as the SMS wrote it. */
    COUNTERPARTY,

    /** The UPI ID. */
    VPA,
}

/** How a rule's pattern is compared, ignoring case. */
enum class RuleMatch { EXACT, CONTAINS, STARTS_WITH }

/**
 * One of your rules: "if the merchant contains SWIGGY, use food". Rules are the first categoriser
 * layer. They run highest [priority] first, and among equals the oldest first.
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
    // The pattern can be a person's name or UPI ID, so toString() leaves it out.
    override fun toString() = "RuleEntity(id=$id, field=$field, match=$match)"
}

/**
 * Correction memory, the second categoriser layer: the category you last gave one exact merchant
 * key or UPI ID.
 *
 * @property conflicted true when you have given this key different categories, so memory alone
 *   should not decide it.
 */
@Entity(tableName = "merchant_memory")
data class MerchantMemoryEntity(
    @PrimaryKey val key: String,
    @ColumnInfo(name = "category_key") val categoryKey: String,
    val conflicted: Boolean = false,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    // The key can be a UPI ID, so toString() leaves it out.
    override fun toString() = "MerchantMemoryEntity(categoryKey=$categoryKey, conflicted=$conflicted)"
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

    /** Adds or replaces several categories at once, for example a starting set. */
    @Upsert
    suspend fun upsertAll(categories: List<CategoryEntity>)

    /** Archives a category, or brings it back. Transactions keep their category either way. */
    @Query("UPDATE categories SET archived = :archived WHERE `key` = :key")
    suspend fun setArchived(key: String, archived: Boolean)
}

/** Reads and writes your rules. */
@Dao
interface RuleDao {
    /** Every rule, in the order the categoriser runs them, as they change. */
    @Query("SELECT * FROM rules ORDER BY priority DESC, id")
    fun observeAll(): Flow<List<RuleEntity>>

    /** The rules the categoriser runs, in the order it runs them. */
    @Query("SELECT * FROM rules WHERE enabled = 1 ORDER BY priority DESC, id")
    suspend fun enabledRules(): List<RuleEntity>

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
    /** The memory for one exact merchant key or UPI ID, or null. */
    @Query("SELECT * FROM merchant_memory WHERE `key` = :key")
    suspend fun get(key: String): MerchantMemoryEntity?

    /** Saves the memory for its key, replacing any earlier one. */
    @Upsert
    suspend fun upsert(memory: MerchantMemoryEntity)

    /** Forgets the memory for one key. */
    @Query("DELETE FROM merchant_memory WHERE `key` = :key")
    suspend fun delete(key: String)
}
