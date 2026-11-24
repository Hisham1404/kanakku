package io.github.hisham1404.kanakku.ui.model

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The screens' figures, worked out from the sample ledger, against the design's data sheet.
 * Every value here is invented.
 */
class UiStateBuildersTest {

    private val today = LocalDate.of(2026, 11, 23)
    private val transactions = SampleTransactions

    @Test
    fun heroIsNovemberSpendLessRefunds() {
        val month = buildMonthSpend(transactions, SampleOctoberCumulative, today)
        assertEquals(4_384_260L, month.spentPaise)
        assertEquals("November", month.monthName)
        assertEquals("October", month.previousMonthName)
    }

    @Test
    fun paceComparesWithOctoberByTheSameDay() {
        val month = buildMonthSpend(transactions, SampleOctoberCumulative, today)
        assertEquals(4_460_000L, month.previousByTodayPaise)
        // ₹757.40 less: the pace line shows it in whole rupees, "₹757 less".
        assertEquals(-75_740L, month.paceDifferencePaise)
        assertEquals(75_740L, month.paceAmountPaise)
        assertEquals(Pace.Less, month.pace)
        assertEquals(5_488_000L, month.previousMonthTotalPaise)
    }

    @Test
    fun aGapUnderOneRupeeReadsAsTheSame() {
        // Last month 99 paise behind by the same day: in whole rupees the two read the same.
        val month = buildMonthSpend(transactions, SampleOctoberCumulative, today)
        val nearlyEqual = month.copy(previousByTodayPaise = month.spentPaise - 99)
        assertEquals(Pace.Same, nearlyEqual.pace)
        assertEquals(Pace.More, month.copy(previousByTodayPaise = month.spentPaise - 100).pace)
    }

    @Test
    fun noPaceWithoutLastMonth() {
        val month = buildMonthSpend(transactions, emptyList(), today)
        assertNull(month.paceDifferencePaise)
        assertNull(month.pace)
        assertNull(month.previousMonthTotalPaise)
    }

    @Test
    fun spendlineRunsFromDayOneToToday() {
        val line = buildMonthSpend(transactions, SampleOctoberCumulative, today).spendline
        assertEquals(23, line.currentMonthPaise.size)
        assertEquals(1_864_900L, line.currentMonthPaise.first())
        // 18 November: the Myntra refund brings the running total down.
        assertEquals(3_425_900L, line.currentMonthPaise[17])
        assertEquals(4_384_260L, line.currentMonthPaise.last())
        assertEquals(30, line.daysInMonth)
        assertEquals("Nov", line.monthShortName)
    }

    @Test
    fun homeListsWhoWaitsForReviewOldestFirst() {
        val home = buildHomeUiState(transactions, SampleCards, 6, SampleOctoberCumulative, today)
        val review = home.review!!
        assertEquals(3, review.count)
        assertEquals(listOf("Tanvi Naidu", "Hilltop Stores", "nimbus.pay@okexample"), review.titles)
        assertEquals(6, home.unknownMessageCount)
    }

    @Test
    fun homePutsTheOverdueCardFirst() {
        val bills = buildHomeUiState(transactions, SampleCards, 6, SampleOctoberCumulative, today).cardBills
        assertEquals(listOf("slice card ••6064", "ICICI card ••5518", "Edge+ card ••9142"), bills.map { it.label })
        assertEquals(CardBillStatus.Due(LocalDate.of(2026, 11, 21), daysOverdue = 2), bills[0].status)
        assertEquals(DisplayAmount.Rupees(431_000), bills[0].amount)
        assertEquals(CardBillStatus.Unbilled(LocalDate.of(2026, 12, 3)), bills[1].status)
        assertEquals(DisplayAmount.Rupees(543_950), bills[1].amount)
        assertEquals(DisplayAmount.Foreign("USD", 1_500), bills[2].amount)
    }

    @Test
    fun dayTotalsCountSpendLessRefunds() {
        val days = buildTransactionsUiState(transactions, TransactionFilter.All, today).days
        val totals = days.associate { it.label to it.spentPaise }
        assertEquals(207_170L, totals["Today"])
        assertEquals(425_240L, totals["Yesterday"])
        assertEquals(170_350L, totals["Sat, 21 Nov"])
        assertEquals(155_600L, totals["Fri, 20 Nov"])
        assertEquals(0L, totals["Thu, 19 Nov"])
        assertEquals(-129_900L, totals["Wed, 18 Nov"])
        assertEquals(0L, totals["Fri, 13 Nov"])
        assertEquals("Today", days.first().label)
        assertEquals(listOf("nimbus.pay@okexample", "SMS alert charges", "Hilltop Stores", "Rapido"), days.first().rows.map { it.title })
    }

