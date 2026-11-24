package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.CategoryDecision

/**
 * One ledger row as [LedgerPipeline] keeps it: the row the rules see, and why it is what it is.
 * The app stores every field in its transactions table, and passes stored rows back to the
 * pipeline as the recent rows of the next transaction.
 *
 * @property entry the row as the matching, duplicate, pairing and spendline rules see it.
 * @property kindReason why the row has its kind, in plain words for the detail screen.
 * @property kindSure false when the kind rules had to guess.
 * @property link why the row is linked to [LedgerEntry.linkedId], or null when it is not linked.
 * @property duplicate the earlier row this one repeats, or may repeat, or null (see [findDuplicate]).
 *   A sure duplicate is excluded; a possible one stays in the ledger.
 * @property category what the categoriser decided: the category, the layer, its score and reason,
 *   and the cleaned merchant. Null for kinds that get no category (see [Categories.isCategorised]).
 *   The pipeline works it out again for every row it returns, so a row passed in may leave it null.
 * @property review why the row waits in the review inbox, or nothing (see [reviewReasons]). The
 *   pipeline works it out again for every row it returns, like [category]. Always empty for history,
 *   the rows dated before the pipeline's history cut-off (decision 8).
 * @property byHand what you set by hand on the row. The pipeline reads it and never changes it, but
 *   for one thing: a link you made to a row that goes, or no longer counts, goes too, as the database
 *   clears it when that row is deleted (see [LedgerPipeline.rebuild] and [LedgerPipeline.setAside]).
 */
data class LedgerRow(
    val entry: LedgerEntry,
    val kindReason: String,
    val kindSure: Boolean,
    val link: RowLink? = null,
    val duplicate: DuplicateMatch? = null,
    val category: CategoryDecision? = null,
    val review: Set<ReviewReason> = emptySet(),
    val byHand: ByHand = ByHand.NONE,
) {
    /** True when the row waits in the review inbox: it has at least one [review] reason (the needs_review column). */
    val needsReview: Boolean get() = review.isNotEmpty()
}

/**
 * Why a row is linked to its other side.
 *
 * @property type what the two rows are, or null for a link that no pair rule made: the card side
 *   Kanakku derived for a bank credit (see [deriveCardLeg]), or a link you made by hand.
 * @property strength how sure the link is. A [PairStrength.WEAK] link is a guess from amount and time.
 * @property reason plain words for the app to show.
 */
data class RowLink(val type: PairType?, val strength: PairStrength, val reason: String)
