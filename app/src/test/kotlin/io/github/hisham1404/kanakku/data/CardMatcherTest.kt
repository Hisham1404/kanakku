package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Every account is made up. */
class CardMatcherTest {
    private fun card(id: Long, bank: Bank, digits: String?, archived: Boolean = false) = AccountEntity(
        id = id,
        name = "Card $id",
        type = AccountType.CREDIT_CARD,
        bank = bank,
        digits = digits,
        archived = archived,
        createdAt = 0,
    )

    private val iciciCard = card(1, Bank.ICICI, "4001")
    private val sliceCard = card(2, Bank.SLICE, digits = null)
    private val sbiFirst = card(3, Bank.SBI, "1111")
    private val sbiSecond = card(4, Bank.SBI, "2222")
    private val oldIciciCard = card(5, Bank.ICICI, "9999", archived = true)
    private val iciciSavings = AccountEntity(
        id = 6,
        name = "ICICI savings",
        type = AccountType.BANK_ACCOUNT,
        bank = Bank.ICICI,
        digits = "512",
        createdAt = 0,
    )
    private val accounts = listOf(iciciCard, sliceCard, sbiFirst, sbiSecond, oldIciciCard, iciciSavings)

    @Test
    fun `digits match when either one ends with the other`() {
        assertEquals(iciciCard, CardMatcher.cardFor(Bank.ICICI, "4001", accounts))
        assertEquals(iciciCard, CardMatcher.cardFor(Bank.ICICI, "124001", accounts))
        val sixDigitCard = card(7, Bank.ICICI, "124001")
        assertEquals(sixDigitCard, CardMatcher.cardFor(Bank.ICICI, "4001", listOf(sixDigitCard)))
        assertEquals(sixDigitCard, CardMatcher.cardFor(Bank.ICICI, "001", listOf(sixDigitCard)))
    }

    @Test
    fun `among several cards at one bank, the digits pick one`() {
        assertEquals(sbiSecond, CardMatcher.cardFor(Bank.SBI, "2222", accounts))
    }

    @Test
    fun `a bill without digits matches only when the bank has exactly one card`() {
        assertEquals(sliceCard, CardMatcher.cardFor(Bank.SLICE, null, accounts))
        assertEquals(sliceCard, CardMatcher.cardFor(Bank.SLICE, "", accounts))
        assertNull(CardMatcher.cardFor(Bank.SBI, null, accounts))
        assertNull(CardMatcher.cardFor(Bank.JUPITER_EDGE, null, accounts))
    }

    @Test
    fun `digits that fit no card match only a bank's one card with no digits entered`() {
        assertEquals(sliceCard, CardMatcher.cardFor(Bank.SLICE, "4321", accounts))
        assertNull(CardMatcher.cardFor(Bank.ICICI, "7788", accounts))
        assertNull(CardMatcher.cardFor(Bank.SBI, "3333", accounts))
    }

    @Test
    fun `archived cards and bank accounts are never matched`() {
        assertNull(CardMatcher.cardFor(Bank.ICICI, "9999", accounts))
        assertNull(CardMatcher.cardFor(Bank.ICICI, "512", accounts))
    }
}
