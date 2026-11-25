package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.categories.CategoryDecision

/**
 * Why a row waits in the review inbox (decision 7). A row can have several reasons, and each one
 * goes away once you answer it by hand (see [ByHand]). The app stores them by name.
 */
enum class ReviewReason {
    /** The kind rules had to guess the kind ([LedgerRow.kindSure] is false). Setting the kind answers it. */
    KIND_UNSURE,

    /** The row's link is a guess from amount and time ([PairStrength.WEAK]). Linking or unlinking by hand answers it. */
    WEAK_PAIR,

    /** The row may repeat another one ([DuplicateMatch.sure] is false). Saying whether it counts answers it. */
    POSSIBLE_DUPLICATE,

    /** The categoriser asks you to confirm or choose the category ([CategoryDecision.needsReview]). Choosing one answers it. */
    CATEGORY,
}

/**
 * Why [row] would wait in the review inbox, from what it holds: its kind is a guess, its link is a
 * weak pair, it may repeat another row and you have not said whether it counts, or the categoriser
 * asks about its category. A row that does not count ([counts]) never waits, since there is nothing
 * to ask.
 *
 * [LedgerPipeline] stores the result on every row it returns, except on history (see
 * [LedgerPipeline.historyStart]), so the detail screen can still call this to show what a history
 * row would have asked.
 *
 * `buildSet` makes a set from the block, where `add` puts each reason in, a little like pushing to
 * an array in JavaScript and then freezing it.
 */
fun reviewReasons(row: LedgerRow): Set<ReviewReason> {
    if (!counts(row)) return emptySet()
    return buildSet {
        if (!row.kindSure) add(ReviewReason.KIND_UNSURE)
        if (row.link?.strength == PairStrength.WEAK) add(ReviewReason.WEAK_PAIR)
        if (row.duplicate?.sure == false && row.byHand.counted == null) add(ReviewReason.POSSIBLE_DUPLICATE)
        if (row.category?.needsReview == true) add(ReviewReason.CATEGORY)
    }
}
