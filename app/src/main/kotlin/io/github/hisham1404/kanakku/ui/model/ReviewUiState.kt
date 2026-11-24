package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.ui.format.dayLabel
import io.github.hisham1404.kanakku.ui.format.shortDateTime
import io.github.hisham1404.kanakku.ui.format.timeOfDay
import java.time.LocalDate

/** How many category chips Review shows before "More" (the Review board shows five). */
const val REVIEW_CHIP_COUNT = 5

/**
 * The everyday categories that fill Review's chips after the suggestion, in this order. With
 * Groceries suggested, the chips read as on the board: Groceries, Food & drinks, Shopping,
 * Health, Personal care.
 */
val EverydayCategories: List<Category> = listOf(
    Category.FoodAndDrinks,
    Category.Shopping,
    Category.Health,
    Category.PersonalCare,
    Category.Groceries,
    Category.Transport,
    Category.People,
)

/**
 * What happened in this pass through the review inbox. The ViewModel keeps it, and it is gone
 * when Review closes: the inbox itself lives in the ledger.
 *
 * @property confirmedIds the transactions you confirmed in this pass.
 * @property skippedIds the ones you left for later ("Skip for now"). They stay in the inbox.
 * @property choice your pick on the transaction on screen, or null for its defaults.
 */
data class ReviewSession(
    val confirmedIds: Set<Long> = emptySet(),
    val skippedIds: Set<Long> = emptySet(),
    val choice: ReviewChoice? = null,
)

/**
 * Your pick on one waiting transaction: a category (null for none yet) and whether to always
 * put this merchant there. It belongs to [transactionId], so it never carries over to the next.
 */
data class ReviewChoice(
    val transactionId: Long,
    val category: Category?,
    val remember: Boolean,
)

/**
 * One waiting transaction, as Review shows it.
 *
 * @property details "Today, 9:14 am, ICICI ••7302, UPI".
 * @property suggestion the category Kanakku suggests, or null when it has no guess.
 * @property smsTimeText when its SMS came, "23 Nov, 9:14 am", or null when it has no SMS.
 */
data class ReviewItem(
    val transaction: LedgerTransaction,
    val details: String,
    val suggestion: Category?,
    val smsTimeText: String?,
)

/**
 * What Review shows: one waiting transaction at a time, or a done state.
 *
 * A sealed interface is a closed set of cases, like a TypeScript union of object types.
 */
sealed interface ReviewUiState {

    /**
     * A transaction to review.
     *
     * @property position and [total] make the "1 of 3" caption.
     * @property chips the category chips before "More".
     * @property selected the chosen category, or null when nothing is chosen yet.
     * @property remember the "Always put … in …" checkbox.
     */
    data class Reviewing(
        val item: ReviewItem,
        val position: Int,
        val total: Int,
        val chips: List<Category>,
        val selected: Category?,
        val remember: Boolean,
    ) : ReviewUiState {
        /** Confirm needs a category. */
        val canConfirm: Boolean get() = selected != null
    }

    /** Nothing waits for review (the ReviewDone board). */
    data object AllCaughtUp : ReviewUiState

    /** This pass is over, with [skipped] transactions left for later. They stay in the inbox. */
    data class LeftForLater(val skipped: Int) : ReviewUiState
}

/**
 * The review inbox's order: transactions with a suggestion first, since one tap confirms them,
 * then the ones with no guess; newest first within each. The data sheet's three come out as
 * Hilltop Stores, Tanvi Naidu, nimbus.pay, so Review opens on Hilltop Stores as "1 of 3".
 */
fun reviewOrder(waiting: List<LedgerTransaction>): List<LedgerTransaction> =
    waiting.sortedWith(
        compareBy<LedgerTransaction> { it.suggestion() == null }
            .thenByDescending { it.dateTime },
    )

/** The category Kanakku suggests for a waiting transaction, or null when it has no guess. */
private fun LedgerTransaction.suggestion(): Category? =
    if (category == Category.Uncategorised) null else category

/**
 * Review's category chips: the suggestion first, then [EverydayCategories], five in all. A
 * category picked from "More" that is not among them takes the first place, so your choice
 * always shows as a selected chip.
 */
fun reviewChips(suggestion: Category?, selected: Category?): List<Category> {
    val chips = (listOfNotNull(suggestion) + EverydayCategories).distinct().take(REVIEW_CHIP_COUNT)
    return if (selected == null || selected in chips) {
        chips
    } else {
        (listOf(selected) + chips).take(REVIEW_CHIP_COUNT)
    }
}

/** Builds what Review shows from the ledger's [transactions] and this pass's [session]. */
fun buildReviewUiState(
    transactions: List<LedgerTransaction>,
    session: ReviewSession,
    today: LocalDate,
): ReviewUiState {
    val waiting = reviewOrder(transactions.filter { it.needsReview })
    val handled = session.confirmedIds + session.skippedIds
    val current = waiting.firstOrNull { it.id !in handled }
    if (current == null) {
        val skipped = waiting.count { it.id in session.skippedIds }
        return if (skipped == 0) ReviewUiState.AllCaughtUp else ReviewUiState.LeftForLater(skipped)
    }
    // Everything this pass has seen or will show: a confirmed transaction counts even in the
    // moment before the ledger reports it confirmed, so the caption never jumps.
    val total = (handled + waiting.map { it.id }).size
    val suggestion = current.suggestion()
    val choice = session.choice?.takeIf { it.transactionId == current.id }
        ?: ReviewChoice(current.id, category = suggestion, remember = true)
    return ReviewUiState.Reviewing(
        item = ReviewItem(
            transaction = current,
            details = reviewDetails(current, today),
            suggestion = suggestion,
            smsTimeText = current.sms?.let { shortDateTime(it.receivedAt) },
        ),
        position = handled.size + 1,
        total = total,
        chips = reviewChips(suggestion, choice.category),
        selected = choice.category,
        remember = choice.remember,
    )
}

/** "Today, 9:14 am, ICICI ••7302, UPI": when, the account, and how the money moved. */
private fun reviewDetails(transaction: LedgerTransaction, today: LocalDate): String {
    val parts = listOfNotNull(
        dayLabel(transaction.dateTime.toLocalDate(), today),
        timeOfDay(transaction.dateTime.toLocalTime()),
        transaction.accountLabel,
        transaction.channel?.label,
    )
    return parts.joinToString(", ")
}
