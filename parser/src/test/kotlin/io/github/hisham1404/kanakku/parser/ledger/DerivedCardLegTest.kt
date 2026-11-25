package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SBI_SAVINGS
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SLICE_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SLICE_SAVINGS
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Part 8: the card side of money moved from a credit card into a bank account, which no SMS reports. */
class DerivedCardLegTest {
    private val context = LedgerContext(TestAccounts.ALL)
    private val sweepDay = LocalDate.of(2026, 11, 18)
    private val sweepRef = "3f2a9c4e-7b1d-4e8a-9c2f-5d6e7f8a9b0c"

    /** slice's "received in savings a/c xx3321 ... from credit card ending xx4417", as the parser reads it. */
    private fun sweep(counterparty: String = "xx4417") = txn(
        direction = Direction.CREDIT,
        amountPaise = 120_000,
        digits = "3321",
        channel = Channel.OTHER,
        counterparty = counterparty,
        reference = sweepRef,
        hints = setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT),
        date = sweepDay,
    )

    private fun bankCredit(decision: KindDecision, counterparty: String = "xx4417") = LedgerEntry.fromParsed(
        id = 10,
        rawSmsId = 77,
        bank = Bank.SLICE,
        txn = sweep(counterparty),
        receivedAt = at("16:07", sweepDay),
        account = SLICE_SAVINGS,
        kind = decision.kind,
    )

    @Test
    fun `note 3 - money from the slice card into savings gets a derived card debit, linked both ways`() {
        val decision = resolveKind(sweep(), SLICE_SAVINGS, context)
        val credit = bankCredit(decision)
        val leg = assertNotNull(deriveCardLeg(credit, decision, emptyList(), context, newId = 11))

        val card = leg.cardDebit
        assertEquals(11L, card.id)
        assertEquals(77L, card.rawSmsId, "The derived row keeps the evidence of the SMS it came from")
        assertEquals(Bank.SLICE, card.bank)
        assertEquals(SLICE_CARD.id, card.accountId)
        assertEquals(AccountType.CREDIT_CARD, card.accountType)
        assertEquals("4417", card.accountDigits)
        assertEquals(120_000L, card.amountPaise)
        assertEquals(Direction.DEBIT, card.direction)
        assertEquals(Kind.SELF_TRANSFER, card.kind)
        assertEquals(sweepDay, card.date)
        assertEquals(credit.receivedAt, card.receivedAt)
        assertEquals(sweepRef, card.reference)
        assertEquals(10L, card.linkedId)
        assertTrue(card.derived)

        assertEquals(11L, leg.bankCredit.linkedId)
        assertEquals(Kind.SELF_TRANSFER, leg.bankCredit.kind)
        assertFalse(leg.bankCredit.derived)
        assertEquals(credit.copy(linkedId = 11), leg.bankCredit, "Only the link changes on the bank credit")
    }

    @Test
    fun `note 3 - the sweep is never income or spending, and the card refund still lowers spending`() {
        val refund = entry(
            1, SLICE_CARD, Direction.CREDIT, Kind.REFUND, amountPaise = 120_000,
            receivedAt = at("16:05", sweepDay), channel = Channel.CARD, counterparty = "Urban Threads", hints = setOf(TxnHint.REFUND),
        )
        val decision = resolveKind(sweep(), SLICE_SAVINGS, context)
        val leg = assertNotNull(deriveCardLeg(bankCredit(decision), decision, listOf(refund), context, newId = 11))
        val rows = listOf(refund, leg.bankCredit, leg.cardDebit)

        assertTrue(rows.none { it.kind == Kind.INCOME })
        assertEquals(-120_000L, spendline(YearMonth.of(2026, 11), rows.asRows()).totalPaise)
        // The card got the refund and then gave the money to savings, so it is back where it was.
        val cardRows = rows.filter { it.accountId == SLICE_CARD.id }
        val cardNet = cardRows.sumOf { if (it.direction == Direction.CREDIT) it.amountPaise else -it.amountPaise }
        assertEquals(0L, cardNet)
    }

    @Test
    fun `no derived leg when a card-side debit pairs with the bank credit`() {
        val decision = resolveKind(sweep(), SLICE_SAVINGS, context)
        val cardSide = entry(
            5, SLICE_CARD, Direction.DEBIT, Kind.SELF_TRANSFER, amountPaise = 120_000,
            receivedAt = at("16:06", sweepDay), channel = Channel.OTHER, reference = sweepRef,
        )
        assertNull(deriveCardLeg(bankCredit(decision), decision, listOf(cardSide), context, newId = 11))
    }

    @Test
    fun `no derived leg when the other side is a bank account`() {
        // XXX456 matches the SBI savings account, not a card.
        val decision = resolveKind(sweep("XXX456"), SLICE_SAVINGS, context)
        assertEquals(SBI_SAVINGS, decision.ownAccount)
        assertNull(deriveCardLeg(bankCredit(decision, "XXX456"), decision, emptyList(), context, newId = 11))
    }

    @Test
    fun `no derived leg when the card is not one of yours`() {
        val decision = resolveKind(sweep("xx9999"), SLICE_SAVINGS, context)
        assertEquals(Kind.SELF_TRANSFER, decision.kind)
        assertNull(deriveCardLeg(bankCredit(decision, "xx9999"), decision, emptyList(), context, newId = 11))
    }

    @Test
    fun `no derived leg when the bank credit is already linked or excluded`() {
        val decision = resolveKind(sweep(), SLICE_SAVINGS, context)
        assertNull(deriveCardLeg(bankCredit(decision).copy(linkedId = 99), decision, emptyList(), context, newId = 11))
        assertNull(deriveCardLeg(bankCredit(decision).copy(excluded = true), decision, emptyList(), context, newId = 11))
    }

    @Test
    fun `no derived leg when another rule decided the kind`() {
        val named = txn(direction = Direction.CREDIT, amountPaise = 120_000, counterparty = "ROHAN MEHRA", date = sweepDay)
        val withName = context.copy(selfNames = listOf("Rohan Mehra"))
        val decision = resolveKind(named, SLICE_SAVINGS, withName)
        assertEquals(KindRule.SELF_NAME, decision.rule)
        val credit = LedgerEntry.fromParsed(10, 77, Bank.SLICE, named, at("16:07", sweepDay), SLICE_SAVINGS, decision.kind)
        assertNull(deriveCardLeg(credit, decision, emptyList(), withName, newId = 11))
    }
}
