package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.ui.model.LastBill
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A card's bill and what it owes (decision 21). Every amount and date is made up. */
class CardBillsTest {
    private fun sep(day: Int): LocalDate = LocalDate.of(2026, 9, day)
    private fun oct(day: Int): LocalDate = LocalDate.of(2026, 10, day)
    private fun nov(day: Int): LocalDate = LocalDate.of(2026, 11, day)
    private fun dec(day: Int): LocalDate = LocalDate.of(2026, 12, day)

    /** A ₹5,000 bill whose SMS came on 5 November, due on 25 November. */
    private val bill = CardBill(id = 7, statementDate = null, billDate = nov(5), totalDuePaise = 500_000, dueDate = nov(25), paidOn = null)

    private fun standing(
        bills: List<CardBill> = listOf(bill),
        payments: List<CardPayment> = emptyList(),
        charges: List<CardCharge> = emptyList(),
        statementDay: Int? = null,
        dueDay: Int? = null,
        today: LocalDate = nov(20),
    ) = cardStanding(bills, payments, charges, statementDay, dueDay, today)

    @Test
    fun `payments that add up to the total due pay the bill on the day the sum was reached`() {
        val result = standing(payments = listOf(CardPayment(nov(12), 300_000), CardPayment(nov(18), 250_000)))
        assertEquals(LastBill.Paid(500_000, nov(18)), result.lastBill)
        assertEquals(7L, result.billId)
        assertEquals(0L, result.owedPaise)
    }

    @Test
    fun `a smaller payment leaves the bill due, with what is left owed`() {
        val result = standing(payments = listOf(CardPayment(nov(12), 300_000)))
        assertEquals(LastBill.Due(500_000, nov(25)), result.lastBill)
        assertEquals(200_000L, result.owedPaise)
    }

    @Test
    fun `a payment before the statement date pays an older bill, not this one`() {
        val result = standing(payments = listOf(CardPayment(nov(2), 500_000)))
        assertEquals(LastBill.Due(500_000, nov(25)), result.lastBill)
    }

    @Test
    fun `the statement starts on the card's statement day on or before the bill's SMS`() {
        // The bill came on 5 November; the card's statement day is the 3rd, so a payment on the
        // 4th is for this bill.
        val result = standing(payments = listOf(CardPayment(nov(4), 500_000)), statementDay = 3)
        assertEquals(LastBill.Paid(500_000, nov(4)), result.lastBill)
    }

    @Test
    fun `a bill you marked paid is paid on the day you marked it`() {
        val result = standing(bills = listOf(bill.copy(paidOn = nov(19))))
        assertEquals(LastBill.Paid(500_000, nov(19)), result.lastBill)
        assertEquals(0L, result.owedPaise)

        // Paid in full, though the payments seen came to less; what was charged after it is owed.
        val partlySeen = standing(
            bills = listOf(bill.copy(paidOn = nov(19))),
            payments = listOf(CardPayment(nov(12), 300_000)),
            charges = listOf(CardCharge(nov(10), 45_000)),
        )
        assertEquals(45_000L, partlySeen.owedPaise)
        // Payments seen above the bill still pay what came after it.
        val moreSeen = standing(
            bills = listOf(bill.copy(paidOn = nov(19))),
            payments = listOf(CardPayment(nov(12), 545_000)),
            charges = listOf(CardCharge(nov(10), 45_000)),
        )
        assertEquals(0L, moreSeen.owedPaise)
    }

    @Test
    fun `a bill with no due date takes the card's due day after its statement`() {
        val noDueDate = bill.copy(dueDate = null)
        assertEquals(LastBill.Due(500_000, nov(25)), standing(bills = listOf(noDueDate), dueDay = 25).lastBill)
        // A due day before the statement's day falls in the next month.
        assertEquals(LastBill.Due(500_000, LocalDate.of(2026, 12, 2)), standing(bills = listOf(noDueDate), dueDay = 2).lastBill)
        // Day 31 in a 30-day month is its last day.
        assertEquals(LastBill.Due(500_000, nov(30)), standing(bills = listOf(noDueDate), dueDay = 31).lastBill)
        // With neither, the due date is not made up.
        assertEquals(LastBill.Due(500_000, null), standing(bills = listOf(noDueDate)).lastBill)
    }

    @Test
    fun `the latest bill is the one whose statement came last`() {
        val older = bill.copy(id = 9, billDate = LocalDate.of(2026, 10, 5), dueDate = LocalDate.of(2026, 10, 25))
        assertEquals(7L, standing(bills = listOf(bill, older)).billId)
        // A reminder with no total due is not a bill to pay off.
        assertEquals(7L, standing(bills = listOf(bill, bill.copy(id = 11, billDate = nov(15), totalDuePaise = null))).billId)
    }

