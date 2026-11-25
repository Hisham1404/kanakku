package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.ICICI_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SBI_SAVINGS
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Decision 40: the one rule for what counts in spend, and the one for what lists show. Every amount is invented. */
class CountingTest {
    /** A ₹500 spend on the SBI savings account. */
    private val spend = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND).asRow()

    /** A ₹2,000 cash withdrawal from the SBI savings account. */
    private val withdrawal = entry(2, SBI_SAVINGS, Direction.DEBIT, Kind.CASH_WITHDRAWAL, amountPaise = 200_000, channel = Channel.ATM).asRow()

    /** [spend] as the pipeline sets aside a sure duplicate: the alert it repeats counts the money. */
    private val duplicate = spend.copy(
        entry = spend.entry.copy(id = 3, excluded = true),
        duplicate = DuplicateMatch(1, "The same reference, amount and day as an earlier alert"),
    )

    private fun ByHand.on(row: LedgerRow) = row.copy(byHand = this)

    @Test
    fun `a row counts unless the pipeline or you left it out, and each reason has its words`() {
        assertNull(leftOut(spend))
        assertTrue(counts(spend))
        assertEquals(LeftOut.DUPLICATE, leftOut(duplicate))
        assertEquals(LeftOut.BY_YOU, leftOut(ByHand(counted = false).on(spend)))
        assertEquals(LeftOut.NOT_ADDED, leftOut(spend.copy(notAdded = true)))
        assertEquals(LeftOut.KEPT_ASIDE, leftOut(spend.copy(entry = spend.entry.copy(excluded = true), keptAside = true)))
        assertEquals("Card or account not added", LeftOut.NOT_ADDED.reason)
        assertEquals("You said this does not count", LeftOut.BY_YOU.reason)
    }

    @Test
    fun `lists hide sure duplicates and rows kept set aside, and show a row left out by you or not added, muted`() {
        val keptAside = spend.copy(entry = spend.entry.copy(excluded = true), keptAside = true)
        assertTrue(showsInLists(spend))
        assertFalse(showsInLists(duplicate))
        assertFalse(showsInLists(keptAside))
        assertFalse(showsInLists(ByHand(counted = true).on(keptAside)), "A row kept set aside stays hidden, whatever you said")
        assertTrue(showsInLists(ByHand(counted = false).on(spend)))
        assertTrue(showsInLists(spend.copy(notAdded = true)))
        assertTrue(showsInLists(ByHand(counted = true).on(duplicate)), "A duplicate you counted is a payment of its own")
    }

    @Test
    fun `not counted by you leaves any row out of spend`() {
        val refund = entry(4, ICICI_CARD, Direction.CREDIT, Kind.REFUND, amountPaise = 20_000).asRow()
        for (row in listOf(spend, withdrawal, refund)) {
            assertEquals(0L, spendPaise(ByHand(counted = false).on(row), null, countCashWithdrawals = true), "${row.entry.kind}")
            assertFalse(counts(ByHand(counted = false).on(row)))
        }
    }

    @Test
    fun `counted by you counts a duplicate the pipeline set aside, and keeps its duplicate record`() {
        val counted = ByHand(counted = true).on(duplicate)
        assertTrue(counts(counted))
        assertEquals(50_000L, spendPaise(counted, null, countCashWithdrawals = true))
        assertEquals(duplicate.duplicate, counted.duplicate)
        assertEquals(0L, spendPaise(duplicate, null, countCashWithdrawals = true), "Not counted by you, it adds nothing")
    }

    @Test
    fun `counted by you counts a cash withdrawal while the cash switch is off`() {
        assertEquals(0L, spendPaise(withdrawal, null, countCashWithdrawals = false))
        assertEquals(200_000L, spendPaise(ByHand(counted = true).on(withdrawal), null, countCashWithdrawals = false))
        assertEquals(200_000L, spendPaise(withdrawal, null, countCashWithdrawals = true))
    }

    @Test
    fun `money back for a withdrawal you counted counts while the cash switch is off, so the two still net`() {
        val counted = ByHand(counted = true).on(withdrawal.copy(entry = withdrawal.entry.copy(linkedId = 5)))
        val back = entry(
            5, SBI_SAVINGS, Direction.CREDIT, Kind.REFUND, amountPaise = 200_000, channel = Channel.ATM,
            hints = setOf(TxnHint.REVERSAL), linkedId = 2,
        ).asRow()
        val month = spendline(YearMonth.from(TEST_DAY), listOf(counted, back), countCashWithdrawals = false)
        assertEquals(0L, month.totalPaise)
        assertEquals(-200_000L, spendPaise(back, counted, countCashWithdrawals = false))
        assertEquals(0L, spendPaise(back, withdrawal, countCashWithdrawals = false), "The withdrawal counts nothing, so neither does its money back")
    }

    @Test
    fun `a row kept set aside counts nowhere, even one you had counted`() {
        val keptAside = ByHand(counted = true).on(spend.copy(entry = spend.entry.copy(excluded = true), keptAside = true))
        assertFalse(counts(keptAside))
        assertEquals(0L, spendPaise(keptAside, null, countCashWithdrawals = true))
    }

    @Test
    fun `a row whose card or account is not added counts nowhere`() {
        val notAdded = spend.copy(notAdded = true)
        assertFalse(counts(notAdded))
        assertEquals(0L, spendPaise(notAdded, null, countCashWithdrawals = true))
    }

    @Test
    fun `an amount with no rupee value counts in no spend, counted by you or not, and still counts as a row`() {
        val foreign = spend.copy(entry = spend.entry.copy(hints = setOf(TxnHint.INR_AMOUNT_MISSING)))
        assertTrue(counts(foreign), "It stays in the ledger and in the review inbox until it gets a rupee amount")
        assertEquals(0L, spendPaise(foreign, null, countCashWithdrawals = true))
        assertEquals(0L, spendPaise(ByHand(counted = true).on(foreign), null, countCashWithdrawals = true))
    }

    @Test
    fun `the spendline adds what spendPaise says for each row, your choices included`() {
        val rows = listOf(spend, ByHand(counted = true).on(duplicate), ByHand(counted = false).on(withdrawal))
        assertEquals(100_000L, spendline(YearMonth.from(TEST_DAY), rows).totalPaise)
    }
}
