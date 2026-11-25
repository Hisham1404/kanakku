package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.ICICI_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.ICICI_SAVINGS
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SBI_SAVINGS
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SLICE_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SLICE_SAVINGS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Part 3: which of your accounts an SMS belongs to. */
class AccountMatchingTest {
    private val accounts = TestAccounts.ALL

    @Test
    fun `3 printed digits match the 4 on file, and 4 printed digits match 3 on file`() {
        val fourOnFile = Account(11, "ICICI savings", Bank.ICICI, AccountType.BANK_ACCOUNT, "4512")
        assertEquals(AccountMatch.Found(fourOnFile), matchAccount(Bank.ICICI, Instrument.BANK_ACCOUNT, "512", listOf(fourOnFile)))
        assertEquals(AccountMatch.Found(ICICI_SAVINGS), matchAccount(Bank.ICICI, Instrument.BANK_ACCOUNT, "4512", accounts))
    }

    @Test
    fun `6 printed digits match the 4 on file`() {
        assertEquals(AccountMatch.Found(SBI_SAVINGS), matchAccount(Bank.SBI, Instrument.BANK_ACCOUNT, "123456", accounts))
    }

    @Test
    fun `a credit card SMS matches only credit cards, and a bank SMS only bank accounts`() {
        assertEquals(AccountMatch.Found(ICICI_CARD), matchAccount(Bank.ICICI, Instrument.CREDIT_CARD, "4001", accounts))
        assertEquals(AccountMatch.NotFound, matchAccount(Bank.ICICI, Instrument.BANK_ACCOUNT, "4001", accounts))
        assertEquals(AccountMatch.NotFound, matchAccount(Bank.ICICI, Instrument.CREDIT_CARD, "512", accounts))
    }

    @Test
    fun `the bank must match too`() {
        assertEquals(AccountMatch.NotFound, matchAccount(Bank.SBI, Instrument.BANK_ACCOUNT, "512", accounts))
    }

    @Test
    fun `debit card digits find their bank account through its card digits`() {
        assertEquals(AccountMatch.Found(ICICI_SAVINGS), matchAccount(Bank.ICICI, Instrument.DEBIT_CARD, "7788", accounts))
    }

    @Test
    fun `debit card digits are checked against the account digits next`() {
        assertEquals(AccountMatch.Found(ICICI_SAVINGS), matchAccount(Bank.ICICI, Instrument.DEBIT_CARD, "512", accounts))
    }

    @Test
    fun `debit card digits not on file go to the only account at that bank, unsure`() {
        val match = matchAccount(Bank.SBI, Instrument.DEBIT_CARD, "7788", accounts)
        assertIs<AccountMatch.FoundUnsure>(match)
        assertEquals(SBI_SAVINGS, match.account)
        assertTrue("debit card ending 7788 is not on file" in match.why, match.why)
    }

    @Test
    fun `debit card digits not on file with two accounts at that bank are ambiguous`() {
        val second = Account(12, "SBI salary", Bank.SBI, AccountType.BANK_ACCOUNT, "778")
        assertEquals(
            AccountMatch.Ambiguous(listOf(SBI_SAVINGS, second)),
            matchAccount(Bank.SBI, Instrument.DEBIT_CARD, "7788", accounts + second),
        )
    }

    @Test
    fun `note 6 - a row with no digits goes to the only account of that type at its bank`() {
        assertEquals(AccountMatch.Found(SLICE_CARD), matchAccount(Bank.SLICE, Instrument.CREDIT_CARD, null, accounts))
        assertEquals(AccountMatch.Found(SLICE_SAVINGS), matchAccount(Bank.SLICE, Instrument.BANK_ACCOUNT, null, accounts))
        assertEquals(AccountMatch.Found(SLICE_SAVINGS), matchAccount(Bank.SLICE, Instrument.BANK_ACCOUNT, "  ", accounts))
    }

