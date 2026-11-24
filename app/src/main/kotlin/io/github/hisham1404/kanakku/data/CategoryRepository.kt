package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.CategoryDao
import io.github.hisham1404.kanakku.data.db.CategoryEntity
import io.github.hisham1404.kanakku.data.db.MerchantMemoryDao
import io.github.hisham1404.kanakku.data.db.MerchantMemoryEntity
import io.github.hisham1404.kanakku.data.db.RuleDao
import io.github.hisham1404.kanakku.data.db.RuleEntity
import kotlinx.coroutines.flow.Flow

/** Categories, your rules and correction memory: what the categoriser reads and the screens edit. */
class CategoryRepository(
    private val categories: CategoryDao,
    private val rules: RuleDao,
    private val memory: MerchantMemoryDao,
) {
    /** Categories that are not archived, in their sort order. */
    fun activeCategories(): Flow<List<CategoryEntity>> = categories.observeActive()

    /** Every category, archived ones last. */
    fun allCategories(): Flow<List<CategoryEntity>> = categories.observeAll()

    /** Adds the category, or replaces the one with the same key. */
    suspend fun saveCategory(category: CategoryEntity) = categories.upsert(category)

    /** Archives a category, or brings it back. */
    suspend fun setCategoryArchived(key: String, archived: Boolean) = categories.setArchived(key, archived)

    /** Every rule, in the order the categoriser runs them. */
    fun rules(): Flow<List<RuleEntity>> = rules.observeAll()

    /** The rules that are switched on, in the order the categoriser runs them. */
    suspend fun enabledRules(): List<RuleEntity> = rules.enabledRules()

    /** Adds a rule and returns its id. */
    suspend fun addRule(rule: RuleEntity): Long = rules.insert(rule)

    /** Saves changes to a rule. */
    suspend fun updateRule(rule: RuleEntity) = rules.update(rule)

    /** Deletes a rule. */
    suspend fun deleteRule(id: Long) = rules.delete(id)

    /** The category remembered for an exact merchant key or UPI ID, or null. */
    suspend fun memoryFor(key: String): MerchantMemoryEntity? = memory.get(key)

    /** Saves what to remember for one key, replacing any earlier memory. */
    suspend fun remember(entry: MerchantMemoryEntity) = memory.upsert(entry)

    /** Forgets the memory for one key. */
    suspend fun forget(key: String) = memory.delete(key)
}
