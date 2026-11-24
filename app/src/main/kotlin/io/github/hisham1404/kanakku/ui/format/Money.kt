package io.github.hisham1404.kanakku.ui.format

// Plain Kotlin with no Android or Compose imports, so it runs in fast JVM unit tests.
// Money is always a Long count of paise (CLAUDE.md rule 2), never a Float or Double.

/** The rupee sign. */
const val RUPEE = "₹"

/** A real minus sign (U+2212), never a hyphen: "−₹1,299 spent". */
const val MINUS = "−"

/** What a hidden amount shows in place of its digits (design kit, section 5). */
const val HIDDEN_DIGITS = "••••"

/** The Home hero's longer hidden form. */
const val HIDDEN_HERO_DIGITS = "••••••"

// A data class is a plain value holder: Kotlin writes equals, hashCode and toString for it.
/**
 * One rupee amount, split into the pieces the design styles differently: the paise are lighter
 * and grey, and the ₹ in a row is small and raised.
 *
 * @property sign "" for money out, "+" for money in, or [MINUS] for a negative total.
 * @property rupees the whole rupees with Indian grouping ("1,85,000"), or [HIDDEN_DIGITS].
 * @property paise ".50", or "" when the paise are zero, dropped, or hidden.
 */
data class MoneyText(
    val sign: String,
    val rupees: String,
    val paise: String,
) {
    /**
     * The whole amount as one string, with a full-size ₹: "₹1,385.50", "+₹1,85,000",
     * "−₹1,299". Use it in running text and for screen readers.
     */
    val text: String get() = sign + RUPEE + rupees + paise
}

/**
 * Formats an amount of [paise] the Kanakku way (design kit, section 5). This is the one money
 * formatter: every rupee amount on screen goes through it.
 *
 * - Indian grouping: ₹1,23,456.78 and ₹1,85,000.
 * - Paise only when they are not zero: ₹1,385.50 but ₹43,842.
 * - [wholeRupees] drops the paise without rounding (the hero shows ₹43,842.60 as ₹43,842).
 * - Money out has no sign. [plus] puts "+" before money that came in (income, refunds).
 *   A negative amount, such as a day whose refunds beat its spend, gets a real minus sign.
 *   A zero shows no sign at all.
 * - [hidden] replaces the digits with "••••" and drops the paise; the sign stays.
 */
fun formatMoney(
    paise: Long,
    plus: Boolean = false,
    wholeRupees: Boolean = false,
    hidden: Boolean = false,
): MoneyText {
    // Work on the digits as text. That also handles Long.MIN_VALUE, which has no positive twin.
    val digits = paise.toString().removePrefix("-").padStart(3, '0')
    val rupees = groupIndian(digits.dropLast(2))
    val paiseDigits = digits.takeLast(2)
    val paisePart = if (wholeRupees || paiseDigits == "00") "" else ".$paiseDigits"

    val showsZero = rupees == "0" && paisePart.isEmpty()
    val sign = when {
        showsZero -> ""
        paise < 0 -> MINUS
        plus -> "+"
        else -> ""
    }
    return if (hidden) {
        MoneyText(sign = sign, rupees = HIDDEN_DIGITS, paise = "")
    } else {
        MoneyText(sign = sign, rupees = rupees, paise = paisePart)
    }
}

/**
 * Formats an amount that an SMS gave only in another currency, so it has no rupee value yet:
 * "USD 15.00". It always shows two decimals, because the decimals are what the SMS said.
 * [hidden] gives "USD ••••".
 *
 * @param minorUnits the amount in the currency's hundredths (cents for USD).
 */
fun formatForeign(currencyCode: String, minorUnits: Long, hidden: Boolean = false): String {
    if (hidden) return "$currencyCode $HIDDEN_DIGITS"
    val digits = minorUnits.toString().removePrefix("-").padStart(3, '0')
    val sign = if (minorUnits < 0) MINUS else ""
    return "$currencyCode $sign${groupIndian(digits.dropLast(2))}.${digits.takeLast(2)}"
}

/**
 * Groups a string of digits the Indian way: the last three together, then pairs.
 * "1234567" becomes "12,34,567"; "200000" becomes "2,00,000" (two lakh).
 */
fun groupIndian(digits: String): String {
    if (digits.length <= 3) return digits
    val groups = ArrayDeque<String>()
    groups.addFirst(digits.takeLast(3))
    var rest = digits.dropLast(3)
    while (rest.length > 2) {
        groups.addFirst(rest.takeLast(2))
        rest = rest.dropLast(2)
    }
    if (rest.isNotEmpty()) groups.addFirst(rest)
    return groups.joinToString(",")
}
