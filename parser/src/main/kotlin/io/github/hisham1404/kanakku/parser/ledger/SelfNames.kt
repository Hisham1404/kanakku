package io.github.hisham1404.kanakku.parser.ledger

/** How a counterparty compared with your own names. */
internal enum class NameMatch {
    /** Not one of your names. */
    NONE,

    /** The same words as one of your names, in any order: "MEHRA ROHAN" and "Rohan Mehra". */
    SAME,

    /** One of your names with a word cut to its initial: "R MEHRA" and "ROHAN MEHRA". */
    INITIALS,
}

/**
 * Compares a counterparty with your own names (the self-name aliases in settings), for rule f of
 * [resolveKind] and for transfer evidence in [findPair].
 *
 * Both names are normalised first: capitals, punctuation turned into spaces, titles (MR, MRS, MS,
 * MISS, DR, SHRI, SMT) dropped, and extra spaces squeezed. "Mr. Rohan  Mehra" becomes the words
 * ROHAN and MEHRA. Each name needs at least two words, because one word such as ROHAN could be
 * anyone.
 *
 * A counterparty can be a whole bank narration, such as SBI's "MMT/IMPS/604512398803/RENT/ROHAN
 * MEHRA" or "NEFT*EXMP0004512*EXMPN26325123456*ROHAN MEHRA". So it is also read part by part,
 * split at each "/" and "*", and payment codes (UPI, NEFT, IMPS, MMT, ICICI's INF and BIL, SBI's
 * BY and so on) and words with digits are left out, as no one's name has them (see [nameWords]).
 */
internal object SelfNames {
    private val TITLES = setOf("MR", "MRS", "MS", "MISS", "DR", "SHRI", "SMT")

    /** Where the remark sits among the parts of a narration that has one (see [withoutRemark]). */
    private const val REMARK_PART = 3

    /**
     * Payment codes and joining words that narrations put around a name, as in ICICI's
     * "BIL*INFT*AB12" or SBI's "BY RTGS ...". DR and CR mean debit and credit. The categoriser
     * keeps a similar list, MerchantWords.LEADING_NOISE.
     */
    private val PAYMENT_CODES = setOf(
        "UPI", "NEFT", "IMPS", "RTGS", "MMT", "NACH", "ACH", "ECS", "NFS", "INF", "INFT", "BIL", "VSI", "TRF",
        "TRANSFER", "BY", "TO", "FROM", "DR", "CR", "DRC", "ONRF",
    )

    /** The words of [name] in capitals, without punctuation or titles. */
    fun normalise(name: String?): List<String> = words(name).filter { it !in TITLES }

    /**
     * The words of [text] that can be part of a person's name: [normalise] without payment codes
     * or words with a digit in them, such as references and masked accounts.
     * "NEFT*EXMP0004512*ROHAN MEHRA" gives [ROHAN, MEHRA].
     */
    fun nameWords(text: String?): List<String> =
        normalise(text).filter { word -> word !in PAYMENT_CODES && word.none { it in '0'..'9' } }

    /**
     * The best match of a row's other side against [aliases]: its [counterparty] as written, the
     * same without the handle of any UPI ID in it, and the part of its [vpa] before the "@". So
     * "rohan.mehra@okexample" counts as the name ROHAN MEHRA; read whole, its handle would be a
     * third word. [NameMatch.SAME] beats [NameMatch.INITIALS].
     */
    fun matchParty(counterparty: String?, vpa: String?, aliases: List<String>): NameMatch {
        val found = listOf(counterparty, withoutUpiHandles(counterparty), vpa?.substringBefore('@')).map { match(it, aliases) }
        return when {
            NameMatch.SAME in found -> NameMatch.SAME
            NameMatch.INITIALS in found -> NameMatch.INITIALS
            else -> NameMatch.NONE
        }
    }

    /**
     * True when [text] names someone: once the remark of a narration is left out (see
     * [withoutRemark]), at least one of its words can be part of a name ([nameWords]). One word is
     * enough, such as a shop's MANGOMART or the payer KAVYA in "NEFT*EXMP0004512*KAVYA*". Payment
     * codes and numbers alone name no one, as in "BIL*INFT*AB12" or "MMT/IMPS/604512398795", and
     * neither does a remark, such as the "House Rent" of "INF*INFT*604512398803*House Rent*".
     */
    fun namesSomeone(text: String?): Boolean = nameWords(withoutRemark(text)).isNotEmpty()

