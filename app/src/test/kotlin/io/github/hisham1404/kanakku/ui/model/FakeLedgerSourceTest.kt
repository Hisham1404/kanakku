package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.ledger.LeftOut
import io.github.hisham1404.kanakku.parser.ledger.ReviewReason
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The in-memory ledger's changes, and its invented evidence. `runTest` runs a test that calls
 * suspend functions; `first()` takes the current value of a stream.
 */
class FakeLedgerSourceTest {

    private val ledger = FakeLedgerSource()
    private val today = LocalDate.of(2026, 11, 23)

    @Test
    fun confirmingTakesATransactionOutOfReview() = runTest {
        ledger.confirmCategory(ids = listOf(3), categoryKey = Categories.GROCERIES, always = true)

        val all = ledger.transactions.first()
        val hilltop = all.single { it.id == 3L }
        assertFalse(hilltop.needsReview)
        assertEquals(CategoryReason.ChosenByYou, hilltop.reason)
        assertEquals(2, all.count { it.needsReview })
    }

    @Test
    fun leavingASpendOutMovesItToNotCounted() = runTest {
        val before = buildInsightsUiState(ledger.transactions.first(), Categories.DEFAULT, emptyList(), today, false)

        ledger.setCountedInSpend(transactionId = 7, counted = false)

        val all = ledger.transactions.first()
        val riverside = all.single { it.id == 7L }
        assertFalse(riverside.counting.countsInSpend)
        assertEquals(0L, riverside.counting.spendPaise)
        val after = buildInsightsUiState(all, Categories.DEFAULT, emptyList(), today, false)
        assertEquals(
            before.monthSpend.spentPaise - 1_38_550,
            after.monthSpend.spentPaise,
        )
        assertEquals(
            NotCountedTotal(NotCountedKind.LeftOut, 1_38_550),
            after.notCounted.last(),
        )
    }

    @Test
    fun aCashSpendLeadsTheListWithNoSms() = runTest {
        val at = LocalDateTime.of(2026, 11, 23, 13, 30)
        val id = ledger.addCashSpend(amountPaise = 24_000, categoryKey = Categories.FOOD, at = at)

        val first = ledger.transactions.first().first()
        assertEquals(id, first.id)
        assertEquals(33L, id)
        assertEquals("Cash", first.accountLabel)
        assertEquals(24_000L, first.amountPaise)
        assertTrue(first.counting.countsInSpend)
        assertNull(first.sms)
    }

    @Test
    fun notMoneyLeavesTheQueueAndKeepStopsAsking() = runTest {
        assertEquals(6, ledger.unknownMessageCount.first())

        ledger.markNotMoney(messageId = 6)
        ledger.keepMessage(messageId = 1)

        val messages = ledger.unknownMessages.first()
        assertEquals(5, messages.size)
        assertTrue(messages.single { it.id == 1L }.kept)
        assertEquals(4, ledger.unknownMessageCount.first())
    }

    @Test
    fun everySampleTransactionKeepsItsSms() {
        // CLAUDE.md rule 4: every transaction read from an SMS keeps it.
        assertTrue(SampleTransactions.all { it.sms != null })
        val riverside = SampleTransactions.single { it.id == 7L }.sms!!
        assertEquals("VM-ICICIT", riverside.sender)
        assertEquals("ICICI card", riverside.templateName)
        assertEquals(3, riverside.templateVersion)
        assertTrue(riverside.body.startsWith("INR 1,385.50 spent using ICICI Bank Card XX5518"))
    }

    @Test
    fun onlyInventedNumbersInTheSampleMessages() {
        // Long digit runs could be real reference or phone numbers. Only the data sheet's two
        // placeholder phone numbers may appear.
        val allowed = setOf("1800000000", "9000000000")
        val bodies = SampleTransactions.mapNotNull { it.sms?.body } + SampleUnknownMessages.map { it.body }
        val longNumbers = bodies.flatMap { body -> Regex("\\d{6,}").findAll(body).map { it.value }.toList() }
        assertTrue(longNumbers.all { it in allowed }, "Unexpected numbers: ${longNumbers - allowed}")
    }

    @Test
    fun theDetailScreenReadsTheBoardsWords() {
        val riverside = buildTransactionDetailUiState(SampleTransactions.single { it.id == 7L }, Categories.DEFAULT)
        assertEquals("Saturday 21 November, 8:42 pm", riverside.dateTimeText)
        assertEquals("ICICI Bank Credit Card ••5518", riverside.transaction.accountName)
        assertEquals("November", riverside.monthName)
        assertEquals("21 Nov, 8:42 pm", riverside.smsTimeText)
        assertEquals(SpendCounting.YourChoice(counted = true), riverside.counting)
        assertTrue(riverside.canChangeCategory)

        val toSbi = buildTransactionDetailUiState(SampleTransactions.single { it.id == 16L }, Categories.DEFAULT)
        assertEquals(SpendCounting.NotSpend, toSbi.counting)
        assertEquals("SBI ••2649", toSbi.transaction.linkedAccountLabel)
        assertFalse(toSbi.canChangeCategory)

        val figma = buildTransactionDetailUiState(SampleTransactions.single { it.id == 19L }, Categories.DEFAULT)
        assertEquals(SpendCounting.NoRupeeAmount, figma.counting)
    }

