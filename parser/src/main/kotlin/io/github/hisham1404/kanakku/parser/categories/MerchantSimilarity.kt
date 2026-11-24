package io.github.hisham1404.kanakku.parser.categories

import kotlin.math.abs

/**
 * How alike two merchant keys are, from 0.0 (nothing alike) to 1.0 (the same name), for the fuzzy
 * layer of the categoriser. The keys are expected as [merchantKey] makes them: capitals and single
 * spaces. A blank key scores 0.
 *
 * The score is the highest of three:
 *
 * 1. Edit score: the Levenshtein ratio of the two keys with their words sorted, that is
 *    1 − edits ÷ length of the longer, where one edit adds, removes or changes one letter. It
 *    catches typos and words in another order: "RIVERSDE CAFE" and "RIVERSIDE CAFE" score 0.93.
 * 2. Spaceless edit score: the same ratio with the spaces taken out, so the RIVERSIDECAFE that a
 *    UPI ID gives and the name RIVERSIDE CAFE score 1.0.
 * 3. Containment score: when every word of the shorter key is also a word of the longer one,
 *    0.80 plus 0.20 times the share of the longer key's letters the shorter one covers. A name
 *    with a branch or place after it stays close: "RIVERSIDE CAFE" in "RIVERSIDE CAFE PUNE" scores
 *    0.95. A short name inside a long one stays a suggestion: "MANGO" in "MANGO TREE BAKERY" scores
 *    0.87, under the 0.92 that decides alone. The shorter key needs at least 3 letters, and a lone
 *    business word such as CAFE or STORES counts for nothing. When the shorter key has two or more
 *    words, its last word may also be the start of a longer word, for a name the bank cut short:
 *    "NIMBUS CLOUD SYST" in "NIMBUS CLOUD SYSTEMS".
 *
 * Person names that differ by a letter or two score lower: "ROHAN MEHRA" and "ROHIT MEHRA" score
 * 0.82. But one person's name inside another's can pass 0.92 by containment, as with a middle name
 * or an initial added ("ROHAN MEHRA" in "ROHAN VERMA MEHRA" scores 0.93), which is why the
 * categoriser never uses this score for a payee that looks like a person.
 *
 * This score is the same both ways round. The categoriser uses [payeeSimilarity], which knows
 * which key is the payee.
 */
fun merchantSimilarity(a: String, b: String): Double = similarity(a, b, payeeInOrder = false)

/**
 * [merchantSimilarity] of a payee's merchant key against a known name: a dictionary name or alias,
 * or a merchant you labelled. The fuzzy layer of the categoriser uses this one.
 *
 * The one difference is in the containment score when the payee is the shorter key: its words must
 * then be the first words of the known name, in order, and only the last may be cut short. A word
 * missing at the end is a name cut short or a suffix dropped, but a word missing at the start or in
 * the middle is often the very word that names the merchant: CLOUD SYSTEMS is not NIMBUS CLOUD
 * SYSTEMS, and MANGO RETAIL is not MANGO MART RETAIL. When the payee is the longer key, as with a
 * branch or place after the name ("RIVERSIDE CAFE PUNE"), the score is as in [merchantSimilarity].
 */
fun payeeSimilarity(payee: String, known: String): Double = similarity(payee, known, payeeInOrder = true)

/** The score both functions above share. With [payeeInOrder], [a] is the payee (see [payeeSimilarity]). */
private fun similarity(a: String, b: String, payeeInOrder: Boolean): Double {
    val wordsA = a.split(' ').filter { it.isNotEmpty() }
    val wordsB = b.split(' ').filter { it.isNotEmpty() }
    if (wordsA.isEmpty() || wordsB.isEmpty()) return 0.0
    var best = containmentScore(wordsA, wordsB, payeeInOrder)
    best = betterEditRatio(wordsA.sorted().joinToString(" "), wordsB.sorted().joinToString(" "), best)
    best = betterEditRatio(wordsA.joinToString(""), wordsB.joinToString(""), best)
    return best
}

