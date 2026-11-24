package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.CategoryDao
import io.github.hisham1404.kanakku.data.db.CategoryEntity
import io.github.hisham1404.kanakku.data.db.MerchantMemoryDao
import io.github.hisham1404.kanakku.data.db.MerchantMemoryEntity
import io.github.hisham1404.kanakku.data.db.RuleDao
import io.github.hisham1404.kanakku.data.db.RuleEntity
import io.github.hisham1404.kanakku.parser.categories.CleanMerchant
import io.github.hisham1404.kanakku.parser.categories.MemoryKey
import io.github.hisham1404.kanakku.parser.categories.RuleField
import io.github.hisham1404.kanakku.parser.categories.RuleMatch
import io.github.hisham1404.kanakku.parser.categories.rememberLabel
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * Categories, your rules and correction memory: what the categoriser reads and the screens edit
 * (decision 13).
 *
 * @param now the clock for when a rule or label was saved, in epoch milliseconds.
 */
class CategoryRepository(
    private val categories: CategoryDao,
    private val rules: RuleDao,
    private val memory: MerchantMemoryDao,
    private val now: () -> Long = System::currentTimeMillis,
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

    /** Adds a rule and returns its id. */
    suspend fun addRule(rule: RuleEntity): Long = rules.insert(rule)

    /** Saves changes to a rule. */
    suspend fun updateRule(rule: RuleEntity) = rules.update(rule)

    /** Deletes a rule. */
    suspend fun deleteRule(id: Long) = rules.delete(id)

    /**
     * Remembers that you filed [merchant] under [categoryKey] on [today]: the categoriser's memory
     * learns it under the payee's UPI ID and merchant key, as the parser's [rememberLabel] says.
     * Without [always], a label that differs from the one before marks the payee as labelled two
     * ways, so it is only a suggestion until you choose "Always". With [always] ("Always put X in
     * Y") the label wins outright and a rule is saved too, for the UPI ID of a person or else the
     * merchant key. A rule for the same payee is updated rather than added twice. A payee with no
     * UPI ID and no merchant key teaches nothing.
     */
    suspend fun learn(merchant: CleanMerchant, categoryKey: String, always: Boolean, today: LocalDate) {
        val time = now()
        for (key in MemoryKey.forMerchant(merchant)) {
            val current = memory.get(key.type, key.normalised)?.toEntry()
            val entry = rememberLabel(current, key, categoryKey, today, applyToAll = always, fromPerson = merchant.isPerson)
            memory.upsert(MerchantMemoryEntity.of(entry, time))
        }
        if (always) saveRule(merchant, categoryKey, time)
    }

    /** Saves the rule "this payee goes to [categoryKey]", if the payee has something a rule can match. */
    private suspend fun saveRule(merchant: CleanMerchant, categoryKey: String, time: Long) {
        val rule = ruleFor(merchant, categoryKey, time) ?: return
        val existing = rules.find(rule.field, rule.match, rule.pattern)
        if (existing == null) {
            rules.insert(rule)
        } else if (existing.categoryKey != categoryKey || !existing.enabled) {
            rules.update(existing.copy(categoryKey = categoryKey, enabled = true))
        }
    }

    /**
     * The surest rule for [merchant]: its UPI ID for a person, whose name others can share, and
     * otherwise its merchant key, which card payments carry too, or its UPI ID. Only a rule that
     * matches the payee it was made from is used, so a key the rule's own reading would change
     * falls back to the UPI ID.
     */
    private fun ruleFor(merchant: CleanMerchant, categoryKey: String, time: Long): RuleEntity? {
        fun rule(field: RuleField, pattern: String?) = pattern?.let {
            RuleEntity(field = field, match = RuleMatch.EQUALS, pattern = it, categoryKey = categoryKey, createdAt = time)
        }
        val byUpiId = rule(RuleField.VPA, merchant.upiId)
        val byKey = rule(RuleField.MERCHANT_KEY, merchant.key)
        val candidates = if (merchant.isPerson) listOf(byUpiId, byKey) else listOf(byKey, byUpiId)
        return candidates.filterNotNull().firstOrNull { it.toRule().matches(merchant, counterparty = null) }
    }
}