    @Test
    fun unknownRowsShowATimeOnlyForToday() {
        val rows = buildUnknownMessageRows(SampleUnknownMessages, today)
        assertEquals("Today, 7:58 am", rows[0].whenText)
        assertEquals("Sat, 21 Nov", rows[1].whenText)
        assertEquals("Wed, 11 Nov", rows.last().whenText)
    }

    @Test
    fun theCategoriesAreTheParsersListInItsOrder() = runTest {
        assertEquals(Categories.DEFAULT, ledger.categories.first())
    }

    @Test
    fun theMonthPickerOffersTheMonthsWithDataNewestFirst() = runTest {
        assertEquals(listOf(YearMonth.of(2026, 11), YearMonth.of(2026, 10)), ledger.months.first())
    }

    @Test
    fun oneAnswerFilesThePayeesOtherRowsThroughYourEarlierChoice() = runTest {
        // Rapido is rows 4, 20 and 29. Row 20 was set by hand first, so it keeps its category.
        ledger.confirmCategory(ids = listOf(20), categoryKey = Categories.OTHER, always = false)
        ledger.confirmCategory(ids = listOf(4), categoryKey = Categories.TRAVEL, always = false)

        val all = ledger.transactions.first().associateBy { it.id }
        assertEquals(Categories.TRAVEL, all.getValue(4).category?.key)
        assertEquals(CategoryReason.ChosenByYou, all.getValue(4).reason)
        assertEquals(Categories.TRAVEL, all.getValue(29).category?.key)
        assertEquals(CategoryReason.YourEarlierChoice(chosenOn = today), all.getValue(29).reason)
        assertEquals(Categories.OTHER, all.getValue(20).category?.key)
        assertEquals(CategoryReason.ChosenByYou, all.getValue(20).reason)
        // Ola is another payee: its row stays where the merchant list put it.
        assertEquals(Categories.TRANSPORT, all.getValue(8).category?.key)
        assertEquals(CategoryReason.MerchantList, all.getValue(8).reason)
    }

    @Test
    fun aPayeesRowsShareOneKeySoReviewAsksOnce() {
        // Rapido is rows 4, 20 and 29, and Ola is row 8 (decision 18). The ATM withdrawal, row 23,
        // names no payee, so it is a question of its own.
        val byId = SampleTransactions.associateBy { it.id }
        val rapido = listOf(4L, 20L, 29L).map { byId.getValue(it).payeeKey }.distinct()
        val ola = byId.getValue(8).payeeKey
        assertEquals(1, rapido.size)
        assertNotNull(rapido.single())
        assertNotNull(ola)
        assertTrue(ola != rapido.single())
        assertNull(byId.getValue(23).payeeKey)
    }

    @Test
    fun aRowYouLeaveOutStopsWaitingAndComesBackWhenCounted() = runTest {
        ledger.setCountedInSpend(transactionId = 3, counted = false)
        val leftOut = ledger.transactions.first().single { it.id == 3L }
        assertEquals(LeftOut.BY_YOU, leftOut.counting.leftOut)
        assertFalse(leftOut.needsReview)

        ledger.setCountedInSpend(transactionId = 3, counted = true)
        val counted = ledger.transactions.first().single { it.id == 3L }
        assertNull(counted.counting.leftOut)
        assertEquals(setOf(ReviewReason.CATEGORY), counted.review)
    }

    @Test
    fun withCashWithdrawalsOffTheAtmRowIsNotSpend() = runTest {
        val cashOff = FakeLedgerSource(countCashWithdrawals = false)
        val all = cashOff.transactions.first()
        val atm = all.single { it.id == 23L }

        assertTrue(atm.counting.counts)
        assertFalse(atm.counting.countsInSpend)
        assertEquals(DisplayAmount.Rupees(3_00_000, AmountKind.NotSpend), atm.displayAmount())
        assertEquals(4_384_260L - 3_00_000, buildMonthSpend(all, SampleOctoberCumulative, today).spentPaise)
        // Its switch is off, and turning it on counts it (a "counted" you set wins over the setting).
        assertEquals(SpendCounting.YourChoice(counted = false), buildTransactionDetailUiState(atm, Categories.DEFAULT).counting)
        cashOff.setCountedInSpend(transactionId = 23, counted = true)
        assertEquals(3_00_000L, cashOff.transactions.first().single { it.id == 23L }.counting.spendPaise)
    }

    @Test
    fun markPaidPaysTheCardsLastBillTodayAndUndoMakesItDueAgain() = runTest {
        // The slice card's ₹4,310 bill is due; ₹4,912.40 is not billed yet.
        ledger.setLastBillPaid(cardId = 2, paid = true)
        val paid = ledger.cards.first().single { it.id == 2L }
        assertEquals(LastBill.Paid(4_310_00, today), paid.lastBill)
        assertEquals(4_912_40L, paid.owedPaise)

        ledger.setLastBillPaid(cardId = 2, paid = false)
        val due = ledger.cards.first().single { it.id == 2L }
        assertEquals(LastBill.Due(4_310_00, null), due.lastBill)
        assertEquals(9_222_40L, due.owedPaise)
    }
}
