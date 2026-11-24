package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Part 2: the account model, and how last digits compare. */
class AccountTest {

    @Test
    fun `a bank account keeps its digits and its debit cards`() {
        val account = Account(1, "ICICI savings", Bank.ICICI, AccountType.BANK_ACCOUNT, "512", listOf("7788"))
        assertEquals("512", account.digits)
        assertEquals(listOf("7788"), account.cardDigits)
    }

    @Test
    fun `cash has no bank and no digits`() {
        Account(7, "Cash", null, AccountType.CASH)
        assertFailsWith<IllegalArgumentException> { Account(7, "Cash", Bank.SBI, AccountType.CASH) }
        assertFailsWith<IllegalArgumentException> { Account(7, "Cash", null, AccountType.CASH, "4001") }
    }

    @Test
    fun `digits are 3 to 6 ASCII digits`() {
        Account(1, "three", Bank.SBI, AccountType.BANK_ACCOUNT, "512")
        Account(1, "six", Bank.SBI, AccountType.BANK_ACCOUNT, "123456")
        for (bad in listOf("12", "1234567", "45a2", "")) {
            assertFailsWith<IllegalArgumentException>("'$bad'") { Account(1, "bad", Bank.SBI, AccountType.BANK_ACCOUNT, bad) }
        }
        assertFailsWith<IllegalArgumentException> {
            Account(1, "bad card", Bank.SBI, AccountType.BANK_ACCOUNT, "3456", listOf("77"))
        }
    }

    @Test
    fun `only a bank account has debit cards`() {
        assertFailsWith<IllegalArgumentException> {
            Account(2, "ICICI card", Bank.ICICI, AccountType.CREDIT_CARD, "4001", listOf("7788"))
        }
    }

    @Test
    fun `digits match as a suffix in either direction`() {
        assertTrue(digitsMatch("512", "4512"))
        assertTrue(digitsMatch("4512", "512"))
        assertTrue(digitsMatch("3456", "123456"))
        assertTrue(digitsMatch("4001", "4001"))
        assertFalse(digitsMatch("512", "4513"))
        assertFalse(digitsMatch("4512", "4510"))
    }

    @Test
    fun `fewer than 3 digits or a missing value never match`() {
        assertFalse(digitsMatch("12", "4512"))
        assertFalse(digitsMatch(null, "4512"))
        assertFalse(digitsMatch("4512", null))
    }
}
