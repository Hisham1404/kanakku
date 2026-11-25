package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Instrument
import kotlin.test.Test
import kotlin.test.assertEquals

/** Part 1: the kinds, the account types, and which kinds count as spending. */
class KindTest {

    @Test
    fun `there are eight kinds and three account types`() {
        assertEquals(
            listOf(
                Kind.SPEND, Kind.INCOME, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT,
                Kind.REFUND, Kind.FEE, Kind.INVESTMENT, Kind.CASH_WITHDRAWAL,
            ),
            Kind.entries,
        )
        assertEquals(listOf(AccountType.BANK_ACCOUNT, AccountType.CREDIT_CARD, AccountType.CASH), AccountType.entries)
    }

    @Test
    fun `a debit card belongs to a bank account and a credit card to itself`() {
        assertEquals(AccountType.BANK_ACCOUNT, Instrument.BANK_ACCOUNT.accountType)
        assertEquals(AccountType.BANK_ACCOUNT, Instrument.DEBIT_CARD.accountType)
        assertEquals(AccountType.CREDIT_CARD, Instrument.CREDIT_CARD.accountType)
    }

    @Test
    fun `spend and fee count as spending, refund lowers it, cash follows the setting, the rest never count`() {
        val account = TestAccounts.SBI_SAVINGS
        fun effect(kind: Kind, direction: Direction, countCash: Boolean) =
            spendPaise(entry(1, account, direction, kind, amountPaise = 10_000).asRow(), null, countCash)

        for (countCash in listOf(true, false)) {
            assertEquals(10_000, effect(Kind.SPEND, Direction.DEBIT, countCash))
            assertEquals(10_000, effect(Kind.FEE, Direction.DEBIT, countCash))
            assertEquals(-10_000, effect(Kind.REFUND, Direction.CREDIT, countCash))
            assertEquals(if (countCash) 10_000 else 0, effect(Kind.CASH_WITHDRAWAL, Direction.DEBIT, countCash))
            assertEquals(0, effect(Kind.INCOME, Direction.CREDIT, countCash))
            assertEquals(0, effect(Kind.SELF_TRANSFER, Direction.DEBIT, countCash))
            assertEquals(0, effect(Kind.CARD_PAYMENT, Direction.DEBIT, countCash))
            assertEquals(0, effect(Kind.INVESTMENT, Direction.DEBIT, countCash))
        }
    }
}