    @Test
    fun rowsSayCategoryThenAccount() {
        val row = buildTransactionsUiState(transactions, TransactionFilter.All, today).days.first().rows[2]
        assertEquals("Groceries, ICICI ••7302", row.subtitle)
        assertEquals(DisplayAmount.Rupees(74_000), row.amount)
        assertTrue(row.needsReview)
    }

    @Test
    fun notSpendHoldsTransfersBillsInvestmentsIncomeAndForeignAmounts() {
        val state = buildTransactionsUiState(transactions, TransactionFilter.NotSpend, today)
        val rows = state.days.flatMap { it.rows }
        assertEquals(
            listOf("Zerodha", "ICICI card bill", "To SBI ••2649", "Starline Advisory", "Figma"),
            rows.map { it.title },
        )
        assertTrue(state.days.all { it.spentPaise == null })
        assertEquals(DisplayAmount.Rupees(18_500_000, AmountKind.In), rows[3].amount)
        assertEquals(DisplayAmount.Rupees(1_000_000, AmountKind.NotSpend), rows[0].amount)
        assertEquals(DisplayAmount.Foreign("USD", 1_500), rows[4].amount)
    }

    @Test
    fun spendHoldsRefundsButNotForeignAmounts() {
        val rows = buildTransactionsUiState(transactions, TransactionFilter.Spend, today).days.flatMap { it.rows }
        assertTrue(rows.any { it.title == "Myntra refund" && it.amount == DisplayAmount.Rupees(129_900, AmountKind.In) })
        assertTrue(rows.none { it.title == "Figma" || it.title == "Zerodha" })
        assertEquals(transactions.count { it.countsAsSpend }, rows.size)
    }

    @Test
    fun toReviewHoldsTheThreeWaiting() {
        val rows = buildTransactionsUiState(transactions, TransactionFilter.ToReview, today).days.flatMap { it.rows }
        assertEquals(listOf("nimbus.pay@okexample", "Hilltop Stores", "Tanvi Naidu"), rows.map { it.title })
    }

    @Test
    fun accountsAddUpWhatTheCardsOwe() {
        val accounts = buildAccountsUiState(SampleCards, SampleBankAccounts, today)
        assertEquals(1_466_190L, accounts.totalOwedPaise)
        assertEquals("slice card ••6064", accounts.cards.first().name)
        assertTrue(accounts.cards.first().isOverdue)
        assertEquals(2L, accounts.cards.first().daysOverdue)
        assertEquals(listOf(false, false), accounts.cards.drop(1).map { it.isOverdue })
        assertEquals(
            listOf("today, 9:14 am", "19 Nov, 6:02 pm", "yesterday, 8:40 pm"),
            accounts.bankAccounts.map { it.asOf },
        )
    }

    @Test
    fun insightsShowsTheTopFiveThenTheRest() {
        val insights = buildInsightsUiState(transactions, SampleOctoberCumulative, today, showAllCategories = false)
        assertEquals(
            listOf(Category.Rent, Category.Groceries, Category.Cash, Category.FoodAndDrinks, Category.Fuel),
            insights.topCategories.map { it.category },
        )
        assertEquals(3_407_690L, insights.topCategories.sumOf { it.amountPaise })
        assertEquals(10, insights.moreCategories.size)
        assertEquals(976_570L, insights.moreCategoriesPaise)
        // Shopping is ₹2,799 less the ₹1,299 refund; Transport comes before Entertainment at ₹840.
        assertEquals(CategorySpend(Category.Shopping, 150_000), insights.moreCategories.first())
        assertEquals(Category.Transport, insights.moreCategories[5].category)
        assertEquals(Category.Entertainment, insights.moreCategories[6].category)
        assertEquals(1_800_000L, insights.largestCategoryPaise)
    }

    @Test
    fun insightsListsWhatIsNotCounted() {
        val insights = buildInsightsUiState(transactions, SampleOctoberCumulative, today, showAllCategories = false)
        assertEquals(
            listOf(
                NotCountedTotal(NotCountedKind.Income, 18_500_000),
                NotCountedTotal(NotCountedKind.SelfTransfers, 2_500_000),
                NotCountedTotal(NotCountedKind.CardBills, 2_154_000),
                NotCountedTotal(NotCountedKind.Investments, 1_000_000),
            ),
            insights.notCounted,
        )
    }

    @Test
    fun categoryBarsScaleFromTheBiggestWithAFloor() {
        // The board: 288 wide for Rent, 140 for Groceries, 48 for Cash, the 40 floor for Fuel.
        assertEquals(288, categoryBarWidth(288, 40, 1_800_000, 1_800_000))
        assertEquals(140, categoryBarWidth(288, 40, 873_840, 1_800_000))
        assertEquals(48, categoryBarWidth(288, 40, 300_000, 1_800_000))
        assertEquals(40, categoryBarWidth(288, 40, 200_000, 1_800_000))
        assertEquals(40, categoryBarWidth(288, 40, 0, 0))
    }
}
