package io.github.hisham1404.kanakku.parser.categories

import io.github.hisham1404.kanakku.parser.ledger.squashed
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One well-known merchant in the dictionary.
 *
 * @property name the name shown to you, such as "Swiggy".
 * @property category the key of its category, such as "food" (see [Categories]).
 * @property aliases other ways statements and SMS write it: spellings, legal names and the part of
 *   a UPI ID before the "@", such as "SWIGGY LIMITED" or "BUNDL TECHNOLOGIES".
 */
data class KnownMerchant(
    val name: String,
    val category: String,
    val aliases: List<String> = emptyList(),
)

/** One name the dictionary knows a merchant by: its [KnownMerchant.name] or one alias, cleaned by [merchantKey]. */
data class DictionaryKey(val key: String, val merchant: KnownMerchant)

/**
 * The merchant dictionary: layer 3 of the categoriser, and the names its fuzzy layer compares
 * with. Build one from a list, as the tests do, or load the bundled one with [bundled].
 *
 * Every name and alias is cleaned with [merchantKey], exactly like a payee, and matched ignoring
 * spaces, so "BIG BASKET", "BigBasket Ltd" and "bigbasket" all find BigBasket. If two merchants
 * share a key, the one listed first wins; the bundled dictionary's test makes sure none do.
 */
class MerchantDictionary(val merchants: List<KnownMerchant>) {
    /** Every key, in the order the merchants are listed, each merchant's name first and then its aliases. */
    val keys: List<DictionaryKey> = merchants.flatMap { merchant ->
        (listOf(merchant.name) + merchant.aliases).mapNotNull(::merchantKey).distinct().map { DictionaryKey(it, merchant) }
    }

    // Each key without its spaces, paired with its merchant. distinctBy keeps the first pair for each
    // key, so the merchant listed first keeps a shared key.
    private val bySpacelessKey: Map<String, KnownMerchant> = keys
        .mapNotNull { entry -> squashed(entry.key)?.let { spaceless -> spaceless to entry.merchant } }
        .distinctBy { it.first }
        .toMap()

    /** The merchant known by [merchantKey], ignoring spaces, or null when none is. */
    fun find(merchantKey: String?): KnownMerchant? = squashed(merchantKey)?.let { bySpacelessKey[it] }

    /**
     * The merchant whose name or alias [merchantKey] is the start of, cut inside a word, as SBI cuts
     * UPI payees to 16 characters: NIMBUS CLOUD SYS for NIMBUS CLOUD SYSTEMS. The key needs two or
     * more words. All but its last must be the first words of a dictionary key, and its last, of 3
     * letters or more, the start of that key's next word and shorter than it. A whole last word never
     * counts, so a person called ROHAN MEHRA is not found as a shop called ROHAN MEHRA JEWELLERS.
     * Null when no key fits, or when keys of two different merchants do.
     */
    fun findCutShort(merchantKey: String?): KnownMerchant? {
        val words = merchantKey?.split(' ')?.filter { it.isNotEmpty() } ?: return null
        if (words.size < 2 || words.last().length < 3) return null
        val fits = keys.filter { isCutFrom(words, it.key.split(' ')) }.map { it.merchant }.distinct()
        return fits.singleOrNull()
    }

    // A companion object holds what belongs to the class rather than to one dictionary, like a
    // static method in a JavaScript class: call it as MerchantDictionary.bundled().
    companion object {
        private const val RESOURCE = "/merchants.json"

        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Reads a dictionary written in the bundled file's shape:
         * {"merchants": [{"name": "...", "category": "...", "aliases": ["..."]}]}. Other fields,
         * such as "version" and "note", are ignored.
         */
        fun parse(text: String): MerchantDictionary {
            val file = json.decodeFromString(DictionaryFile.serializer(), text)
            return MerchantDictionary(file.merchants.map { KnownMerchant(it.name, it.category, it.aliases) })
        }

        /**
         * The dictionary bundled with the parser: parser/src/main/resources/merchants.json, about
         * 240 well-known Indian merchants and billers. Reading it takes a moment, so load it once and
         * keep it.
         */
        fun bundled(): MerchantDictionary {
            val stream = MerchantDictionary::class.java.getResourceAsStream(RESOURCE)
                ?: error("$RESOURCE is missing from the parser's resources")
            // `use` closes the stream afterwards, even if reading fails, like try-with-resources.
            return parse(stream.use { it.readBytes().toString(Charsets.UTF_8) })
        }
    }
}

/** True when [cut] is the first words of [whole], with its last word cut inside the matching word of [whole]. */
private fun isCutFrom(cut: List<String>, whole: List<String>): Boolean {
    if (cut.size > whole.size) return false
    val last = cut.lastIndex
    // `until` leaves out its end: these are the indexes before the last word.
    val sameStart = (0 until last).all { cut[it] == whole[it] }
    return sameStart && whole[last].length > cut[last].length && whole[last].startsWith(cut[last])
}

// The shapes of the JSON file. `@Serializable` lets kotlinx-serialization fill them from JSON, much
// as JSON.parse fills an object. They stay private, so the app sees only KnownMerchant.

@Serializable
private class DictionaryFile(val merchants: List<MerchantJson>)

@Serializable
private class MerchantJson(val name: String, val category: String, val aliases: List<String> = emptyList())
