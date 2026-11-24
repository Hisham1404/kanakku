package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.EDGE_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.ICICI_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SBI_SAVINGS
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Part 9: a card bill compared with the card's rows in the ledger. */
class BillGapTest {
    private val previousBill = LocalDate.of(2026, 10, 5)
    private val billDay = LocalDate.of(2026, 11, 5)

    /** Both bills' SMS arrive at 10:00. */
    private val previousBillAt = at("10:00", previousBill)
    private val billAt = at("10:00", billDay)

    /** Jupiter's "bill ... has been generated" message carries only a total. */
    private fun bill(totalPaise: Long?) = BankMessage.CardBill(accountDigits = null, totalDuePaise = totalPaise, minimumDuePaise = null, dueDate = null)

    private fun spend(
        id: Long,
        paise: Long,
        day: LocalDate,
        account: Account = EDGE_CARD,
        kind: Kind = Kind.SPEND,
        direction: Direction = Direction.DEBIT,
        time: String = "19:43",
    ) = entry(id, account, direction, kind, amountPaise = paise, receivedAt = at(time, day))

    /** Two spends with SMS in the period: ₹249.00 and ₹640.75. */
    private val tracked = listOf(
        spend(1, 24_900, LocalDate.of(2026, 10, 12)),
        spend(2, 64_075, LocalDate.of(2026, 10, 20)),
    )

    private fun check(totalPaise: Long?, entries: List<LedgerEntry> = tracked) =
        checkBillGap(bill(totalPaise), EDGE_CARD, entries, previousBillAt, billAt)

    @Test
    fun `a bill that agrees with the ledger raises nothing`() {
        assertNull(check(88_975))
    }

    @Test
    fun `a bill within 100 paise of the ledger agrees`() {
        assertNull(check(89_075))
        assertNull(check(88_875))
        assertEquals(101L, check(89_076)?.gapPaise)
        assertEquals(-101L, check(88_874)?.gapPaise)
    }

    @Test
    fun `note 4 - a charge seen only as an OTP shows as a gap for review`() {
        // A ₹250 charge whose only SMS was an OTP has no row, so the bill is ₹250 higher than the ledger.
        val gap = assertNotNull(check(113_975))
        assertEquals(EDGE_CARD.id, gap.cardAccountId)
        assertEquals(113_975L, gap.billTotalPaise)
        assertEquals(88_975L, gap.trackedPaise)
        assertEquals(25_000L, gap.gapPaise)
        assertEquals(previousBill, gap.from)
        assertEquals(billDay, gap.to)
        assertTrue("₹250.00 is not in the ledger" in gap.reason, gap.reason)
        assertTrue("between the previous bill on 5 Oct 2026 and this one on 5 Nov 2026" in gap.reason, gap.reason)
        assertTrue("OTP" in gap.reason, gap.reason)
        assertTrue("paid in full" in gap.reason, gap.reason)
        assertTrue("unpaid balance, interest or a late fee" in gap.reason, gap.reason)
    }

    @Test
    fun `a bill lower than the ledger is a negative gap`() {
        val gap = assertNotNull(check(80_000))
        assertEquals(-8_975L, gap.gapPaise)
        assertTrue("₹89.75 less" in gap.reason, gap.reason)
        assertTrue("nothing paid ahead" in gap.reason, gap.reason)
    }

    @Test
    fun `only the card's own rows between the two bill SMS count`() {
        val entries = tracked + listOf(
            spend(3, 10_000, previousBill, time = "09:59"), // before the previous bill's SMS: that bill's
            spend(4, 20_000, previousBill, time = "19:43"), // later that day: too late for that bill, so this one's
            spend(5, 40_000, billDay, time = "09:59"), // before this bill's SMS
            spend(6, 80_000, billDay, time = "19:43"), // later on this bill's day: the next bill's
            spend(7, 160_000, billDay.plusDays(1)), // after this bill
            spend(8, 320_000, LocalDate.of(2026, 10, 15), account = ICICI_CARD), // another card
            spend(9, 640_000, LocalDate.of(2026, 10, 15), account = SBI_SAVINGS), // a bank account
            spend(10, 24_900, LocalDate.of(2026, 10, 12)).copy(excluded = true), // a duplicate alert
        )
        val gap = assertNotNull(check(200_000, entries))
        assertEquals(88_975L + 20_000L + 40_000L, gap.trackedPaise)
    }

