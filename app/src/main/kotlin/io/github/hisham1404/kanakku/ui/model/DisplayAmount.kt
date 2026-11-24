package io.github.hisham1404.kanakku.ui.model

// UI state types are plain Kotlin: no Android, Compose or Room types. The database will fill
// them later, in place of today's invented example data.

/** How a rupee amount reads in a list (design kit, section 5). */
enum class AmountKind {
    /** Money out, counted as spend: no sign, in ink. */
    Out,

    /** Money in (income or a refund): "+" before the ₹, in ink. Never green. */
    In,

    /** Not spend (a self-transfer, card bill or investment): muted, in ink-2 at weight 500. */
    NotSpend,
}

/**
 * An amount on the right of a row. Components take these, never preformatted strings, so the
 * hide-amounts switch and the one money formatter apply everywhere.
 *
 * A sealed interface is a closed set of cases, like a TypeScript union: a `when` over it must
 * handle every case, and the compiler checks that.
 */
sealed interface DisplayAmount {
    /** An amount in rupees, as a Long count of paise. */
    data class Rupees(val paise: Long, val kind: AmountKind = AmountKind.Out) : DisplayAmount

    /**
     * An amount the SMS gave only in another currency ("USD 15.00"), so it has no rupee value
     * yet and counts nowhere. Rows show it muted, with "not in ₹ yet" under it.
     *
     * @property minorUnits hundredths of the currency (cents for USD).
     */
    data class Foreign(val currencyCode: String, val minorUnits: Long) : DisplayAmount
}