    @Test
    fun `note 1 - a digit-less SBI credit goes to the single SBI account instead of being dropped`() {
        assertEquals(AccountMatch.Found(SBI_SAVINGS), matchAccount(Bank.SBI, Instrument.BANK_ACCOUNT, null, accounts))
    }

    @Test
    fun `a row with no digits and two accounts of that type at its bank is ambiguous`() {
        val second = Account(13, "slice card two", Bank.SLICE, AccountType.CREDIT_CARD, "4001")
        assertEquals(
            AccountMatch.Ambiguous(listOf(SLICE_CARD, second)),
            matchAccount(Bank.SLICE, Instrument.CREDIT_CARD, null, accounts + second),
        )
    }

    @Test
    fun `digits that fit two accounts are ambiguous`() {
        val a = Account(14, "card A", Bank.ICICI, AccountType.CREDIT_CARD, "4001")
        val b = Account(15, "card B", Bank.ICICI, AccountType.CREDIT_CARD, "5001")
        assertEquals(AccountMatch.Ambiguous(listOf(a, b)), matchAccount(Bank.ICICI, Instrument.CREDIT_CARD, "001", listOf(a, b)))
    }

    @Test
    fun `account digits that match nothing are not found`() {
        assertEquals(AccountMatch.NotFound, matchAccount(Bank.ICICI, Instrument.BANK_ACCOUNT, "999", accounts))
    }

    @Test
    fun `the one account with no digits on file is the unsure guess for digits that match nothing`() {
        val noDigits = Account(16, "slice card", Bank.SLICE, AccountType.CREDIT_CARD, null)
        val match = matchAccount(Bank.SLICE, Instrument.CREDIT_CARD, "4417", listOf(noDigits))
        assertIs<AccountMatch.FoundUnsure>(match)
        assertEquals(noDigits, match.account)
    }

    @Test
    fun `digits that match nothing are ambiguous when two accounts of that type have no digits on file`() {
        // Neither card is a better guess than the other, so the row waits in the review inbox with no account.
        val cardA = Account(17, "slice card A", Bank.SLICE, AccountType.CREDIT_CARD, null)
        val cardB = Account(18, "slice card B", Bank.SLICE, AccountType.CREDIT_CARD, null)
        val match = matchAccount(Bank.SLICE, Instrument.CREDIT_CARD, "4417", listOf(cardA, cardB))
        assertEquals(AccountMatch.Ambiguous(listOf(cardA, cardB)), match)
        assertNull(match.accountOrNull)
    }

    @Test
    fun `a bank with no accounts finds nothing, and cash never matches an SMS`() {
        assertEquals(AccountMatch.NotFound, matchAccount(Bank.FEDERAL, Instrument.BANK_ACCOUNT, null, accounts))
        assertEquals(AccountMatch.NotFound, matchAccount(Bank.SBI, Instrument.BANK_ACCOUNT, null, listOf(TestAccounts.CASH)))
    }

    @Test
    fun `accountOrNull gives the account only when one was found`() {
        assertEquals(SBI_SAVINGS, AccountMatch.Found(SBI_SAVINGS).accountOrNull)
        assertEquals(SBI_SAVINGS, AccountMatch.FoundUnsure(SBI_SAVINGS, "why").accountOrNull)
        assertNull(AccountMatch.Ambiguous(listOf(SBI_SAVINGS)).accountOrNull)
        assertNull(AccountMatch.NotFound.accountOrNull)
    }

    // Decision 26: accounts you archived, and cards or accounts you have not added.

    @Test
    fun `an account you archived is still matched by its digits, so its rows keep it, unless another account has them`() {
        val archivedCard = SLICE_CARD.copy(archived = true)
        assertEquals(AccountMatch.Found(archivedCard), matchAccount(Bank.SLICE, Instrument.CREDIT_CARD, "4417", listOf(archivedCard)))
        val newCard = Account(12, "slice card", Bank.SLICE, AccountType.CREDIT_CARD, "4417")
        assertEquals(AccountMatch.Found(newCard), matchAccount(Bank.SLICE, Instrument.CREDIT_CARD, "4417", listOf(archivedCard, newCard)))
    }

