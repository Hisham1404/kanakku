package io.github.hisham1404.kanakku.ui.model

import java.time.LocalDate
import java.time.YearMonth

/** How many categories Insights lists before its "10 more" row (the Insights board). */
const val TOP_CATEGORY_COUNT = 5

/**
 * Everything the Insights tab shows: the month against last month, spend by category, and what
 * was not counted in spend.
 *
 * @property topCategories the biggest categories, biggest first.
 * @property moreCategories the rest, behind the "10 more" row, biggest first.
 * @property showAllCategories true when the "more" row is open and lists [moreCategories].
 * @property notCounted money that moved but is not spend, in a fixed order; empty kinds left out.
 */
data class InsightsUiState(
    val monthSpend: MonthSpend,
    val topCategories: List<CategorySpend>,
    val moreCategories: List<CategorySpend>,
    val showAllCategories: Boolean,
    val notCounted: List<NotCountedTotal>,
) {
    /** What the categories behind the "more" row add up to. */
    val moreCategoriesPaise: Long get() = moreCategories.sumOf { it.amountPaise }

    /** The biggest category's spend: its bar is the longest, and the others scale from it. */
    val largestCategoryPaise: Long get() = topCategories.firstOrNull()?.amountPaise ?: 0
}

/** One category's spend this month, refunds taken off. */
data class CategorySpend(val category: Category, val amountPaise: Long)

/** The kinds of money that moved but are not spend (CLAUDE.md rule 6). */
enum class NotCountedKind {
    Income,
    SelfTransfers,
    CardBills,
    Investments,

    /** Spend you left out yourself, with "Counted in spend" turned off. */
    LeftOut,
}

/** One "Not counted in spend" row. */
data class NotCountedTotal(val kind: NotCountedKind, val amountPaise: Long)

/** Builds [InsightsUiState] for the month [today] falls in. */
fun buildInsightsUiState(
    transactions: List<LedgerTransaction>,
    previousMonthCumulative: List<Long>,
    today: LocalDate,
    showAllCategories: Boolean,
): InsightsUiState {
    val month = YearMonth.from(today)
    val thisMonth = transactions.filter { it.month == month }
    val categories = thisMonth
        .filter { it.countsAsSpend }
        .groupBy { it.category }
        .map { (category, spends) -> CategorySpend(category, spends.sumOf { it.spendPaise }) }
        // A category whose refunds match its spend has nothing to show.
        .filter { it.amountPaise > 0 }
        // Biggest first; equal amounts keep the categories' usual order.
        .sortedWith(
            compareByDescending<CategorySpend> { it.amountPaise }.thenBy { it.category.ordinal },
        )
    // `a to b` makes a pair, like a two-item tuple; the lambda below unpacks it again.
    val notCounted = listOf(
        NotCountedKind.Income to TransactionKind.Income,
        NotCountedKind.SelfTransfers to TransactionKind.SelfTransfer,
        NotCountedKind.CardBills to TransactionKind.CardBill,
        NotCountedKind.Investments to TransactionKind.Investment,
    ).mapNotNull { (rowKind, transactionKind) ->
        val total = thisMonth.filter { it.kind == transactionKind }.sumOf { it.amountPaise ?: 0L }
        if (total == 0L) null else NotCountedTotal(rowKind, total)
    }
    // What the spend you left out would have added: spends up, refunds down.
    val leftOut = thisMonth
        .filter { it.excludedFromSpend }
        .sumOf { it.copy(excludedFromSpend = false).spendPaise }
    val notCountedWithLeftOut =
        if (leftOut > 0) notCounted + NotCountedTotal(NotCountedKind.LeftOut, leftOut) else notCounted
    return InsightsUiState(
        monthSpend = buildMonthSpend(transactions, previousMonthCumulative, today),
        topCategories = categories.take(TOP_CATEGORY_COUNT),
        moreCategories = categories.drop(TOP_CATEGORY_COUNT),
        showAllCategories = showAllCategories,
        notCounted = notCountedWithLeftOut,
    )
}

/**
 * How wide a category's bar is (the Insights board): the biggest category's bar is [maxWidth]
 * and the others scale from it, rounded to the nearest pixel, but never below [minWidth], so
 * the glyph always sits on a bar. Whole numbers only, so no money passes through a Float.
 */
fun categoryBarWidth(maxWidth: Int, minWidth: Int, amountPaise: Long, largestPaise: Long): Int {
    if (largestPaise <= 0) return minWidth
    val share = maxWidth.toLong() * amountPaise.coerceIn(0, largestPaise)
    // Adding half the divisor before dividing rounds to the nearest whole pixel.
    val scaled = (share + largestPaise / 2) / largestPaise
    return scaled.toInt().coerceIn(minWidth, maxOf(minWidth, maxWidth))
}
