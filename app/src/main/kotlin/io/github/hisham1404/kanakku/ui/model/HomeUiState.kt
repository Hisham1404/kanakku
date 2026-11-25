package io.github.hisham1404.kanakku.ui.model

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

// UI state is plain Kotlin: no Android, Compose or Room types, so the builders below run in
// fast JVM unit tests. Words that need translating (such as "2 days overdue") are added by the
// screens from strings.xml; the state carries only the facts.

/**
 * Everything Home shows (the Main board).
 *
 * @property review the review inbox in short, or null when nothing waits.
 * @property cardBills one row per card, the overdue ones first.
 * @property unknownMessageCount the SMS no template could read yet.
 */
data class HomeUiState(
    val monthSpend: MonthSpend,
    val review: ReviewSummary?,
    val cardBills: List<CardBillItem>,
    val unknownMessageCount: Int,
)

/**
 * The review inbox in short: "3 to review" and who is waiting. It counts questions, as Review asks
 * them: one per payee waiting with a category question (decision 18).
 *
 * @property titles each question's title, the oldest first: "Tanvi Naidu", "Hilltop Stores".
 */
data class ReviewSummary(val count: Int, val titles: List<String>)

/**
 * One card on Home: its label, where its bill stands and the figure that status names.
 *
 * @property amount the bill that is due, or else what is not billed yet.
 */
data class CardBillItem(
    val cardId: Long,
    val label: String,
    val status: CardBillStatus,
    val amount: DisplayAmount,
)

/** Where a card's bill stands, for its line on Home. */
sealed interface CardBillStatus {
    /**
     * A bill waits to be paid by [dueOn]. [daysOverdue] above 0 means it is late: the only red
     * in the app. 0 means it is due today; below 0, it is still to come. Both are null when no
     * due date is known.
     */
    data class Due(val dueOn: LocalDate?, val daysOverdue: Long?) : CardBillStatus {
        val isOverdue: Boolean get() = (daysOverdue ?: 0) > 0
    }

    /** Nothing is due; the spend so far waits for the statement on [statementOn], if known. */
    data class Unbilled(val statementOn: LocalDate?) : CardBillStatus
}

/**
 * Builds [HomeUiState] from the ledger, as of [today]. The hero shows [month]: this month, or a
 * past month you picked (decision 17). Review and the card bills are always as of today.
 *
 * @param previousMonthCumulative the running spend of the month before [month].
 */
fun buildHomeUiState(
    transactions: List<LedgerTransaction>,
    cards: List<CardAccount>,
    unknownMessageCount: Int,
    previousMonthCumulative: List<Long>,
    today: LocalDate,
    month: YearMonth = YearMonth.from(today),
): HomeUiState {
    val waiting = reviewQuestions(transactions).sortedBy { question -> question.rows.minOf { it.dateTime } }
    return HomeUiState(
        monthSpend = buildMonthSpend(transactions, previousMonthCumulative, today, month),
        review = if (waiting.isEmpty()) null else ReviewSummary(waiting.size, waiting.map { it.shown.title }),
        cardBills = cards
            .map { it.toBillItem(today) }
            // sortedBy keeps the cards' own order among equals, so this only lifts overdue ones.
            .sortedBy { if ((it.status as? CardBillStatus.Due)?.isOverdue == true) 0 else 1 },
        unknownMessageCount = unknownMessageCount,
    )
}

private fun CardAccount.toBillItem(today: LocalDate): CardBillItem {
    val bill = lastBill
    if (bill is LastBill.Due) {
        return CardBillItem(
            cardId = id,
            label = shortLabel,
            status = CardBillStatus.Due(bill.dueOn, bill.dueOn?.let { ChronoUnit.DAYS.between(it, today) }),
            amount = DisplayAmount.Rupees(bill.amountPaise),
        )
    }
    val foreign = unbilledForeign
    // A card whose only new spend is in another currency shows that amount ("USD 15.00").
    val amount = if (unbilledPaise == 0L && foreign != null) {
        DisplayAmount.Foreign(foreign.currencyCode, foreign.minorUnits)
    } else {
        DisplayAmount.Rupees(unbilledPaise)
    }
    return CardBillItem(id, shortLabel, CardBillStatus.Unbilled(nextStatementOn), amount)
}