    @Test
    fun `a message with no digits, and the guesses for digits not on file, never go to an account you archived`() {
        val archived = SBI_SAVINGS.copy(archived = true)
        assertEquals(AccountMatch.NotFound, matchAccount(Bank.SBI, Instrument.BANK_ACCOUNT, null, listOf(archived)))
        assertEquals(AccountMatch.NotFound, matchAccount(Bank.SBI, Instrument.DEBIT_CARD, "1234", listOf(archived)))
        val noDigits = Account(13, "SBI savings", Bank.SBI, AccountType.BANK_ACCOUNT, digits = null, archived = true)
        assertEquals(AccountMatch.NotFound, matchAccount(Bank.SBI, Instrument.BANK_ACCOUNT, "1234", listOf(noDigits)))
        val other = Account(14, "SBI salary", Bank.SBI, AccountType.BANK_ACCOUNT, "4321")
        assertEquals(AccountMatch.Found(other), matchAccount(Bank.SBI, Instrument.BANK_ACCOUNT, null, listOf(archived, other)))
    }

    /** A row read from an SMS from [bank] on [instrument] naming [digits], matched to [account]. */
    private fun read(bank: Bank, instrument: Instrument, digits: String?, account: Account? = null) =
        entry(1, account, Direction.DEBIT, Kind.SPEND, bank = bank, accountDigits = digits).copy(instrument = instrument)

    @Test
    fun `a row is not added when its SMS names digits that none of your accounts has, or its account is archived`() {
        assertTrue(isNotAdded(read(Bank.ICICI, Instrument.BANK_ACCOUNT, "1234"), accounts), "Digits no account has")
        assertTrue(isNotAdded(read(Bank.SBI, Instrument.CREDIT_CARD, "3456"), accounts), "The digits of an account of another type")
        assertTrue(isNotAdded(read(Bank.ICICI, Instrument.DEBIT_CARD, "1234", ICICI_SAVINGS), accounts), "A debit card not on file")
        val archivedCard = SLICE_CARD.copy(archived = true)
        val withArchived = accounts.map { if (it.id == SLICE_CARD.id) archivedCard else it }
        assertTrue(isNotAdded(read(Bank.SLICE, Instrument.CREDIT_CARD, "4417", archivedCard), withArchived), "An archived card")
        assertTrue(isNotAdded(read(Bank.SLICE, Instrument.CREDIT_CARD, "4417"), withArchived), "Digits only an archived card has")
        val cardSide = entry(2, archivedCard, Direction.DEBIT, Kind.SELF_TRANSFER, accountDigits = null, derived = true)
            .copy(instrument = Instrument.CREDIT_CARD)
        assertTrue(isNotAdded(cardSide, withArchived), "A row whose account you archived, such as a card side made for a card with no digits on file")
    }

    @Test
    fun `a row is added when your account has its digits, and when its SMS names none`() {
        assertFalse(isNotAdded(read(Bank.ICICI, Instrument.BANK_ACCOUNT, "4512", ICICI_SAVINGS), accounts))
        assertFalse(isNotAdded(read(Bank.ICICI, Instrument.DEBIT_CARD, "7788", ICICI_SAVINGS), accounts), "A debit card on file")
        assertFalse(isNotAdded(read(Bank.SBI, Instrument.BANK_ACCOUNT, null, SBI_SAVINGS), accounts))
        assertFalse(isNotAdded(read(Bank.FEDERAL, Instrument.BANK_ACCOUNT, null), accounts), "No digits, no account: counted as before")
        val typed = entry(1, TestAccounts.CASH, Direction.DEBIT, Kind.SPEND).copy(rawSmsId = null)
        assertFalse(isNotAdded(typed, accounts), "A row you entered by hand")
    }
}
