package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.categories.Category
import io.github.hisham1404.kanakku.parser.ledger.Kind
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

/**
 * One category's spend this month, refunds taken off.
 *
 * @property category the category, or null for the payments no layer could place yet.
 */
data class CategorySpend(val category: Category?, val amountPaise: Long) {
    /** The row's words and glyph: the category, or "Uncategorised". */
    val label: CategoryLabel
        get() = if (category != null) CategoryLabel.Named(category) else CategoryLabel.Uncategorised
}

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

/**
 * Builds [InsightsUiState] for [month]: the month [today] falls in, or a past month you picked
 * (decision 17).
 *
 * @param categories the category list, in the app's order: equal amounts keep it.
 * @param previousMonthCumulative the running spend of the month before [month].
 */
fun buildInsightsUiState(
    transactions: List<LedgerTransaction>,
    categories: List<Category>,
    previousMonthCumulative: List<Long>,
    today: LocalDate,
    showAllCategories: Boolean,
    month: YearMonth = YearMonth.from(today),
): InsightsUiState {
    val thisMonth = transactions.filter { it.month == month }
    // Where each category comes in the list; one not in it, and "Uncategorised", come after.
    val listOrder = categories.withIndex().associate { (index, category) -> category.key to index }
    val bySpend = thisMonth
        .filter { it.counting.countsInSpend }
        .groupBy { it.category?.key }
        .map { (_, spends) -> CategorySpend(spends.first().category, spends.sumOf { it.counting.spendPaise }) }
        // A category whose refunds match its spend has nothing to show.
        .filter { it.amountPaise > 0 }
        // Biggest first; equal amounts keep the categories' usual order.
        .sortedWith(
            compareByDescending<CategorySpend> { it.amountPaise }
                .thenBy { listOrder[it.category?.key] ?: Int.MAX_VALUE },
        )
    // Money that moved but is not spend, from the rows that count: a duplicate set aside, or a row
    // whose card or account is not added, adds to no sum (decision 40). A transfer or a card bill
    // adds its amount once, though both its sides are rows (Counting.notSpendPaise).
    val notCountedTotals = thisMonth
        .filter { it.counting.notSpendPaise != 0L }
        .mapNotNull { transaction ->
            notCountedKind(transaction.kind)?.let { kind -> kind to transaction.counting.notSpendPaise }
        }
        // `a to b` makes a pair; groupBy then keeps each pair's second half under its first.
        .groupBy({ it.first }, { it.second })
    val notCounted = NotCountedKind.entries.mapNotNull { kind ->
        val total = notCountedTotals[kind]?.sum() ?: 0L
        if (total == 0L) null else NotCountedTotal(kind, total)
    }
    // What the spend you left out would have added: spends up, refunds down.
    val leftOut = thisMonth.sumOf { it.counting.leftOutByYouPaise }
    val notCountedWithLeftOut =
        if (leftOut > 0) notCounted + NotCountedTotal(NotCountedKind.LeftOut, leftOut) else notCounted
    return InsightsUiState(
        monthSpend = buildMonthSpend(transactions, previousMonthCumulative, today, month),
        topCategories = bySpend.take(TOP_CATEGORY_COUNT),
        moreCategories = bySpend.drop(TOP_CATEGORY_COUNT),
        showAllCategories = showAllCategories,
        notCounted = notCountedWithLeftOut,
    )
}

/**
 * The "Not counted in spend" row for money of [kind], or null for the kinds that count as spend.
 * `when` names every kind, so a new kind must choose its row here (decision 6).
 */
private fun notCountedKind(kind: Kind): NotCountedKind? = when (kind) {
    Kind.INCOME -> NotCountedKind.Income
    Kind.SELF_TRANSFER -> NotCountedKind.SelfTransfers
    Kind.CARD_PAYMENT -> NotCountedKind.CardBills
    Kind.INVESTMENT -> NotCountedKind.Investments
    Kind.SPEND, Kind.REFUND, Kind.FEE, Kind.CASH_WITHDRAWAL -> null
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
