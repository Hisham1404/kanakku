package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.Category
import io.github.hisham1404.kanakku.parser.ledger.ReviewReason
import io.github.hisham1404.kanakku.ui.format.dayLabel
import io.github.hisham1404.kanakku.ui.format.shortDateTime
import io.github.hisham1404.kanakku.ui.format.timeOfDay
import java.time.LocalDate

/** How many category chips Review shows before "More" (the Review board shows five). */
const val REVIEW_CHIP_COUNT = 5

/**
 * The everyday categories that fill Review's chips after the suggestion, by key, in this order.
 * With Groceries suggested, the chips read as on the board: Groceries, Food and dining, Shopping,
 * Health, Personal care.
 */
val EverydayCategoryKeys: List<String> = listOf(
    Categories.FOOD,
    Categories.SHOPPING,
    Categories.HEALTH,
    Categories.PERSONAL_CARE,
    Categories.GROCERIES,
    Categories.TRANSPORT,
    Categories.PEOPLE,
)

/**
 * What happened in this pass through the review inbox. The ViewModel keeps it, and it is gone
 * when Review closes: the inbox itself lives in the ledger.
 *
 * @property confirmed the questions you answered in this pass, each as the rows its answer filed.
 * @property skipped the questions you left for later ("Skip for now"), each as its rows. They stay
 * in the inbox.
 * @property choice your pick on the question on screen, or null for its defaults.
 */
data class ReviewSession(
    val confirmed: List<Set<Long>> = emptyList(),
    val skipped: List<Set<Long>> = emptyList(),
    val choice: ReviewChoice? = null,
) {
    /** Every row this pass answered or skipped. */
    val handledIds: Set<Long> get() = (confirmed + skipped).flatten().toSet()

    /** How many questions this pass has answered or skipped. */
    val handledCount: Int get() = confirmed.size + skipped.size
}

/**
 * One question in the review inbox (decision 18): the rows one answer files. The rows that wait
 * with a category question about the same payee ([LedgerTransaction.payeeKey]) are one question;
 * a row that names no payee is a question of its own.
 *
 * @property rows its rows in [reviewOrder]. Review shows the first.
 */
data class ReviewQuestion(val rows: List<LedgerTransaction>) {
    /** The row Review shows. */
    val shown: LedgerTransaction get() = rows.first()

    /** The rows one answer files. */
    val ids: List<Long> get() = rows.map { it.id }

    /**
     * True when the payee is known, so "Always put X in Y" has something to remember. A payee with
     * no UPI ID and no merchant key teaches nothing (CategoryRepository.learn).
     */
    val canRemember: Boolean get() = shown.payeeKey != null
}

/**
 * The review inbox as questions (decision 18), in [reviewOrder] of the row each one shows. Review
 * asks them one at a time, and Home counts them.
 *
 * Only rows that wait for a category ([ReviewReason.CATEGORY]) are asked: a category is the only
 * answer Review takes. A row that waits only for another reason (an unsure kind, a weak pair, a
 * possible duplicate) is left for the questions decision 30 brings, since a category could not
 * clear it and it would be asked again after every answer.
 */
fun reviewQuestions(transactions: List<LedgerTransaction>): List<ReviewQuestion> =
    reviewOrder(transactions.filter { ReviewReason.CATEGORY in it.review })
        // groupBy keeps its keys in the order they first come, so the questions keep the rows' order.
        .groupBy { row -> row.questionKey() }
        .values
        .map { ReviewQuestion(it) }

/** What puts rows in one question: the payee, or else the row alone. */
private sealed interface QuestionKey {
    data class Payee(val key: String) : QuestionKey

    data class Row(val id: Long) : QuestionKey
}

private fun LedgerTransaction.questionKey(): QuestionKey {
    val payee = payeeKey
    return if (payee != null) QuestionKey.Payee(payee) else QuestionKey.Row(id)
}

/**
 * Your pick on one question: a category (null for none yet) and whether to always put this
 * merchant there ("Always put X in Y"). It belongs to the question whose shown row is
 * [transactionId], so it never carries over to the next.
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
) {
    // A data class prints every property in toString(). This one prints no account digits (they
    // are in details), so a stray log line cannot leak them.
    override fun toString() = "ReviewItem(transaction=$transaction, suggestion=${suggestion?.key})"
}

/**
 * What Review shows: one waiting transaction at a time, or a done state.
 *
 * A sealed interface is a closed set of cases, like a TypeScript union of object types.
 */
