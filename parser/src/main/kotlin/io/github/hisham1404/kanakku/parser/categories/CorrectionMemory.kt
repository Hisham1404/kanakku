package io.github.hisham1404.kanakku.parser.categories

import java.time.LocalDate

/** What a label in the correction memory is remembered by. */
enum class MemoryKeyType {
    /** The payee's UPI ID, such as rohan.mehra@okexample. The surest key, so it is looked up first. */
    VPA,

    /** The payee's merchant key, such as RIVERSIDE CAFE (see [merchantKey]). */
    MERCHANT_KEY,
}

/**
 * The key a label is remembered by: a UPI ID or a merchant key.
 *
 * @property value the UPI ID or merchant key as it was given. Two keys are the same key when their
 *   [type] and [normalised] forms are equal.
 */
data class MemoryKey(val type: MemoryKeyType, val value: String) {
    /**
     * The form keys are compared in. A UPI ID is trimmed and in lower case. A merchant key keeps only
     * its letters and digits, in capitals, so RIVERSIDECAFE (from a UPI ID) and RIVERSIDE CAFE (from a
     * name) are the same key. Empty for a blank value, which never matches anything.
     */
    val normalised: String = when (type) {
        MemoryKeyType.VPA -> value.trim().lowercase()
        MemoryKeyType.MERCHANT_KEY -> value.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
    }

    // A companion object holds what belongs to the class rather than to one key, like a static
    // method in a JavaScript class: call it as MemoryKey.forMerchant(...).
    companion object {
        /**
         * The keys [merchant] can be remembered by, in the order the categoriser looks them up: the
         * UPI ID first, then the merchant key. A payee with neither gives an empty list. When you label
         * a payment, the app remembers your label under each of these keys.
         */
        fun forMerchant(merchant: CleanMerchant): List<MemoryKey> = listOfNotNull(
            merchant.upiId?.let { MemoryKey(MemoryKeyType.VPA, it) },
            merchant.key?.let { MemoryKey(MemoryKeyType.MERCHANT_KEY, it) },
        )
    }
}

/**
 * Your latest label for one key, as the app stores it in its memory table.
 *
 * @property categoryKey the category you chose, such as "food".
 * @property labelledOn the day you gave this label.
 * @property conflicted true when you labelled this key two different ways without choosing "apply to
 *   all". The categoriser then only suggests your latest label and sends the payment for review.
 * @property fromPerson true when the payee you labelled looked like a person
 *   ([CleanMerchant.isPerson]). The app sets it when it stores the label. Such a label is found only
 *   by its exact key, never by the fuzzy layer: a shop whose name holds a person's name is someone else.
 */
data class MemoryEntry(
    val key: MemoryKey,
    val categoryKey: String,
    val labelledOn: LocalDate,
    val conflicted: Boolean = false,
    val fromPerson: Boolean = false,
)

/**
 * Layer 2 of the categoriser: the labels you gave payees before, looked up by exact UPI ID first and
 * then by exact merchant key (see [MemoryKey.normalised] for what counts as exact).
 *
 * The app keeps one entry per key and updates it with [rememberLabel]. When [entries] holds more than
 * one for the same key anyway, the latest [MemoryEntry.labelledOn] wins, and on the same day the entry
 * listed later.
 */
class CorrectionMemory(entries: List<MemoryEntry>) {
    // `to` makes a Pair, used here as a two-part map key: (type, normalised value).
    private val byKey: Map<Pair<MemoryKeyType, String>, MemoryEntry> = buildMap {
        for (entry in entries) {
            val normalised = entry.key.normalised
            if (normalised.isEmpty()) continue
            val id = entry.key.type to normalised
            val stored = get(id)
            if (stored == null || !entry.labelledOn.isBefore(stored.labelledOn)) put(id, entry)
        }
    }

    /** Every merchant-key entry, in the order they were first listed. The fuzzy layer compares payees with these too. */
    val merchantEntries: List<MemoryEntry> = byKey.values.filter { it.key.type == MemoryKeyType.MERCHANT_KEY }

    /** The entry for [key], or null when you never labelled it. */
    fun current(key: MemoryKey): MemoryEntry? = key.normalised.takeIf { it.isNotEmpty() }?.let { byKey[key.type to it] }

    /** The entry for this UPI ID, or null. */
    fun forVpa(upiId: String?): MemoryEntry? = upiId?.let { current(MemoryKey(MemoryKeyType.VPA, it)) }

    /** The entry for this merchant key, or null. */
    fun forMerchantKey(merchantKey: String?): MemoryEntry? = merchantKey?.let { current(MemoryKey(MemoryKeyType.MERCHANT_KEY, it)) }

    companion object {
        /** A memory with no labels yet. */
        val EMPTY: CorrectionMemory = CorrectionMemory(emptyList())
    }
}

/**
 * The entry to store after you label a payee [categoryKey] on the day [on]: the memory's update rule,
 * kept pure so the app only saves what it returns.
 *
 * - The new label always becomes the current one: the latest label wins.
 * - With [applyToAll], when you chose to relabel every payment from this payee, the key is no longer
 *   conflicted.
 * - Without it, a label that differs from [current] marks the key conflicted: you have labelled it two
 *   ways, so the categoriser only suggests your latest label until you choose "apply to all". The same
 *   label again keeps the flag as it was.
 *
 * @param current the entry stored for [key] now, or null for a first label. It must belong to [key].
 * @param fromPerson true when the payee looked like a person ([CleanMerchant.isPerson]); see
 *   [MemoryEntry.fromPerson].
 */
fun rememberLabel(
    current: MemoryEntry?,
    key: MemoryKey,
    categoryKey: String,
    on: LocalDate,
    applyToAll: Boolean,
    fromPerson: Boolean = false,
): MemoryEntry {
    require(current == null || (current.key.type == key.type && current.key.normalised == key.normalised)) {
        "The current entry belongs to a different key"
    }
    val conflicted = when {
        applyToAll -> false
        current == null -> false
        current.categoryKey != categoryKey -> true
        else -> current.conflicted
    }
    return MemoryEntry(key, categoryKey, on, conflicted, fromPerson)
}
