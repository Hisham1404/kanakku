package io.github.hisham1404.kanakku.parser

/**
 * Turns amounts written in bank SMS into whole paise (100 paise = 1 rupee).
 *
 * Kanakku never stores money as Float or Double, because binary fractions cannot hold
 * values like 0.10 exactly. Paise in a Long are exact.
 */
object Amounts {
    /**
     * A regex fragment for a written number: 1,25,000.50 or 9999 or 99.9 or .99.
     * ICICI writes "Rs .99" for 99 paise, so the leading digit is optional. The number may
     * end a sentence ("Bal Rs. 9,999.99.To dispute"), but may not run into more digits.
     */
    const val NUMBER = """(?:\d[\d,]*(?:\.\d{1,2})?|\.\d{1,2})(?!\d)(?!\.\d)"""

    /** A regex fragment for a currency marker: Rs, Rs., INR or ₹. */
    const val CURRENCY = """(?:Rs\.?|INR|₹)"""

    /** The largest amount Kanakku accepts, ₹1,000 crore, to catch misreads such as a phone number. */
    private const val MAX_RUPEES = 10_000_000_000L

    private val SHAPE = parserRegex("""\d*(?:\.\d{1,2})?""")

    /**
     * "1,25,000.50" -> 12500050, "99.9" -> 9990, ".99" -> 99, "9,999" -> 999900.
     * Returns null for anything that is not a plain amount.
     */
    fun toPaise(written: String): Long? {
        val text = written.trim().replace(",", "")
        if (text.isEmpty() || text == "." || !SHAPE.matches(text)) return null
        val rupeesPart = text.substringBefore('.')
        val paisePart = if ('.' in text) text.substringAfter('.') else ""
        val rupees = if (rupeesPart.isEmpty()) 0L else rupeesPart.toLongOrNull() ?: return null
        if (rupees > MAX_RUPEES) return null
        val paise = when (paisePart.length) {
            0 -> 0L
            1 -> paisePart.toLong() * 10
            else -> paisePart.toLong()
        }
        return rupees * 100 + paise
    }

    /** The same as [toPaise], but for amounts that must be there. Fails loudly if a template captured junk. */
    fun paise(written: String): Long =
        requireNotNull(toPaise(written)) { "Not an amount: '$written'" }
}
