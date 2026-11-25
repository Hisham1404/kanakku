package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.LedgerEntry
import io.github.hisham1404.kanakku.parser.ledger.LedgerRow
import io.github.hisham1404.kanakku.parser.ledger.LeftOut
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        // The screen joins the two: "Groceries, ICICI ••7302".
        val row = buildTransactionsUiState(transactions, TransactionFilter.All, today).days.first().rows[2]
        assertEquals(CategoryLabel.Named(category(Categories.GROCERIES)), row.category)
        assertEquals("ICICI ••7302", row.accountLabel)
        assertEquals(DisplayAmount.Rupees(74_000), row.amount)
        assertTrue(row.needsReview)
    }

    @Test
    fun rowsOfAKindWithNoCategoryNameTheirKind() {
        val rows = buildTransactionsUiState(transactions, TransactionFilter.All, today).days
            .flatMap { it.rows }
            .associateBy { it.title }
        assertEquals(CategoryLabel.Uncategorised, rows.getValue("nimbus.pay@okexample").category)
        assertEquals(CategoryLabel.Named(category(Categories.FEES)), rows.getValue("SMS alert charges").category)
        assertEquals(CategoryLabel.OfKind(Kind.INCOME), rows.getValue("Starline Advisory").category)
        assertEquals(CategoryLabel.OfKind(Kind.SELF_TRANSFER), rows.getValue("To SBI ••2649").category)
    }

    @Test
    fun listsLeaveOutRowsTheyMustNotShow() {
        // Today's Rapido as a sure duplicate the pipeline set aside (decision 40): no list shows it.
        val withDuplicate = transactions.map {
            if (it.id == 4L) it.copy(counting = Counting(LeftOut.DUPLICATE, showsInLists = false, spendPaise = 0, leftOutByYouPaise = 0)) else it
        }
        val day = buildTransactionsUiState(withDuplicate, TransactionFilter.All, today).days.first()
        assertEquals(listOf("nimbus.pay@okexample", "SMS alert charges", "Hilltop Stores"), day.rows.map { it.title })
        assertEquals(207_170L - 16_400, day.spentPaise)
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
        assertEquals(transactions.count { it.counting.countsInSpend }, rows.size)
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
        val insights = buildInsightsUiState(transactions, Categories.DEFAULT, SampleOctoberCumulative, today, showAllCategories = false)
        assertEquals(
            listOf(Categories.RENT, Categories.GROCERIES, Categories.CASH, Categories.FOOD, Categories.FUEL),
            insights.topCategories.map { it.category?.key },
        )
        assertEquals(3_407_690L, insights.topCategories.sumOf { it.amountPaise })
        assertEquals(10, insights.moreCategories.size)
        assertEquals(976_570L, insights.moreCategoriesPaise)
        // Shopping is ₹2,799 less the ₹1,299 refund; Transport comes before Entertainment at ₹840.
        assertEquals(CategorySpend(category(Categories.SHOPPING), 150_000), insights.moreCategories.first())
        assertEquals(Categories.TRANSPORT, insights.moreCategories[5].category?.key)
        assertEquals(Categories.ENTERTAINMENT, insights.moreCategories[6].category?.key)
        assertEquals(1_800_000L, insights.largestCategoryPaise)
    }

    @Test
    fun insightsListsWhatIsNotCounted() {
        val insights = buildInsightsUiState(transactions, Categories.DEFAULT, SampleOctoberCumulative, today, showAllCategories = false)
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

    /**
     * How [transaction] counts once its account is not added (decision 26), worked out by the
     * ledger's own rules ([counting]), as the app works it out.
     */
    private fun countingWhenNotAdded(transaction: LedgerTransaction): Counting {
        val entry = LedgerEntry(
            id = transaction.id,
            rawSmsId = transaction.id,
            bank = null,
            accountId = null,
            accountType = null,
            accountDigits = null,
            amountPaise = transaction.amountPaise ?: 0,
            direction = Direction.CREDIT,
            kind = transaction.kind,
            date = transaction.dateTime.toLocalDate(),
            receivedAt = transaction.dateTime.atZone(IST).toInstant(),
        )
        val row = LedgerRow(entry, transaction.kindReason, kindSure = true, notAdded = true)
        return counting(row, linked = null, countCashWithdrawals = true)
    }

    @Test
    fun notCountedLeavesOutRowsThatCountNowhere() {
        // Starline Advisory's account is not added (decision 26): its income adds to no sum.
        val notAdded = transactions.map { if (it.id == 17L) it.copy(counting = countingWhenNotAdded(it)) else it }
        assertEquals(LeftOut.NOT_ADDED, notAdded.single { it.id == 17L }.counting.leftOut)
        val insights = buildInsightsUiState(notAdded, Categories.DEFAULT, SampleOctoberCumulative, today, showAllCategories = false)
        assertEquals(
            listOf(NotCountedKind.SelfTransfers, NotCountedKind.CardBills, NotCountedKind.Investments),
            insights.notCounted.map { it.kind },
        )
    }

    @Test
    fun feesAndCashKeepTheSpendActionsAndTheSwitch() {
        fun detail(id: Long) = buildTransactionDetailUiState(transactions.single { it.id == id }, Categories.DEFAULT)
        // SMS alert charges (a fee) and the ATM withdrawal.
        for (id in listOf(2L, 23L)) {
            val state = detail(id)
            assertTrue(state.offersSpendActions)
            assertTrue(state.canChangeCategory)
            assertEquals(SpendCounting.YourChoice(counted = true), state.counting)
        }
        val refund = detail(13)
        assertFalse(refund.offersSpendActions)
        assertEquals(SpendCounting.YourChoice(counted = true), refund.counting)
        assertFalse(detail(16).offersSpendActions)
        // "Change" offers every category but Cash, which only cash withdrawals take.
        assertEquals(Categories.DEFAULT.filter { it.key != Categories.CASH }, detail(7).categories)
    }

    @Test
    fun theCashSheetOffersItsFiveCategories() {
        assertEquals(
            listOf(Categories.FOOD, Categories.TRANSPORT, Categories.GROCERIES, Categories.PEOPLE, Categories.OTHER),
            cashChips(Categories.DEFAULT).map { it.key },
        )
        assertEquals(Categories.FOOD, QuickAddUiState().categoryKey)
        // A key the list does not have is left out.
        assertEquals(
            listOf(Categories.FOOD),
            cashChips(listOf(category(Categories.FUEL), category(Categories.FOOD))).map { it.key },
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

    @Test
    fun aBillWithNoDueDateIsDueButNeverOverdue() {
        // A bill whose SMS gave no due date, on a card with no due day (decision 26).
        val noDueDate = SampleCards.first().copy(lastBill = LastBill.Due(431_000, dueOn = null))

        val home = buildHomeUiState(transactions, listOf(noDueDate), 6, SampleOctoberCumulative, today).cardBills.single()
        assertEquals(CardBillStatus.Due(dueOn = null, daysOverdue = null), home.status)
        assertEquals(DisplayAmount.Rupees(431_000), home.amount)

        val card = buildAccountsUiState(listOf(noDueDate), emptyList(), today).cards.single()
        assertNull(card.daysOverdue)
        assertFalse(card.isOverdue)
    }

    @Test
    fun noStatementDayAndNoBalanceAreNotMadeUp() {
        val noStatementDay = SampleCards.first().copy(nextStatementOn = null)
        val home = buildHomeUiState(transactions, listOf(noStatementDay), 6, SampleOctoberCumulative, today).cardBills.single()
        assertEquals(CardBillStatus.Unbilled(statementOn = null), home.status)
        assertNull(buildAccountsUiState(listOf(noStatementDay), emptyList(), today).cards.single().nextStatementOn)

        val noBalance = BankAccount(id = 4, fullName = "Old SBI ••777", balancePaise = null, balanceAsOf = null)
        val bank = buildAccountsUiState(emptyList(), listOf(noBalance), today).bankAccounts.single()
        assertNull(bank.balancePaise)
        assertNull(bank.asOf)
    }
}
