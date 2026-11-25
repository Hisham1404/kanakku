package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.MessageSource
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.ui.model.AccountDraft
import io.github.hisham1404.kanakku.ui.model.NotAddedDigits
import io.github.hisham1404.kanakku.ui.model.NotAddedReason
import io.github.hisham1404.kanakku.ui.model.YourAccount
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Settings > Accounts and cards on the database (decisions 26, 41 and 43). Every account, digit
 * and message is made up, the messages in the shapes of the parser's fixtures.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DatabaseAccountsSourceTest {
    private val ledger = FakeLedger { 0L }
    private var cardChanges = 0
    private val repository = AccountRepository(ledger.accounts, FakeCardCycleDao(), ledger.settings, now = { 0L }, afterCardChange = { cardChanges++ })
    private val found = FoundAccounts(ledger.dao, ledger.accounts, ledger.settings, SmsParser(), now = { 0L })

    private fun TestScope.source() = DatabaseAccountsSource({ repository }, { found }, io = UnconfinedTestDispatcher(testScheduler))

    private val salary = AccountDraft(name = " Salary ", type = AccountType.BANK_ACCOUNT, bank = Bank.ICICI, digits = "512", cardDigits = listOf("8812"))

    @Test
    fun `adding, changing, archiving and bringing back an account each queue a rebuild`() = runTest {
        val source = source()
        val id = source.add(salary)
        assertEquals(1, ledger.rebuildsQueued)
        assertEquals(
            listOf(YourAccount(id, "Salary", AccountType.BANK_ACCOUNT, Bank.ICICI, "512", listOf("8812"), null, null, archived = false)),
            source.accounts.first(),
        )

        source.update(id, salary.copy(digits = "0512", cardDigits = emptyList()))
        assertEquals(2, ledger.rebuildsQueued)
        val changed = source.accounts.first().single()
        assertEquals("0512", changed.digits)
        assertEquals(emptyList(), changed.cardDigits)

        source.setArchived(id, true)
        assertEquals(true, source.accounts.first().single().archived)
        source.setArchived(id, false)
        assertEquals(false, source.accounts.first().single().archived)
        assertEquals(4, ledger.rebuildsQueued)
    }

    @Test
    fun `a card keeps its days, and the bills that came before it are looked at again`() = runTest {
        source().add(AccountDraft("ICICI card", AccountType.CREDIT_CARD, Bank.ICICI, "4001", statementDay = 3, dueDay = 23))
        val card = source().accounts.first().single()
        assertEquals(3, card.statementDay)
        assertEquals(23, card.dueDay)
        assertEquals(1, cardChanges)
    }

    @Test
    fun `a change that is not valid throws and saves nothing`() = runTest {
        val source = source()
        val id = source.add(salary)

        assertFailsWith<IllegalArgumentException> { source.add(salary.copy(digits = "12345678")) }
        assertFailsWith<IllegalArgumentException> { source.update(id, salary.copy(digits = "12")) }
        assertFailsWith<IllegalArgumentException> { source.update(id, salary.copy(type = AccountType.CREDIT_CARD, dueDay = 32)) }
        assertFailsWith<IllegalArgumentException> { source.update(id + 1, salary) }

        assertEquals(1, ledger.rebuildsQueued)
        assertEquals("512", source.accounts.first().single().digits)
    }

    @Test
    fun `cash is not one of the accounts listed`() = runTest {
        ledger.accounts.accounts += AccountEntity(id = 1, name = "Cash", type = AccountType.CASH, bank = null, digits = null, createdAt = 0)
        assertEquals(emptyList(), source().accounts.first())
    }

    @Test
    fun `the digits not added come from the stored SMS and follow your accounts`() = runTest {
        for (day in 11..15) message(day.toLong(), iciciDebit(day))
        message(21, cardCharge(21))
        message(22, cardCharge(22))
        val source = source()
        assertEquals(
            listOf(
                NotAddedDigits(Bank.ICICI, Instrument.BANK_ACCOUNT, "512", 5, NotAddedReason.NEVER_ADDED),
                NotAddedDigits(Bank.ICICI, Instrument.CREDIT_CARD, "4001", 2, NotAddedReason.SEEN_TOO_RARELY),
            ),
            source.notAdded.first(),
        )

        val id = source.add(salary)
        assertEquals(listOf("4001"), source.notAdded.first().map { it.digits })
        source.setArchived(id, true)
        assertEquals(NotAddedReason.ARCHIVED, source.notAdded.first().single { it.digits == "512" }.reason)
    }

    /** A made-up ICICI UPI debit from account XX512 to Kavya Verma. */
    private fun iciciDebit(day: Int) =
        "ICICI Bank Acct XX512 debited for Rs 1${day}0.00 on $day-Nov-26; KAVYA VERMA credited. UPI:6045123987$day. " +
            "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000."

    /** A made-up ICICI card charge on card XX4001. */
    private fun cardCharge(day: Int) =
        "INR 4${day}0.00 spent using ICICI Bank Card XX4001 on $day-Nov-26 on QUILLFEATHER STORES. Avl Limit: INR 54,320.00. " +
            "If not you, call 1800000000/SMS BLOCK 4001 to 9000000000"

    private fun message(id: Long, body: String) = ledger.dao.add(
        RawMessageEntity(
            id = id, sender = "AX-ICICIT-S", body = body, receivedAt = 1_795_000_000_000L + id, sentAt = null, subId = null,
            source = MessageSource.INBOX_SCAN, dedupeKey = "key-$id", parseStatus = ParseStatus.TRANSACTION,
        ),
    )
}
