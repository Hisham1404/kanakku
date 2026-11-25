package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.MessageSource
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.NotFoundReason
import io.github.hisham1404.kanakku.sms.InboxScanner
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The accounts the first scan finds become yours, once (decisions 26 and 43). Every message is
 * made up, in the shapes of the parser's fixtures.
 */
class FoundAccountsTest {
    private val parse = FakeParseDao(FakeAccountDao())
    private val accounts = FakeAccountDao()
    private val settingsDao = FakeSettingsDao()
    private var rebuildsQueued = 0
    private var cardChanges = 0
    private val settings = SettingsRepository(settingsDao, inTransaction = { block -> block() }, queueRebuildWork = { rebuildsQueued++ })
    private val found = FoundAccounts(parse, accounts, settings, SmsParser(), now = { 7L }, afterCardChange = { cardChanges++ })

    /** A made-up ICICI UPI debit from account XX512 to Kavya Verma, one per day. */
    private fun iciciDebit(day: Int) =
        "ICICI Bank Acct XX512 debited for Rs 1${day}0.00 on ${day}-Nov-26; KAVYA VERMA credited. UPI:6045123987${day}. " +
            "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000."

    /** A made-up ICICI card charge on card XX4001. */
    private fun cardCharge(day: Int) =
        "INR 4${day}0.00 spent using ICICI Bank Card XX4001 on ${day}-Nov-26 on QUILLFEATHER STORES. Avl Limit: INR 54,320.00. " +
            "If not you, call 1800000000/SMS BLOCK 4001 to 9000000000"

    /** A made-up SBI UPI debit from account X4001, one per day. */
    private fun sbiDebit(day: Int) =
        "Dear UPI user A/C X4001 debited by ${day}0.0 on date ${day}Nov26 trf to RIVERSIDE CAFE Refno 604512398765. If not u? call 1800000000. -SBI"

    /** A made-up SBI debit card payment with card X7788, one per day. */
    private fun sbiCardSpend(day: Int) =
        "Dear Customer, transaction number 604512398778 for Rs.${day}0.00 by SBI Debit Card X7788 done at 40011234 on ${day}Nov26 at 19:42:10. " +
            "If not done by you, forward this SMS to 9000000000/ call 1800000000/1800000000 to block card."

    private fun stored(id: Long, body: String, status: ParseStatus = ParseStatus.PENDING, sender: String = "AX-ICICIT-S") = parse.add(
        RawMessageEntity(
            id = id,
            sender = sender,
            body = body,
            receivedAt = 1_795_000_000_000L + id,
            sentAt = null,
            subId = null,
            source = MessageSource.INBOX_SCAN,
            dedupeKey = "key-$id",
            parseStatus = status,
        ),
    )

    /** Five debits from the savings account and two card charges: one account, one card seen too rarely. */
    private fun inbox() {
        for (day in 11..15) stored(day.toLong(), iciciDebit(day), if (day % 2 == 0) ParseStatus.TRANSACTION else ParseStatus.PENDING)
        stored(21, cardCharge(21))
        stored(22, cardCharge(22))
    }

    @Test
    fun `nothing is made before the first scan is done`() = runTest {
        inbox()
        assertEquals(0, found.createOnce())
        assertTrue(accounts.accounts.isEmpty())
    }

    @Test
    fun `after the first scan the accounts it found are made once, with the rebuild that brings their rows in`() = runTest {
        inbox()
        settingsDao.values[InboxScanner.KEY_FIRST_SCAN_DONE_AT] = "1"

        assertEquals(1, found.createOnce())
        val account = accounts.accounts.single()
        assertEquals(Bank.ICICI, account.bank)
        assertEquals(AccountType.BANK_ACCOUNT, account.type)
        assertEquals("512", account.digits)
        assertEquals(1, rebuildsQueued)
        assertTrue(found.created())

        // Once only: a later catch-up makes nothing.
        assertEquals(0, found.createOnce())
        assertEquals(1, accounts.accounts.size)
        assertEquals(0, cardChanges, "No card was made")
    }

    @Test
    fun `once made, a later scan makes nothing and asks for no rebuild, even after you change the account`() = runTest {
        inbox()
        settingsDao.values[InboxScanner.KEY_FIRST_SCAN_DONE_AT] = "1"
        assertEquals(1, found.createOnce())
        // You corrected the account's digits, so the inbox's 512 is no longer on file.
        accounts.accounts.replaceAll { it.copy(digits = "7700") }

        assertEquals(0, found.createOnce())
        assertEquals(listOf("7700"), accounts.accounts.map { it.digits })
        assertEquals(1, rebuildsQueued)
    }

    @Test
    fun `an account you already have is not made twice`() = runTest {
        inbox()
        settingsDao.values[InboxScanner.KEY_FIRST_SCAN_DONE_AT] = "1"
        accounts.insert(AccountEntity(name = "My ICICI", type = AccountType.BANK_ACCOUNT, bank = Bank.ICICI, digits = "512", archived = true, createdAt = 0))

        assertEquals(0, found.createOnce())
        assertEquals(listOf("My ICICI"), accounts.accounts.map { it.name })
    }

    @Test
    fun `an account you already have gets the debit card the scan found on it`() = runTest {
        for (day in 11..15) {
            stored(day.toLong(), sbiDebit(day), sender = "VM-SBIUPI-S")
            stored(day + 20L, sbiCardSpend(day), sender = "AX-ATMSBI-S")
        }
        settingsDao.values[InboxScanner.KEY_FIRST_SCAN_DONE_AT] = "1"
        // You added the account before the scan was done, without its card.
        val id = accounts.insert(AccountEntity(name = "SBI savings", type = AccountType.BANK_ACCOUNT, bank = Bank.SBI, digits = "4001", createdAt = 0))

        assertEquals(0, found.createOnce())
        assertEquals(listOf("SBI savings"), accounts.accounts.map { it.name })
        // The card's payments count once the rebuild runs.
        assertEquals(listOf("7788"), accounts.cards.filter { it.accountId == id }.map { it.digits })
        assertEquals(1, rebuildsQueued)
    }

    @Test
    fun `digits seen too rarely are listed, not made`() = runTest {
        inbox()
        val inferred = found.infer()
        val rare = inferred.notFound.single()
        assertEquals("4001", rare.digits)
        assertEquals(2, rare.transactions)
        assertEquals(NotFoundReason.SEEN_TOO_RARELY, rare.reason)
    }
}