/**
 * The number of edits that turn [a] into [b], where one edit adds, removes or changes one
 * character (the Levenshtein distance): "KITTEN" to "SITTING" takes 3.
 */
internal fun levenshtein(a: String, b: String): Int {
    // Two rows of the usual table are enough: the previous row and the one being filled.
    var previous = IntArray(b.length + 1) { it }
    var current = IntArray(b.length + 1)
    for (i in 1..a.length) {
        current[0] = i
        for (j in 1..b.length) {
            val change = if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + change)
        }
        val done = previous
        previous = current
        current = done
    }
    return previous[b.length]
}

/**
 * The higher of [best] and the Levenshtein ratio of [a] and [b]. The ratio is worked out only when
 * it could beat [best]: it can never be more than 1 − length difference ÷ longer length.
 */
private fun betterEditRatio(a: String, b: String, best: Double): Double {
    val longer = maxOf(a.length, b.length)
    if (longer == 0) return best
    val ceiling = 1.0 - abs(a.length - b.length).toDouble() / longer
    if (ceiling <= best) return best
    return maxOf(best, 1.0 - levenshtein(a, b).toDouble() / longer)
}

/**
 * Score 3 of [merchantSimilarity], or 0 when the shorter key's words are not all in the longer one.
 * With [payeeInOrder], when [a] (the payee) is the shorter key, its words must also be the first
 * words of [b], in order (see [payeeSimilarity]).
 */
private fun containmentScore(a: List<String>, b: List<String>, payeeInOrder: Boolean): Double {
    // `if` is an expression in Kotlin, and `x to y` makes a Pair, which `val (s, l) =` takes apart.
    val aIsShorter = letters(a) <= letters(b)
    val (shorter, longer) = if (aIsShorter) a to b else b to a
    if (letters(shorter) < 3) return 0.0
    if (shorter.size == 1 && shorter[0] in MerchantWords.BUSINESS_WORDS) return 0.0
    val contained = if (payeeInOrder && aIsShorter) startsWithWords(longer, shorter) else holdsAllWords(longer, shorter)
    return if (contained) 0.80 + 0.20 * letters(shorter) / letters(longer) else 0.0
}

/**
 * True when [payee] holds the known name [known] the way the containment score counts it: every
 * word of [known] is a word of [payee], in any order, and [known] has the letters to count.
 * "AIRTEL DTH PREPAID" holds both AIRTEL DTH and AIRTEL PREPAID.
 */
internal fun holdsName(payee: String, known: String): Boolean {
    val payeeWords = payee.split(' ').filter { it.isNotEmpty() }
    val knownWords = known.split(' ').filter { it.isNotEmpty() }
    return letters(knownWords) <= letters(payeeWords) && containmentScore(payeeWords, knownWords, payeeInOrder = false) > 0.0
}

/** True when every word of [shorter] is a word of [longer], in any order. */
private fun holdsAllWords(longer: List<String>, shorter: List<String>): Boolean {
    // Each word of the longer key can stand for one word of the shorter key only.
    val unused = longer.toMutableList()
    for ((index, word) in shorter.withIndex()) {
        var match = unused.indexOf(word)
        if (match < 0 && mayBeCutShort(shorter, index)) match = unused.indexOfFirst { it.length > word.length && it.startsWith(word) }
        if (match < 0) return false
        unused.removeAt(match)
    }
    return true
}

/** True when the words of [shorter] are the first words of [longer], in the same order. */
private fun startsWithWords(longer: List<String>, shorter: List<String>): Boolean {
    if (shorter.size > longer.size) return false
    for ((index, word) in shorter.withIndex()) {
        val other = longer[index]
        val cutShort = mayBeCutShort(shorter, index) && other.length > word.length && other.startsWith(word)
        if (word != other && !cutShort) return false
    }
    return true
}

/** True when word [index] of [words] may be the start of a longer word: the last of two or more words, with 3 letters or more. */
private fun mayBeCutShort(words: List<String>, index: Int): Boolean =
    index == words.lastIndex && words.size >= 2 && words[index].length >= 3

/** How many letters [words] hold together. */
private fun letters(words: List<String>): Int = words.sumOf { it.length }
