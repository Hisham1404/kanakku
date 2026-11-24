package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.ui.format.dayLabel
import io.github.hisham1404.kanakku.ui.format.monthName
import java.time.LocalDate
import java.time.YearMonth

/** The chips over the transaction list (the Transactions board). */
enum class TransactionFilter {
    /** Every transaction this month. */
    All,

    /** What counts as spend: purchases, fees and cash, and the refunds that lower it. */
    Spend,

    /**
     * What is not counted in spend: income, self-transfers, card bills, investments, and
     * amounts with no rupee value yet. Refunds are not here: they lower spend.
     */
    NotSpend,

    /** Transactions whose category waits in the review inbox. */
    ToReview,
}

/** True when [transaction] belongs in this filter's list. */
fun TransactionFilter.includes(transaction: LedgerTransaction): Boolean = when (this) {
    TransactionFilter.All -> true
    TransactionFilter.Spend -> transaction.countsAsSpend
    TransactionFilter.NotSpend -> !transaction.countsAsSpend
    TransactionFilter.ToReview -> transaction.needsReview
}

/**
 * Everything the Transactions tab shows: this month's transactions in one filter, by day.
 *
 * @property monthName "November", for "Not counted in November spend".
 * @property days the days that have something in the filter, newest first.
 */
data class TransactionsUiState(
    val filter: TransactionFilter,
    val monthName: String,
    val days: List<TransactionDay>,
)

/**
 * One day in the list.
 *
 * @property label "Today", "Yesterday" or "Sat, 21 Nov".
 * @property spentPaise that day's spend (refunds bring it down, even below zero), or null in the
 * "Not spend" filter, whose headers show the date alone.
 * @property rows the day's transactions in the filter, newest first.
 */
data class TransactionDay(
    val date: LocalDate,
    val label: String,
    val spentPaise: Long?,
    val rows: List<TransactionListItem>,
)

/**
 * One transaction row.
 *
 * @property subtitle "Groceries, ICICI ••7302": category, then account.
 * @property category picks the row's glyph.
 */
data class TransactionListItem(
    val id: Long,
    val title: String,
    val subtitle: String,
    val category: Category,
    val amount: DisplayAmount,
    val needsReview: Boolean,
)

/** Builds [TransactionsUiState]: the month [today] falls in, through [filter]. */
fun buildTransactionsUiState(
    transactions: List<LedgerTransaction>,
    filter: TransactionFilter,
    today: LocalDate,
): TransactionsUiState {
    val month = YearMonth.from(today)
    val thisMonth = transactions.filter { it.month == month }
    val days = thisMonth
        .groupBy { it.dateTime.toLocalDate() }
        .entries
        .sortedByDescending { it.key }
        // mapNotNull is map that drops the nulls: a day with nothing in the filter is left out.
        .mapNotNull { (date, dayTransactions) ->
            val shown = dayTransactions
                .filter { filter.includes(it) }
                .sortedByDescending { it.dateTime }
            if (shown.isEmpty()) {
                null
            } else {
                TransactionDay(
                    date = date,
                    label = dayLabel(date, today),
                    // The day's whole spend, even when the filter shows only some of its rows.
                    spentPaise = if (filter == TransactionFilter.NotSpend) {
                        null
                    } else {
                        dayTransactions.sumOf { it.spendPaise }
                    },
                    rows = shown.map { it.toListItem() },
                )
            }
        }
    return TransactionsUiState(filter = filter, monthName = monthName(today), days = days)
}

private fun LedgerTransaction.toListItem() = TransactionListItem(
    id = id,
    title = title,
    subtitle = "${category.label}, $accountLabel",
    category = category,
    amount = displayAmount(),
    needsReview = needsReview,
)
