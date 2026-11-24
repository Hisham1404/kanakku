package io.github.hisham1404.kanakku.ui.model

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        ledger.confirmCategory(transactionId = 3, category = Category.Groceries, remember = true)

        val all = ledger.transactions.first()
        val hilltop = all.single { it.id == 3L }
        assertFalse(hilltop.needsReview)
        assertEquals(CategoryReason.ChosenByYou, hilltop.reason)
        assertEquals(2, all.count { it.needsReview })
    }

    @Test
    fun leavingASpendOutMovesItToNotCounted() = runTest {
        val before = buildInsightsUiState(ledger.transactions.first(), emptyList(), today, false)

        ledger.setCountedInSpend(transactionId = 7, counted = false)

        val all = ledger.transactions.first()
        val riverside = all.single { it.id == 7L }
        assertFalse(riverside.countsAsSpend)
        assertEquals(0L, riverside.spendPaise)
        val after = buildInsightsUiState(all, emptyList(), today, false)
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
        val id = ledger.addCashSpend(amountPaise = 24_000, category = Category.FoodAndDrinks, at = at)

        val first = ledger.transactions.first().first()
        assertEquals(id, first.id)
        assertEquals(33L, id)
        assertEquals("Cash", first.accountLabel)
        assertEquals(24_000L, first.amountPaise)
        assertTrue(first.countsAsSpend)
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
        val riverside = buildTransactionDetailUiState(SampleTransactions.single { it.id == 7L })
        assertEquals("Saturday 21 November, 8:42 pm", riverside.dateTimeText)
        assertEquals("ICICI Bank Credit Card ••5518", riverside.transaction.accountName)
        assertEquals("November", riverside.monthName)
        assertEquals("21 Nov, 8:42 pm", riverside.smsTimeText)
        assertEquals(SpendCounting.YourChoice(counted = true), riverside.counting)
        assertTrue(riverside.canChangeCategory)

        val toSbi = buildTransactionDetailUiState(SampleTransactions.single { it.id == 16L })
        assertEquals(SpendCounting.NotSpend, toSbi.counting)
        assertEquals("SBI ••2649", toSbi.transaction.linkedAccountLabel)
        assertFalse(toSbi.canChangeCategory)

        val figma = buildTransactionDetailUiState(SampleTransactions.single { it.id == 19L })
        assertEquals(SpendCounting.NoRupeeAmount, figma.counting)
    }

    @Test
    fun unknownRowsShowATimeOnlyForToday() {
        val rows = buildUnknownMessageRows(SampleUnknownMessages, today)
        assertEquals("Today, 7:58 am", rows[0].whenText)
        assertEquals("Sat, 21 Nov", rows[1].whenText)
        assertEquals("Wed, 11 Nov", rows.last().whenText)
    }
}
