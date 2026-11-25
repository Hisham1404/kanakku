package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Instrument
import kotlin.test.Test
import kotlin.test.assertEquals

/** Decision 43: the accounts the first scan finds, from invented transactions. Every number of digits here is made up. */
class AccountInferenceTest {
    private var nextSms = 1L

    /** [count] transactions from [bank] on [instrument] that name [digits]. */
    private fun named(count: Int, bank: Bank, instrument: Instrument, digits: String?): List<SmsTransaction> =
        List(count) { SmsTransaction(nextSms++, bank, txn(instrument = instrument, digits = digits), at("10:00")) }

    @Test
    fun `digits named in five transactions or more become an account, ordered by bank and then instrument`() {
        val found = inferAccounts(
            named(5, Bank.SBI, Instrument.BANK_ACCOUNT, "3456") +
                named(6, Bank.ICICI, Instrument.CREDIT_CARD, "4001") +
                named(7, Bank.ICICI, Instrument.BANK_ACCOUNT, "512"),
        )

        assertEquals(
            listOf(
                Account(1, "ICICI Bank account", Bank.ICICI, AccountType.BANK_ACCOUNT, "512"),
                Account(2, "ICICI Bank card", Bank.ICICI, AccountType.CREDIT_CARD, "4001"),
                Account(3, "State Bank of India account", Bank.SBI, AccountType.BANK_ACCOUNT, "3456"),
            ),
            found.accounts,
        )
        assertEquals(mapOf(1L to 7, 2L to 6, 3L to 5), found.seenIn)
        assertEquals(emptyList(), found.notFound)
    }

    @Test
    fun `forms of one number that end one another are one account, in the commonest form`() {
        val found = inferAccounts(
            named(2, Bank.SBI, Instrument.BANK_ACCOUNT, "123456") + named(3, Bank.SBI, Instrument.BANK_ACCOUNT, "3456"),
        )

        assertEquals(listOf("3456"), found.accounts.map { it.digits })
        assertEquals(mapOf(1L to 5), found.seenIn)
    }

    @Test
    fun `digits named fewer than five times are listed as not found, seen too rarely`() {
        val found = inferAccounts(
            named(5, Bank.SBI, Instrument.BANK_ACCOUNT, "3456") + named(4, Bank.SLICE, Instrument.CREDIT_CARD, "4417"),
        )

        assertEquals(listOf("3456"), found.accounts.map { it.digits })
        assertEquals(
            listOf(DigitsNotFound(Bank.SLICE, Instrument.CREDIT_CARD, "4417", 4, NotFoundReason.SEEN_TOO_RARELY)),
            found.notFound,
        )
    }

    @Test
    fun `a debit card joins its bank's only bank account, and stays not found when the bank has two`() {
        val oneAccount = inferAccounts(
            named(5, Bank.ICICI, Instrument.BANK_ACCOUNT, "512") + named(5, Bank.ICICI, Instrument.DEBIT_CARD, "7788"),
        )
        assertEquals(listOf("7788"), oneAccount.accounts.single().cardDigits)
        assertEquals(0, oneAccount.unattachedDebitCards)

        val twoAccounts = inferAccounts(
            named(5, Bank.ICICI, Instrument.BANK_ACCOUNT, "512") +
                named(5, Bank.ICICI, Instrument.BANK_ACCOUNT, "4321") +
                named(6, Bank.ICICI, Instrument.DEBIT_CARD, "7788"),
        )
        assertEquals(listOf(emptyList<String>(), emptyList()), twoAccounts.accounts.map { it.cardDigits })
        assertEquals(
            listOf(DigitsNotFound(Bank.ICICI, Instrument.DEBIT_CARD, "7788", 6, NotFoundReason.NO_SINGLE_BANK_ACCOUNT)),
            twoAccounts.notFound,
        )
        assertEquals(1, twoAccounts.unattachedDebitCards)
    }

    @Test
    fun `a debit card that joins an account keeps how many transactions named it, and prints no digits`() {
        val found = inferAccounts(
            named(5, Bank.ICICI, Instrument.BANK_ACCOUNT, "512") +
                named(6, Bank.ICICI, Instrument.DEBIT_CARD, "7788") +
                named(5, Bank.ICICI, Instrument.DEBIT_CARD, "9142"),
        )

        assertEquals(listOf("7788", "9142"), found.accounts.single().cardDigits)
        assertEquals(listOf(JoinedCard(1, "7788", 6), JoinedCard(1, "9142", 5)), found.joinedCards)
        assertEquals("JoinedCard(accountId=1, transactions=6)", found.joinedCards.first().toString())
    }

    @Test
    fun `a message that names no digits, or digits that are not 3 to 6 digits, makes no account`() {
        val found = inferAccounts(
            named(5, Bank.SBI, Instrument.BANK_ACCOUNT, null) + named(5, Bank.SBI, Instrument.BANK_ACCOUNT, "12") +
                named(5, Bank.SBI, Instrument.BANK_ACCOUNT, "12345678"),
        )

        assertEquals(emptyList(), found.accounts)
        assertEquals(emptyList(), found.notFound)
    }
}
