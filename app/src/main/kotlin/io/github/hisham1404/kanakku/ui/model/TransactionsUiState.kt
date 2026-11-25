package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.ledger.LeftOut
import io.github.hisham1404.kanakku.ui.format.dayLabel
import io.github.hisham1404.kanakku.ui.format.monthLabel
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

/**
 * True when [transaction] belongs in this filter's list. Spend is what changes the month's spend
 * ([Counting.countsInSpend], decision 40), and everything else is not spend.
 */
fun TransactionFilter.includes(transaction: LedgerTransaction): Boolean = when (this) {
    TransactionFilter.All -> true
    TransactionFilter.Spend -> transaction.counting.countsInSpend
    TransactionFilter.NotSpend -> !transaction.counting.countsInSpend
    TransactionFilter.ToReview -> transaction.needsReview
}

/**
 * Everything the Transactions tab shows: one month's transactions in one filter, by day. Rows the
 * lists must not show ([Counting.showsInLists] false, decision 40) are left out.
 *
 * @property monthName "November", for "Not counted in November spend".
 * @property isPastMonth true when it shows a past month picked on Home or Insights (decision 17),
 * which the list then names at its top.
 * @property days the days that have something in the filter, newest first.
 */
data class TransactionsUiState(
    val filter: TransactionFilter,
    val monthName: String,
    val days: List<TransactionDay>,
    val isPastMonth: Boolean = false,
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
 * One transaction row. Its second line is the category, then the account: "Groceries, ICICI
 * ••7302". The screen puts the two together, since "Uncategorised" and a kind's name come from
 * strings.xml.
 *
 * @property category the first half of the second line, and what picks the row's glyph.
 * @property accountLabel the second half: the account's short label.
 * @property leftOut why the row counts nowhere, or null when it counts. The lists show only rows
 * left out by you ([LeftOut.BY_YOU]) or whose card or account is not added ([LeftOut.NOT_ADDED]):
 * muted, with the reason in place of the category (decision 40).
 */
data class TransactionListItem(
    val id: Long,
    val title: String,
    val category: CategoryLabel,
    val accountLabel: String,
    val amount: DisplayAmount,
    val needsReview: Boolean,
    val leftOut: LeftOut? = null,
)

/**
 * Builds [TransactionsUiState]: [month] through [filter]. [month] is the month [today] falls in,
 * or a past month picked on Home or Insights (decision 17).
 */
fun buildTransactionsUiState(
    transactions: List<LedgerTransaction>,
    filter: TransactionFilter,
    today: LocalDate,
    month: YearMonth = YearMonth.from(today),
): TransactionsUiState {
    val thisMonth = transactions.filter { it.month == month && it.counting.showsInLists }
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
                        dayTransactions.sumOf { it.counting.spendPaise }
                    },
                    rows = shown.map { it.toListItem() },
                )
            }
        }
    return TransactionsUiState(
        filter = filter,
        monthName = monthLabel(month, today),
        days = days,
        isPastMonth = month < YearMonth.from(today),
    )
}

private fun LedgerTransaction.toListItem() = TransactionListItem(
    id = id,
    title = title,
    category = categoryLabel,
    accountLabel = accountLabel,
    amount = displayAmount(),
    needsReview = needsReview,
    leftOut = counting.leftOut,
)
