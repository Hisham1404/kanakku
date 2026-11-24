package io.github.hisham1404.kanakku.ui.model

import java.time.LocalDate

/**
 * Why a transaction has its category: the categoriser layer that decided, with the facts a
 * screen needs to say so in plain words. CLAUDE.md asks for the deciding layer on every
 * transaction, so the app can show its working. The words themselves live in strings.xml.
 *
 * The layers run in this order: your rules, your earlier choices, the merchant list, a similar
 * name (sure at 92% or more), the small model (sure at 85% or more), and otherwise the review
 * inbox. The three cases that end in the review inbox are [SimilarName] and [ModelGuess] below
 * those thresholds, [PaymentToPerson] and [NoMatch].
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

    /** You put this merchant or UPI ID in this category before, on [chosenOn] (CORRECTION). */
    data class YourEarlierChoice(val chosenOn: LocalDate) : CategoryReason

    /** Kanakku's built-in merchant list knows the shop (DICTIONARY). */
    data object MerchantList : CategoryReason

    /** The name is [percent]% like one you labelled: not sure enough, so it waits in Review. */
    data class SimilarName(val percent: Int) : CategoryReason

    /** The small on-phone model's guess, [percent]% sure: not sure enough, so it waits in Review. */
    data class ModelGuess(val percent: Int) : CategoryReason

    /** Money sent to a person goes to People until you choose (PERSON_DEFAULT). It waits in Review. */
    data object PaymentToPerson : CategoryReason

    /** Nothing matched (NONE): it waits in Review with no category. */
    data object NoMatch : CategoryReason

    /** You chose the category yourself: in Review, on the transaction, or when you added it. */
    data object ChosenByYou : CategoryReason
}
