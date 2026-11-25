package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.ICICI_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.ICICI_SAVINGS
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SBI_SAVINGS
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Part 7: the month's running total of spending. */
class SpendlineTest {
    private val november = YearMonth.of(2026, 11)
    private val context = LedgerContext(TestAccounts.ALL)

    private fun nov(day: Int): LocalDate = LocalDate.of(2026, 11, day)

    @Test
    fun `the spendline adds up each day's spending`() {
        val entries = listOf(
            entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, amountPaise = 10_000, receivedAt = at("10:00", nov(2))),
            entry(2, ICICI_CARD, Direction.DEBIT, Kind.SPEND, amountPaise = 25_000, receivedAt = at("18:00", nov(2))),
            entry(3, SBI_SAVINGS, Direction.DEBIT, Kind.FEE, amountPaise = 1_180, receivedAt = at("07:00", nov(5))),
        )
        val line = spendline(november, entries.asRows())
        assertEquals(november, line.month)
        assertEquals(30, line.cumulativePaise.size)
        assertEquals(0L, line.cumulativePaise[0])
        assertEquals(35_000L, line.cumulativePaise[1])
        assertEquals(35_000L, line.cumulativePaise[3])
        assertEquals(36_180L, line.cumulativePaise[4])
        assertEquals(36_180L, line.cumulativePaise[29])
        assertEquals(36_180L, line.totalPaise)
    }

    @Test
    fun `a refund lowers the spendline`() {
        val entries = listOf(
            entry(1, ICICI_CARD, Direction.DEBIT, Kind.SPEND, amountPaise = 50_000, receivedAt = at("12:00", nov(3))),
            entry(2, ICICI_CARD, Direction.CREDIT, Kind.REFUND, amountPaise = 20_000, receivedAt = at("12:00", nov(10)), hints = setOf(TxnHint.REFUND)),
        )
        val line = spendline(november, entries.asRows())
        assertEquals(50_000L, line.cumulativePaise[2])
        assertEquals(50_000L, line.cumulativePaise[8])
        assertEquals(30_000L, line.cumulativePaise[9])
        assertEquals(30_000L, line.totalPaise)
    }

    @Test
    fun `a refund for last month's purchase can take the month below zero`() {
        val refund = entry(1, ICICI_CARD, Direction.CREDIT, Kind.REFUND, amountPaise = 20_000, receivedAt = at("12:00", nov(4)))
        assertEquals(-20_000L, spendline(november, listOf(refund).asRows()).totalPaise)
    }

    @Test
    fun `transfers, card payments, investments and income never count`() {
        val entries = listOf(
            entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER, receivedAt = at("10:00", nov(2))),
            entry(2, ICICI_SAVINGS, Direction.CREDIT, Kind.SELF_TRANSFER, receivedAt = at("10:05", nov(2))),
            entry(3, SBI_SAVINGS, Direction.DEBIT, Kind.CARD_PAYMENT, receivedAt = at("10:00", nov(6))),
            entry(4, ICICI_CARD, Direction.CREDIT, Kind.CARD_PAYMENT, receivedAt = at("10:05", nov(6))),
            entry(5, SBI_SAVINGS, Direction.DEBIT, Kind.INVESTMENT, receivedAt = at("10:00", nov(9))),
            entry(6, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:00", nov(12))),
        )
        val line = spendline(november, entries.asRows())
        assertEquals(0L, line.totalPaise)
        assertEquals(List(30) { 0L }, line.cumulativePaise)
    }

    @Test
    fun `excluded rows never count`() {
        val entries = listOf(
            entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:00", nov(2))),
            entry(2, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:01", nov(2)), excluded = true),
            entry(3, SBI_SAVINGS, Direction.CREDIT, Kind.REFUND, receivedAt = at("10:00", nov(3)), excluded = true),
            entry(4, SBI_SAVINGS, Direction.DEBIT, Kind.CASH_WITHDRAWAL, receivedAt = at("10:00", nov(4)), excluded = true),
        )
        assertEquals(50_000L, spendline(november, entries.asRows()).totalPaise)
    }

    @Test
    fun `cash withdrawals count only while the setting is on, which is the default`() {
        val entries = listOf(
            entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.CASH_WITHDRAWAL, amountPaise = 200_000, receivedAt = at("10:00", nov(7)), channel = Channel.ATM),
        )
        assertEquals(200_000L, spendline(november, entries.asRows(), countCashWithdrawals = true).totalPaise)
        assertEquals(0L, spendline(november, entries.asRows(), countCashWithdrawals = false).totalPaise)
        assertEquals(200_000L, spendline(november, entries.asRows()).totalPaise)
    }

    /** The SBI ATM sequence of note 2, built the way the app builds it: dedupe, then pair. */
    private fun atmSequence(): List<LedgerEntry> {
        val withdrawal = entry(
            1, SBI_SAVINGS, Direction.DEBIT, Kind.CASH_WITHDRAWAL, receivedAt = at("10:05", nov(21)),
            channel = Channel.ATM, reference = "2345", hints = setOf(TxnHint.ATM_WITHDRAWAL),
        )
        var failed = entry(
            2, SBI_SAVINGS, Direction.DEBIT, Kind.CASH_WITHDRAWAL, receivedAt = at("10:20", nov(21)),
            channel = Channel.ATM, reference = "2345",
        )
        assertNotNull(findDuplicate(failed, listOf(withdrawal)))
        failed = failed.copy(excluded = true)
        val reversal = entry(
            3, SBI_SAVINGS, Direction.CREDIT, Kind.REFUND, receivedAt = at("09:00", nov(22)),
            channel = Channel.ATM, counterparty = "REVERSE ATM WDL", hints = setOf(TxnHint.REVERSAL), accountDigits = "123456",
        )
        val (reversalLinked, withdrawalLinked) = findPair(reversal, listOf(withdrawal, failed), context)!!.linked()
        return listOf(withdrawalLinked, failed, reversalLinked)
    }

    @Test
    fun `note 2 - an ATM withdrawal, its failed alert and its reversal net to zero with cash counted`() {
        val line = spendline(november, atmSequence().asRows(), countCashWithdrawals = true)
        assertEquals(50_000L, line.cumulativePaise[20])
        assertEquals(0L, line.cumulativePaise[21])
        assertEquals(0L, line.totalPaise)
    }

    @Test
    fun `note 2 - an ATM withdrawal, its failed alert and its reversal net to zero with cash not counted`() {
        val line = spendline(november, atmSequence().asRows(), countCashWithdrawals = false)
        assertEquals(List(30) { 0L }, line.cumulativePaise)
        assertEquals(0L, line.totalPaise)
    }

    @Test
    fun `with cash not counted, money back from an ATM never counts, even when it pairs with nothing`() {
        val withdrawal = entry(
            1, SBI_SAVINGS, Direction.DEBIT, Kind.CASH_WITHDRAWAL, amountPaise = 200_000, receivedAt = at("10:05", nov(21)),
            channel = Channel.ATM, hints = setOf(TxnHint.ATM_WITHDRAWAL),
        )
        // Only ₹1,500 came out, so the bank gives ₹500 back. The amounts differ, so the two never pair.
        val partBack = entry(
            2, SBI_SAVINGS, Direction.CREDIT, Kind.REFUND, amountPaise = 50_000, receivedAt = at("09:00", nov(22)),
            channel = Channel.ATM, counterparty = "REVERSE ATM WDL", hints = setOf(TxnHint.REVERSAL),
        )
        assertNull(findPair(partBack, listOf(withdrawal), context))
        assertEquals(0L, spendline(november, listOf(withdrawal, partBack).asRows(), countCashWithdrawals = false).totalPaise)
        assertEquals(150_000L, spendline(november, listOf(withdrawal, partBack).asRows(), countCashWithdrawals = true).totalPaise)
        // A whole reversal more than 7 days later does not pair either.
        val lateBack = partBack.copy(id = 3, amountPaise = 200_000, receivedAt = at("10:06", nov(28)), date = nov(28))
        assertNull(findPair(lateBack, listOf(withdrawal), context))
        assertEquals(0L, spendline(november, listOf(withdrawal, lateBack).asRows(), countCashWithdrawals = false).totalPaise)
        assertEquals(0L, spendline(november, listOf(withdrawal, lateBack).asRows(), countCashWithdrawals = true).totalPaise)
    }

    @Test
    fun `money back for a failed self-transfer, card bill payment or investment takes nothing off spending`() {
        for (kind in listOf(Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT)) {
            val payment = entry(
                1, SBI_SAVINGS, Direction.DEBIT, kind, amountPaise = 245_075, receivedAt = at("10:00", nov(21)),
                reference = "604512398765", linkedId = 2,
            )
            val back = entry(
                2, SBI_SAVINGS, Direction.CREDIT, Kind.REFUND, amountPaise = 245_075, receivedAt = at("10:00", nov(26)),
                reference = "604512398765", hints = setOf(TxnHint.REVERSAL), linkedId = 1,
            )
            assertEquals(0L, spendline(november, listOf(payment, back).asRows()).totalPaise, "$kind")
        }
        // Money back for a failed purchase still takes the purchase back off.
        val purchase = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, amountPaise = 245_075, receivedAt = at("10:00", nov(21)), linkedId = 2)
        val back = entry(
            2, SBI_SAVINGS, Direction.CREDIT, Kind.REFUND, amountPaise = 245_075, receivedAt = at("10:00", nov(26)),
            hints = setOf(TxnHint.REVERSAL), linkedId = 1,
        )
        assertEquals(0L, spendline(november, listOf(purchase, back).asRows()).totalPaise)
        assertEquals(-245_075L, spendPaise(back.asRow(), purchase.asRow(), countCashWithdrawals = true))
    }

    @Test
    fun `a reversal this month finds its withdrawal from last month`() {
        val withdrawal = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.CASH_WITHDRAWAL, receivedAt = at("22:00", LocalDate.of(2026, 10, 31)), linkedId = 2)
        val reversal = entry(
            2, SBI_SAVINGS, Direction.CREDIT, Kind.REFUND, receivedAt = at("09:00", nov(2)),
            channel = Channel.ATM, hints = setOf(TxnHint.REVERSAL), linkedId = 1,
        )
        val rows = listOf(withdrawal, reversal).asRows()
        val october = YearMonth.of(2026, 10)
        assertEquals(0L, spendline(october, rows, countCashWithdrawals = false).totalPaise)
        assertEquals(0L, spendline(november, rows, countCashWithdrawals = false).totalPaise)
        assertEquals(50_000L, spendline(october, rows, countCashWithdrawals = true).totalPaise)
        assertEquals(-50_000L, spendline(november, rows, countCashWithdrawals = true).totalPaise)
    }

    @Test
    fun `a card spend counts on the purchase day, not when the bill is paid`() {
        val entries = listOf(
            // The alert arrived after midnight; the row's date is the purchase day.
            entry(1, ICICI_CARD, Direction.DEBIT, Kind.SPEND, amountPaise = 30_000, receivedAt = at("00:40", nov(6)), date = nov(5)),
            entry(2, SBI_SAVINGS, Direction.DEBIT, Kind.CARD_PAYMENT, amountPaise = 30_000, receivedAt = at("10:00", nov(20)), linkedId = 3),
            entry(3, ICICI_CARD, Direction.CREDIT, Kind.CARD_PAYMENT, amountPaise = 30_000, receivedAt = at("10:05", nov(20)), linkedId = 2),
        )
        val line = spendline(november, entries.asRows())
        assertEquals(0L, line.cumulativePaise[3])
        assertEquals(30_000L, line.cumulativePaise[4])
        assertEquals(30_000L, line.cumulativePaise[19])
        assertEquals(30_000L, line.totalPaise)
    }

    @Test
    fun `rows from other months are left out`() {
        val entries = listOf(
            entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, amountPaise = 11_000, receivedAt = at("10:00", LocalDate.of(2026, 10, 31))),
            entry(2, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, amountPaise = 22_000, receivedAt = at("10:00", nov(30))),
            entry(3, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, amountPaise = 33_000, receivedAt = at("10:00", LocalDate.of(2026, 12, 1))),
        )
        val line = spendline(november, entries.asRows())
        assertEquals(0L, line.cumulativePaise[28])
        assertEquals(22_000L, line.totalPaise)
    }

    @Test
    fun `February has one value per day`() {
        val february = YearMonth.of(2027, 2)
        val spend = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, amountPaise = 9_900, receivedAt = at("10:00", LocalDate.of(2027, 2, 28)))
        val line = spendline(february, listOf(spend).asRows())
        assertEquals(28, line.cumulativePaise.size)
        assertEquals(0L, line.cumulativePaise[26])
        assertEquals(9_900L, line.cumulativePaise[27])
        assertEquals(9_900L, line.totalPaise)
    }
}