    @Test
    fun `with no bill yet the card owes its charges less its payments, and unbilled starts at its last statement day`() {
        val result = standing(
            bills = emptyList(),
            payments = listOf(CardPayment(nov(15), 30_000)),
            charges = listOf(CardCharge(oct(20), 30_000), CardCharge(nov(2), 45_000), CardCharge(nov(9), -5_000), CardCharge(nov(12), 20_000)),
            statementDay = 3,
        )
        assertEquals(LastBill.Awaiting, result.lastBill)
        assertNull(result.billId)
        assertEquals(60_000L, result.owedPaise)
        // Only what came after the statement of 3 November: a refund of ₹50 and a ₹200 charge.
        assertEquals(15_000L, result.unbilledPaise)
        assertEquals(dec(3), result.nextStatementOn)
    }

    @Test
    fun `with no bill and no statement day, what is not billed is what the card owes, never below 0`() {
        val result = standing(
            bills = emptyList(),
            payments = listOf(CardPayment(nov(15), 10_000)),
            charges = listOf(CardCharge(nov(2), 45_000), CardCharge(nov(9), -5_000)),
        )
        assertEquals(30_000L, result.owedPaise)
        assertEquals(30_000L, result.unbilledPaise)
        assertNull(result.nextStatementOn)

        val overpaid = standing(bills = emptyList(), payments = listOf(CardPayment(nov(15), 50_000)), charges = listOf(CardCharge(nov(2), 45_000)))
        assertEquals(0L, overpaid.owedPaise)
        assertEquals(0L, overpaid.unbilledPaise)
    }

    @Test
    fun `a bill some statements old still nets what was charged and paid since, and unbilled starts at the last statement`() {
        // The September bill came by SMS; the October and November bills did not. ₹1,000 charged in
        // September was billed on 3 October and paid on 20 October; ₹2,000 charged in October was
        // billed on 3 November and is not paid yet.
        val september = bill.copy(billDate = sep(5), dueDate = sep(25))
        val payments = listOf(CardPayment(sep(20), 500_000), CardPayment(oct(20), 100_000))
        val charges = listOf(CardCharge(sep(10), 100_000), CardCharge(oct(15), 200_000), CardCharge(nov(10), 45_000))

        val result = standing(bills = listOf(september), payments = payments, charges = charges, statementDay = 3)
        assertEquals(LastBill.Paid(500_000, sep(20)), result.lastBill)
        assertEquals(245_000L, result.owedPaise)
        assertEquals(45_000L, result.unbilledPaise)
        assertEquals(dec(3), result.nextStatementOn)

        // With no statement day set, the statements are taken to come on the day of the month the
        // September bill came: the 5th.
        val noStatementDay = standing(bills = listOf(september), payments = payments, charges = charges)
        assertEquals(245_000L, noStatementDay.owedPaise)
        assertEquals(45_000L, noStatementDay.unbilledPaise)
        assertNull(noStatementDay.nextStatementOn)
    }

    @Test
    fun `paying more than the bill also pays what was charged after it`() {
        val result = standing(payments = listOf(CardPayment(nov(12), 545_000)), charges = listOf(CardCharge(nov(10), 45_000)), statementDay = 3)
        assertEquals(LastBill.Paid(500_000, nov(12)), result.lastBill)
        assertEquals(0L, result.owedPaise)
        assertEquals(45_000L, result.unbilledPaise)
    }

    @Test
    fun `a refund after the statement takes off what is owed, and what is not billed stays at 0 or above`() {
        val result = standing(charges = listOf(CardCharge(nov(9), -5_000)), statementDay = 3)
        assertEquals(495_000L, result.owedPaise)
        assertEquals(0L, result.unbilledPaise)
    }

    @Test
    fun `on the statement day itself the month's spend is still not billed`() {
        val result = standing(
            bills = emptyList(),
            charges = listOf(CardCharge(oct(20), 30_000), CardCharge(nov(2), 45_000)),
            statementDay = 3,
            today = nov(3),
        )
        assertEquals(75_000L, result.unbilledPaise)
        assertEquals(nov(3), result.nextStatementOn)
    }

    @Test
    fun `unbilled is what was charged after the statement, and the next statement is not made up`() {
        val result = standing(charges = listOf(CardCharge(nov(4), 10_000), CardCharge(nov(6), 45_000)), statementDay = null)
        assertEquals(45_000L, result.unbilledPaise)
        assertEquals(545_000L, result.owedPaise)
        assertNull(result.nextStatementOn)
    }

    @Test
    fun `days of the month clamp to short months`() {
        assertEquals(LocalDate.of(2026, 2, 28), lastDayOnOrBefore(LocalDate.of(2026, 3, 10), 31))
        assertEquals(LocalDate.of(2026, 3, 31), firstDayAfter(LocalDate.of(2026, 2, 28), 31))
    }
}
