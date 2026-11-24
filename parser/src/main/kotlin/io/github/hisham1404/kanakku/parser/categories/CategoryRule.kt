package io.github.hisham1404.kanakku.parser.categories

import io.github.hisham1404.kanakku.parser.ledger.squashed
import java.time.Instant

/** Which text of a payment a [CategoryRule] reads. */
enum class RuleField {
    /**
     * The cleaned merchant key, such as RIVERSIDE CAFE. Spaces and punctuation are ignored on both
     * sides, and the pattern loses what a key never holds: digits and letters outside A to Z.
     */
    MERCHANT_KEY,

    /** The counterparty exactly as the SMS wrote it, such as "UPI/DR/.../RIVERSIDE CAFE/...". */
    COUNTERPARTY,

    /** The payee's UPI ID, such as riversidecafe@okexample. */
    VPA,

    /** Any of the three. */
    ANY,
}

/** How a rule's pattern must appear in the text it reads. Capitals and small letters count as the same. */
enum class RuleMatch { CONTAINS, EQUALS, STARTS_WITH }

/**
 * A rule you wrote, such as "contains IRCTC means Travel": layer 1 of the categoriser, which always
 * decides when a rule matches.
 *
 * @property id the rule's row id in the app's database.
 * @property pattern the text to look for, as you typed it.
 * @property categoryKey the category the rule gives, such as "travel".
 * @property priority rules with a higher priority are tried first.
 * @property createdAt when you made the rule. Between rules of equal priority the older one is tried first.
 */
data class CategoryRule(
    val id: Long,
    val field: RuleField,
    val match: RuleMatch,
    val pattern: String,
    val categoryKey: String,
    val priority: Int = 0,
    val createdAt: Instant,
) {
    /**
     * True when this rule matches a payee: [merchant] as [cleanMerchant] made it, and the raw
     * [counterparty]. A blank pattern never matches, so an empty rule cannot catch every payment.
     */
    fun matches(merchant: CleanMerchant, counterparty: String?): Boolean {
        val wanted = pattern.trim()
        if (wanted.isEmpty()) return false
        val keyMatches = merchantKeyMatches(merchant.key, wanted)
        val counterpartyMatches = textMatches(counterparty, wanted)
        val vpaMatches = textMatches(merchant.upiId, wanted)
        return when (field) {
            RuleField.MERCHANT_KEY -> keyMatches
            RuleField.COUNTERPARTY -> counterpartyMatches
            RuleField.VPA -> vpaMatches
            RuleField.ANY -> keyMatches || counterpartyMatches || vpaMatches
        }
    }

    /** The rule in plain words for the reason shown with a category: "contains RIVERSIDE", "UPI ID starts with rohan". */
    fun describe(): String {
        val what = when (field) {
            RuleField.MERCHANT_KEY -> "merchant "
            RuleField.COUNTERPARTY -> "payee "
            RuleField.VPA -> "UPI ID "
            RuleField.ANY -> ""
        }
        val how = when (match) {
            RuleMatch.CONTAINS -> "contains"
            RuleMatch.EQUALS -> "is"
            RuleMatch.STARTS_WITH -> "starts with"
        }
        return "$what$how ${pattern.trim()}"
    }

    /**
     * The merchant key against the pattern, both without spaces or punctuation, so "Riverside Cafe"
     * finds RIVERSIDECAFE. The pattern is read by the key's own word rules ([keyLetters]): a key holds
     * only A to Z, so "Mango 24x7" looks for MANGO, which the key of "MANGO 24X7 MART" holds.
     */
    private fun merchantKeyMatches(key: String?, wanted: String): Boolean {
        val text = squashed(key) ?: return false
        val needle = keyLetters(wanted)
        if (needle.isEmpty()) return false
        return compare(text, needle)
    }

    /** A raw text against the pattern, ignoring case. */
    private fun textMatches(text: String?, wanted: String): Boolean = text != null && compare(text.trim(), wanted)

    private fun compare(text: String, needle: String): Boolean = when (match) {
        RuleMatch.CONTAINS -> text.contains(needle, ignoreCase = true)
        RuleMatch.EQUALS -> text.equals(needle, ignoreCase = true)
        RuleMatch.STARTS_WITH -> text.startsWith(needle, ignoreCase = true)
    }
}

/**
 * [rules] in the order the categoriser tries them: the highest priority first, then the oldest,
 * then the smallest id, so the order never depends on how the app happened to list them.
 */
fun inRuleOrder(rules: List<CategoryRule>): List<CategoryRule> =
    rules.sortedWith(compareByDescending<CategoryRule> { it.priority }.thenBy { it.createdAt }.thenBy { it.id })