    /**
     * [text] without the remark of a narration: the part right after the reference in ICICI's
     * "INF*INFT*<reference>*<remark>*" and "MMT*IMPS*<reference>*<remark>*", and in SBI's
     * "MMT/IMPS/<reference>/<remark>/<name>". It is whatever the payer typed, such as "Rent", "Self"
     * or "House Rent", and says why the money moved, not who sent it. The name after it stays. Any
     * other text comes back as it is.
     *
     * One known case is left as it is: in SBI's four-part "MMT/IMPS/<reference>/<x>", x is always
     * read as the remark, because a two-word remark such as HOUSE RENT and a two-word name look
     * alike. So a payment from someone else written this way is not ruled out as a transfer; with
     * nothing else linking the two sides, such a pair is WEAK and goes to review.
     */
    private fun withoutRemark(text: String?): String? {
        val narration = text?.trim() ?: return null
        val separator = when {
            narration.startsWith("INF*INFT*", ignoreCase = true) -> "*"
            narration.startsWith("MMT*IMPS*", ignoreCase = true) -> "*"
            narration.startsWith("MMT/IMPS/", ignoreCase = true) -> "/"
            else -> return text
        }
        // The parts are the two payment codes, the reference and then the remark, at index 3.
        // `_` stands for the part itself, which this check does not need.
        return narration.split(separator).filterIndexed { index, _ -> index != REMARK_PART }.joinToString(separator)
    }

    /** The best match of [name] against [aliases]: [NameMatch.SAME] beats [NameMatch.INITIALS]. */
    fun match(name: String?, aliases: List<String>): NameMatch {
        val parts = nameParts(name)
        var best = NameMatch.NONE
        for (alias in aliases) {
            val aliasWords = normalise(alias).toSet()
            for (part in parts) {
                when (matchOne(part, aliasWords)) {
                    NameMatch.SAME -> return NameMatch.SAME
                    NameMatch.INITIALS -> best = NameMatch.INITIALS
                    NameMatch.NONE -> {}
                }
            }
        }
        return best
    }

    /**
     * The ways [name] can be read as a name, each as a set of [nameWords]: the whole text first,
     * then each part between the "/" and "*" of a narration. "MMT/IMPS/604512398803/RENT/ROHAN
     * MEHRA" gives {RENT, ROHAN, MEHRA}, {RENT} and {ROHAN, MEHRA}. Parts with no words are left out.
     */
    private fun nameParts(name: String?): List<Set<String>> {
        val text = name.orEmpty()
        return (listOf(text) + text.split('/', '*'))
            .map { nameWords(it).toSet() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    /**
     * True when the bank wrote SELF as the other side, its word for the account holder, as in SBI's
     * "Deposited by Cash by SELF".
     */
    fun isSelfWord(name: String?): Boolean = normalise(name) == listOf("SELF")

    /**
     * SAME when the two word sets are equal. INITIALS when they have the same number of words, at
     * least one whole word in common, and every other word on one side is the initial of a word
     * on the other ("R" for "ROHAN").
     */
    private fun matchOne(a: Set<String>, b: Set<String>): NameMatch {
        if (a.size < 2 || b.size < 2) return NameMatch.NONE
        if (a == b) return NameMatch.SAME
        if (a.size != b.size) return NameMatch.NONE
        if (a.intersect(b).none { it.length > 1 }) return NameMatch.NONE
        val leftB = (b - a).toMutableList()
        for (word in a - b) {
            val partner = leftB.firstOrNull { isInitialOf(word, it) || isInitialOf(it, word) } ?: return NameMatch.NONE
            leftB.remove(partner)
        }
        return if (leftB.isEmpty()) NameMatch.INITIALS else NameMatch.NONE
    }

    /** True when [initial] is one letter and [word] is a longer word that starts with it. */
    private fun isInitialOf(initial: String, word: String): Boolean =
        initial.length == 1 && word.length > 1 && word.startsWith(initial)
}
