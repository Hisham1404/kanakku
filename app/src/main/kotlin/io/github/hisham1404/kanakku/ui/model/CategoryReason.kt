package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.categories.CategoryLayer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.floor

/**
 * Why a transaction has its category: the categoriser layer that decided, with the facts a
 * screen needs to say so in plain words. CLAUDE.md asks for the deciding layer on every
 * transaction, so the app can show its working. The words themselves live in strings.xml.
 * [categoryReason] makes one from what the transactions table stores.
 *
 * The layers run in this order: your rules, your earlier choices, the merchant list, a similar
 * name (sure at 92% or more), the small model (sure at 85% or more), and otherwise the review
 * inbox. A fee and a cash withdrawal skip them: their kind fixes the category ([ByKind]).
 *
 * A sealed interface is a closed set of cases, so a `when` over it must handle every reason.
 */
sealed interface CategoryReason {

    /**
     * A rule you made (the USER_RULE layer).
     *
     * @property rule the rule in words, to finish "Chosen by your rule: …": "UPI to Meera Nair
     * is rent".
     */
    data class YourRule(val rule: String) : CategoryReason

    /**
     * You put this merchant or UPI ID in this category before, on [chosenOn] (CORRECTION), or on a
     * day the stored reason no longer names (null).
     */
    data class YourEarlierChoice(val chosenOn: LocalDate?) : CategoryReason

    /** Kanakku's built-in merchant list knows the shop (DICTIONARY). */
    data object MerchantList : CategoryReason

    /** The name is [percent]% like a known one (FUZZY). Below 92% it waits in Review. */
    data class SimilarName(val percent: Int) : CategoryReason

    /** The small on-phone model's guess, [percent]% sure (MODEL). Below 85% it waits in Review. */
    data class ModelGuess(val percent: Int) : CategoryReason

    /** Money sent to a person goes to People until you choose (PERSON_DEFAULT). It waits in Review. */
    data object PaymentToPerson : CategoryReason

    /** Nothing matched (NONE): it waits in Review with no category. */
    data object NoMatch : CategoryReason

    /** You chose the category yourself (MANUAL): in Review, on the transaction, or when you added it. */
    data object ChosenByYou : CategoryReason

    /** Its kind fixes the category (KIND): a fee always goes to Fees and charges, a cash withdrawal to Cash. */
    data object ByKind : CategoryReason
}

/**
 * The [CategoryReason] for a stored category decision: its [layer], [score] and [reason], as the
 * transactions table keeps them (decision 7). `when` names every layer, so a new layer must choose
 * its reason here.
 *
 * Two layers read the categoriser's own words: a rule's reason is "Your rule: " and the rule, and a
 * past label's names the day you gave it, such as "17 Oct 2026". Should those words change, a rule
 * shows its whole reason and the day is unknown; CategoryReasonTest runs the real categoriser to
 * catch that.
 *
 * @param score how sure the layer was, from 0.0 to 1.0. A similar name and the model show it as a
 * whole percent, rounded down as the categoriser does, so 0.9199 never reads as the 92% that decides.
 */
fun categoryReason(layer: CategoryLayer, score: Double?, reason: String?): CategoryReason = when (layer) {
    CategoryLayer.USER_RULE -> CategoryReason.YourRule(reason.orEmpty().removePrefix(RULE_PREFIX))
    CategoryLayer.CORRECTION -> CategoryReason.YourEarlierChoice(reason?.let(::labelledOn))
    CategoryLayer.DICTIONARY -> CategoryReason.MerchantList
    CategoryLayer.FUZZY -> CategoryReason.SimilarName(wholePercent(score))
    CategoryLayer.MODEL -> CategoryReason.ModelGuess(wholePercent(score))
    CategoryLayer.PERSON_DEFAULT -> CategoryReason.PaymentToPerson
    CategoryLayer.MANUAL -> CategoryReason.ChosenByYou
    CategoryLayer.NONE -> CategoryReason.NoMatch
    CategoryLayer.KIND -> CategoryReason.ByKind
}

/** How the categoriser starts a rule's reason: "Your rule: payee contains RIVERSIDE". */
private const val RULE_PREFIX = "Your rule: "

/** How the categoriser writes the day of a past label: "17 Oct 2026". */
internal val LABEL_DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/** A day as [LABEL_DAY_FORMAT] writes it, inside a longer reason. */
private val LABEL_DAY = Regex("""\d{1,2} [A-Za-z]{3,5} \d{4}""")

/** The day a past-label reason names, or null when it names none that reads as a date. */
private fun labelledOn(reason: String): LocalDate? {
    val day = LABEL_DAY.find(reason)?.value ?: return null
    // try works as an expression here, like a ternary: the parsed date, or null if it fails.
    return try {
        LocalDate.parse(day, LABEL_DAY_FORMAT)
    } catch (e: DateTimeParseException) {
        null
    }
}

/** [score] as a whole percent, rounded down; the tiny extra stops 0.92 reading as 91. */
private fun wholePercent(score: Double?): Int = floor((score ?: 0.0) * 100 + 1e-9).toInt()