sealed interface ReviewUiState {

    /**
     * A question to answer: the transaction it shows, and the rows the answer files.
     *
     * @property ids the rows Confirm files: the shown one and the payee's other rows that wait
     * with a category question (decision 18).
     * @property position and [total] make the "1 of 3" caption. They count questions, not rows.
     * @property chips the category chips before "More".
     * @property selected the chosen category, or null when nothing is chosen yet.
     * @property canRemember true when "Always put … in …" is offered: the payee is known.
     * @property remember the "Always put … in …" checkbox; false when it is not offered.
     * @property allCategories what "More" offers (see [pickableCategories]).
     */
    data class Reviewing(
        val item: ReviewItem,
        val ids: List<Long>,
        val position: Int,
        val total: Int,
        val chips: List<Category>,
        val selected: Category?,
        val canRemember: Boolean,
        val remember: Boolean,
        val allCategories: List<Category>,
    ) : ReviewUiState {
        /** Confirm needs a category. */
        val canConfirm: Boolean get() = selected != null
    }

    /** Nothing waits for review (the ReviewDone board). */
    data object AllCaughtUp : ReviewUiState

    /** This pass is over, with [skipped] questions left for later. They stay in the inbox. */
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

/**
 * The category Kanakku suggests for a waiting transaction, or null when it has no guess: its
 * category so far, which a layer that was not sure enough still gives.
 */
private fun LedgerTransaction.suggestion(): Category? = category

/**
 * Review's category chips: the suggestion first, then the everyday categories
 * ([EverydayCategoryKeys]) as [categories] names them, five in all. A category picked from "More"
 * that is not among them takes the first place, so your choice always shows as a selected chip.
 * Categories are the same when their keys are.
 */
fun reviewChips(suggestion: Category?, selected: Category?, categories: List<Category>): List<Category> {
    val everyday = EverydayCategoryKeys.mapNotNull { key -> categories.firstOrNull { it.key == key } }
    val chips = (listOfNotNull(suggestion) + everyday).distinctBy { it.key }.take(REVIEW_CHIP_COUNT)
    return if (selected == null || chips.any { it.key == selected.key }) {
        chips
    } else {
        (listOf(selected) + chips).take(REVIEW_CHIP_COUNT)
    }
}

/**
 * Builds what Review shows from the ledger's [transactions] and [categories], and this pass's
 * [session]: one question at a time (decision 18).
 */
fun buildReviewUiState(
    transactions: List<LedgerTransaction>,
    categories: List<Category>,
    session: ReviewSession,
    today: LocalDate,
): ReviewUiState {
    val questions = reviewQuestions(transactions)
    val handled = session.handledIds
    // A question this pass answered or skipped is not asked again, even while the ledger still
    // shows its rows waiting in the moment after Confirm.
    val remaining = questions.filter { question -> question.ids.none { it in handled } }
    val current = remaining.firstOrNull()
    if (current == null) {
        val waiting = questions.flatMap { it.ids }.toSet()
        val skipped = session.skipped.count { rows -> rows.any { it in waiting } }
        return if (skipped == 0) ReviewUiState.AllCaughtUp else ReviewUiState.LeftForLater(skipped)
    }
    val shown = current.shown
    val suggestion = shown.suggestion()
    val choice = session.choice?.takeIf { it.transactionId == shown.id }
        ?: ReviewChoice(shown.id, category = suggestion, remember = true)
    return ReviewUiState.Reviewing(
        item = ReviewItem(
            transaction = shown,
            details = reviewDetails(shown, today),
            suggestion = suggestion,
            smsTimeText = shown.sms?.let { shortDateTime(it.receivedAt) },
        ),
        ids = current.ids,
        // The questions this pass has seen, so the caption never jumps when an answer is saved.
        position = session.handledCount + 1,
        total = session.handledCount + remaining.size,
        chips = reviewChips(suggestion, choice.category, categories),
        selected = choice.category,
        canRemember = current.canRemember,
        remember = choice.remember && current.canRemember,
        allCategories = pickableCategories(categories),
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