    @Test
    fun `fees and cash add, refunds take off, and money only moving never counts`() {
        val day = LocalDate.of(2026, 10, 10)
        val entries = listOf(
            spend(1, 50_000, day),
            spend(2, 1_180, day, kind = Kind.FEE),
            spend(3, 10_000, day, kind = Kind.CASH_WITHDRAWAL),
            spend(4, 5_000, day, kind = Kind.REFUND, direction = Direction.CREDIT),
            spend(5, 30_000, day, kind = Kind.CARD_PAYMENT, direction = Direction.CREDIT),
            spend(6, 7_000, day, kind = Kind.INVESTMENT),
            spend(7, 3_000, day, kind = Kind.INCOME, direction = Direction.CREDIT),
        )
        assertNull(check(56_180, entries))
        assertEquals(56_180L, check(60_000, entries)?.trackedPaise)
    }

    @Test
    fun `note 3 - a refund swept off the card to savings leaves the bill where it was`() {
        // slice's refund sweep: ₹5,000 spent, ₹1,200 refunded onto the card, and the derived row
        // moved the ₹1,200 on to savings, so ₹5,000 is still owed.
        val day = LocalDate.of(2026, 10, 18)
        val entries = listOf(
            spend(1, 500_000, day),
            entry(2, EDGE_CARD, Direction.CREDIT, Kind.REFUND, amountPaise = 120_000, receivedAt = at("16:05", day), hints = setOf(TxnHint.REFUND)),
            entry(3, EDGE_CARD, Direction.DEBIT, Kind.SELF_TRANSFER, amountPaise = 120_000, receivedAt = at("16:07", day), derived = true),
        )
        assertNull(check(500_000, entries))
        assertEquals(500_000L, check(600_000, entries)?.trackedPaise)
    }

    @Test
    fun `a refund alone can push the card's net spending below zero`() {
        val day = LocalDate.of(2026, 10, 18)
        val refund = entry(1, EDGE_CARD, Direction.CREDIT, Kind.REFUND, amountPaise = 120_000, receivedAt = at("16:05", day), hints = setOf(TxnHint.REFUND))
        val gap = assertNotNull(check(0, listOf(refund)))
        assertEquals(-120_000L, gap.trackedPaise)
        assertEquals(120_000L, gap.gapPaise)
        assertTrue(
            "net spending in the ledger between the previous bill on 5 Oct 2026 and this one on 5 Nov 2026 is -₹1,200.00" in gap.reason,
            gap.reason,
        )
    }

    @Test
    fun `reasons write rupees the Indian way`() {
        assertEquals("₹12,34,567.89", formatRupees(12_34_567_89L))
        assertEquals("₹12.50", formatRupees(1_250))
        assertEquals("₹0.05", formatRupees(5))
        assertEquals("₹1,200.00", formatRupees(-1_200_00), "formatRupees drops the sign")
        assertEquals("-₹1,200.00", signedRupees(-1_200_00))
        assertEquals("₹10,00,00,000.00", signedRupees(10_00_00_000_00L))
    }

    @Test
    fun `a bill with no total is never a gap`() {
        assertNull(check(null))
    }

    @Test
    fun `a card bill belongs to a credit card`() {
        assertFailsWith<IllegalArgumentException> {
            checkBillGap(bill(88_975), SBI_SAVINGS, tracked, previousBillAt, billAt)
        }
    }
}
