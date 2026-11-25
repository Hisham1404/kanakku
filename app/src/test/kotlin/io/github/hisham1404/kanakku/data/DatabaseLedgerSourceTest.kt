package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.CardCycleEntity
import io.github.hisham1404.kanakku.data.db.MessageSource
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.data.db.TransactionEntity
import io.github.hisham1404.kanakku.data.db.TxnSource
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.LeftOut
import io.github.hisham1404.kanakku.ui.model.BankAccount
import io.github.hisham1404.kanakku.ui.model.LastBill
import io.github.hisham1404.kanakku.ui.model.NotCountedKind
import io.github.hisham1404.kanakku.ui.model.NotCountedTotal
import io.github.hisham1404.kanakku.ui.model.buildInsightsUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The ledger the screens read from the database (decision 14), on the in-memory DAOs in Fakes.kt.
 * Every row, amount and date is made up. The fakes give each read a snapshot, so each check makes
 * a new source, as a screen opened after the change would.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DatabaseLedgerSourceTest {
    private val ledger = FakeLedger { 0L }
    private val cycles = FakeCardCycleDao()
    private val accountRepository = AccountRepository(ledger.accounts, cycles, ledger.settings, now = { 0L })
    private val rawMessages = FakeRawMessageDao()
    private val messages = RawMessageRepository(rawMessages, now = { 0L })

    /** Noon on 20 November 2026 in India. */
    private val clock = Clock.fixed(LocalDateTime.of(2026, 11, 20, 12, 0).atZone(IST).toInstant(), IST)

    private val savings = AccountEntity(id = 1, name = "ICICI savings", type = AccountType.BANK_ACCOUNT, bank = Bank.ICICI, digits = "512", createdAt = 0)
    private val card = AccountEntity(
        id = 2, name = "ICICI card", type = AccountType.CREDIT_CARD, bank = Bank.ICICI, digits = "4001",
        statementDay = 3, dueDay = 23, createdAt = 0,
    )

    init {
        ledger.accounts.accounts += listOf(savings, card)
    }

    // Made-up words, so the test shows they come from the container, not from a constant.
    private val cashLabels = ManualRowLabels(title = "Spent in cash", account = "Wallet")

    private fun nov(day: Int): LocalDate = LocalDate.of(2026, 11, day)

    private fun at(date: LocalDate, hour: Int = 10): Long = date.atTime(hour, 0).atZone(IST).toInstant().toEpochMilli()

    private fun TestScope.source() = DatabaseLedgerSource(
        ledger = { ledger.repository },
        accounts = { accountRepository },
        categoryList = { ledger.categories },
        settings = { ledger.settings },
        messages = { messages },
        clock = clock,
        scope = backgroundScope,
        manualLabels = cashLabels,
        io = UnconfinedTestDispatcher(testScheduler),
        work = UnconfinedTestDispatcher(testScheduler),
    )

    /** Stores an SMS row on [account], linked to the row [linkedTo] when it is one side of a pair. */
    private fun row(
        id: Long,
        kind: Kind,
        amountPaise: Long,
        date: LocalDate,
        account: AccountEntity = savings,
        direction: Direction = Direction.DEBIT,
        receivedAt: Long = at(date),
        balancePaise: Long? = null,
        excluded: Boolean = false,
        keptAside: Boolean = false,
        handCounted: Boolean? = null,
        linkedTo: Long? = null,
    ) {
        ledger.dao.transactions += TransactionEntity(
            id = id,
            rawMessageId = id,
            source = TxnSource.SMS,
            accountId = account.id,
            accountType = account.type,
            bank = account.bank,
            instrument = if (account.type == AccountType.CREDIT_CARD) Instrument.CREDIT_CARD else Instrument.BANK_ACCOUNT,
            accountDigits = account.digits,
            amountPaise = amountPaise,
            direction = direction,
            kind = kind,
            kindReason = "Made up for this test",
            kindSure = true,
            counterparty = "Blue Lotus Bakery",
            balancePaise = balancePaise,
            txnDate = date,
            receivedAt = receivedAt,
            excluded = excluded,
            keptAside = keptAside,
            handCounted = handCounted,
            linkedTxnId = linkedTo,
            createdAt = 0,
            updatedAt = 0,
        )
    }

    @Test
    fun `the cash switch decides whether a withdrawal adds to spend, and counting it by hand wins`() = runTest {
        row(1, Kind.CASH_WITHDRAWAL, 200_000, nov(10))
        assertEquals(200_000L, source().transactions.first().single().counting.spendPaise, "The switch is on by default")

        ledger.settings.setCountCashWithdrawals(false)
        assertEquals(0L, source().transactions.first().single().counting.spendPaise)

        ledger.dao.transactions.replaceAll { it.copy(handCounted = true) }
        assertEquals(200_000L, source().transactions.first().single().counting.spendPaise)
    }

    @Test
    fun `money moved between your own accounts is counted once in Insights, though both sides are rows`() = runTest {
        val sbi = AccountEntity(id = 3, name = "SBI savings", type = AccountType.BANK_ACCOUNT, bank = Bank.SBI, digits = "2649", createdAt = 0)
        ledger.accounts.accounts += sbi
        // A card bill: the bank's debit and the card's credit, linked both ways, as the pipeline pairs them.
        row(1, Kind.CARD_PAYMENT, 2_154_000, nov(18), linkedTo = 2)
        row(2, Kind.CARD_PAYMENT, 2_154_000, nov(18), account = card, direction = Direction.CREDIT, linkedTo = 1)
        // ₹25,000 from savings to SBI.
        row(3, Kind.SELF_TRANSFER, 2_500_000, nov(15), linkedTo = 4)
        row(4, Kind.SELF_TRANSFER, 2_500_000, nov(15), account = sbi, direction = Direction.CREDIT, linkedTo = 3)
        val once = listOf(NotCountedTotal(NotCountedKind.SelfTransfers, 2_500_000), NotCountedTotal(NotCountedKind.CardBills, 2_154_000))

        suspend fun notCounted() =
            buildInsightsUiState(source().transactions.first(), Categories.DEFAULT, emptyList(), nov(20), showAllCategories = false).notCounted
        assertEquals(once, notCounted())

        // A sending side that counts nowhere, here because its account is not added: the side that arrived counts the move.
        ledger.dao.transactions.replaceAll { if (it.id == 3L) it.copy(notAdded = true) else it }
        assertEquals(once, notCounted())
    }

    @Test
    fun `the months are those with a row the lists show, newest first`() = runTest {
        row(1, Kind.SPEND, 50_000, nov(10))
        row(2, Kind.SPEND, 20_000, LocalDate.of(2026, 9, 14))
        row(3, Kind.SPEND, 20_000, LocalDate.of(2026, 10, 2), excluded = true)
        row(4, Kind.SPEND, 20_000, LocalDate.of(2026, 8, 2), keptAside = true)
        assertEquals(listOf(YearMonth.of(2026, 11), YearMonth.of(2026, 9)), source().months.first())
    }

    @Test
    fun `the spendline runs to today in this month, to the last day in a past one, and is empty with no rows`() = runTest {
        row(1, Kind.SPEND, 50_000, nov(3))
        row(2, Kind.SPEND, 20_000, LocalDate.of(2026, 10, 30))
        val source = source()

        val november = source.cumulativeSpend(YearMonth.of(2026, 11)).first()
        assertEquals(20, november.size)
        assertEquals(listOf(0L, 0L, 50_000L), november.take(3))
        assertEquals(50_000L, november.last())

        val october = source.cumulativeSpend(YearMonth.of(2026, 10)).first()
        assertEquals(31, october.size)
        assertEquals(listOf(0L, 20_000L, 20_000L), october.takeLast(3))

        assertEquals(emptyList(), source.cumulativeSpend(YearMonth.of(2026, 9)).first())
    }

    @Test
    fun `a cash spend you add is a manual row, always counted, shown as a cash spend`() = runTest {
        ledger.settings.setCountCashWithdrawals(false)
        val id = source().addCashSpend(45_000, Categories.FOOD, LocalDateTime.of(2026, 11, 20, 9, 30))

        val added = source().transactions.first().single { it.id == id }
        assertEquals(Kind.SPEND, added.kind)
        assertEquals(45_000L, added.amountPaise)
        assertEquals(45_000L, added.counting.spendPaise)
        // The words come from strings.xml through the container, not from code.
        assertEquals("Spent in cash", added.title)
        assertEquals("Wallet", added.accountLabel)
        assertEquals(Categories.FOOD, added.category?.key)
        assertEquals(LocalDateTime.of(2026, 11, 20, 9, 30), added.dateTime)
        assertNull(added.sms)
    }

    @Test
    fun `a category answer is saved and learned, and Always saves a rule too`() = runTest {
        row(1, Kind.SPEND, 50_000, nov(10))
        row(2, Kind.SPEND, 20_000, nov(11))
        val source = source()

        source.confirmCategory(listOf(1), Categories.FOOD, always = false)
        assertTrue(ledger.rules.rules.isEmpty(), "Only Always saves a rule")
        assertEquals(1, ledger.memory.entries.size, "The answer is learned for the payee")
        assertEquals(1, ledger.rebuildsQueued, "The payee's other rows take it in a rebuild")

        source.confirmCategory(listOf(2), Categories.GROCERIES, always = true)
        assertEquals(Categories.GROCERIES, ledger.rules.rules.single().categoryKey)
        assertEquals(2, ledger.rebuildsQueued)
        assertEquals(Categories.GROCERIES, source().transactions.first().single { it.id == 2L }.category?.key)
    }

    @Test
    fun `a row you say does not count is left out by you`() = runTest {
        row(1, Kind.SPEND, 50_000, nov(10))
        source().setCountedInSpend(1, counted = false)

        val counting = source().transactions.first().single().counting
        assertEquals(LeftOut.BY_YOU, counting.leftOut)
        assertEquals(0L, counting.spendPaise)
    }

    @Test
    fun `a bank account shows the balance from its latest SMS that gave one, and none before`() = runTest {
        ledger.accounts.accounts += AccountEntity(id = 3, name = "Old SBI", type = AccountType.BANK_ACCOUNT, bank = Bank.SBI, digits = "777", archived = true, createdAt = 0)
        assertEquals(listOf(BankAccount(1, "ICICI savings ••512", null, null)), source().bankAccounts.first())

        row(1, Kind.SPEND, 10_000, nov(8), balancePaise = 1_200_000)
        row(2, Kind.SPEND, 10_000, nov(9), balancePaise = 900_000)
        row(3, Kind.SPEND, 10_000, nov(10))
        row(4, Kind.SPEND, 10_000, nov(11), balancePaise = 5, keptAside = true)
        assertEquals(
            listOf(BankAccount(1, "ICICI savings ••512", 900_000, LocalDateTime.of(2026, 11, 9, 10, 0))),
            source().bankAccounts.first(),
        )
    }

    @Test
    fun `a card bill is paid once the card payments since its statement add up, and Mark paid and Undo change it`() = runTest {
        // A ₹5,000 bill whose SMS came on 5 November, with no due date of its own.
        cycles.cycles += CardCycleEntity(id = 1, accountId = card.id, statementDate = null, totalDuePaise = 500_000, minDuePaise = 25_000, dueDate = null, rawMessageId = 50)
        cycles.receivedAt[50] = at(nov(5))
        row(1, Kind.SPEND, 45_000, nov(7), account = card)
        row(2, Kind.CARD_PAYMENT, 300_000, nov(12), account = card, direction = Direction.CREDIT)
        // A duplicate alert of a payment is not a second payment.
        row(3, Kind.CARD_PAYMENT, 300_000, nov(12), account = card, direction = Direction.CREDIT, excluded = true)

        val due = source().cards.first().single()
        // The card's due day stands in for the missing due date (decision 26).
        assertEquals(LastBill.Due(500_000, nov(23)), due.lastBill)
        assertEquals(45_000L, due.unbilledPaise)
        assertEquals(245_000L, due.owedPaise)
        assertEquals(LocalDate.of(2026, 12, 3), due.nextStatementOn)

        row(4, Kind.CARD_PAYMENT, 200_000, nov(18), account = card, direction = Direction.CREDIT)
        assertEquals(LastBill.Paid(500_000, nov(18)), source().cards.first().single().lastBill)

        ledger.dao.transactions.removeAll { it.id == 4L }
        source().setLastBillPaid(card.id, paid = true)
        assertEquals(nov(20), cycles.cycles.single().paidOn)
        assertEquals(LastBill.Paid(500_000, nov(20)), source().cards.first().single().lastBill)

        source().setLastBillPaid(card.id, paid = false)
        assertNull(cycles.cycles.single().paidOn)
        assertEquals(LastBill.Due(500_000, nov(23)), source().cards.first().single().lastBill)
    }

    @Test
    fun `unknown messages say whether you kept them, and not money takes one out of the queue`() = runTest {
        fun unknown(id: Long, kept: Boolean = false) = RawMessageEntity(
            id = id, sender = "AX-ICICIT-S", body = "Made-up message $id", receivedAt = at(nov(1)), sentAt = null, subId = null,
            source = MessageSource.INBOX_SCAN, dedupeKey = "key-$id", parseStatus = ParseStatus.UNKNOWN, kept = kept,
        )
        rawMessages.rows += listOf(unknown(1), unknown(2, kept = true), unknown(3))

        assertEquals(listOf(false, true, false), source().unknownMessages.first().map { it.kept })
        assertEquals(2, source().unknownMessageCount.first())

        source().markNotMoney(1)
        source().keepMessage(3)
        assertEquals(ParseStatus.NOT_MONEY, rawMessages.rows.single { it.id == 1L }.parseStatus)
        assertTrue(rawMessages.rows.single { it.id == 3L }.kept)
        assertEquals(0, source().unknownMessageCount.first())
    }

    @Test
    fun `nothing opens the database until a screen watches, and then only on the io dispatcher`() = runTest {
        val disk = Executors.newSingleThreadExecutor { Thread(it, "disk") }.asCoroutineDispatcher()
        val openedOn = mutableListOf<String>()
        val source = DatabaseLedgerSource(
            ledger = { openedOn += Thread.currentThread().name; ledger.repository },
            accounts = { openedOn += Thread.currentThread().name; accountRepository },
            categoryList = { ledger.categories },
            settings = { openedOn += Thread.currentThread().name; ledger.settings },
            messages = { messages },
            clock = clock,
            scope = backgroundScope,
            manualLabels = cashLabels,
            io = disk,
        )
        assertTrue(openedOn.isEmpty())

        source.transactions.first()
        assertFalse(openedOn.isEmpty())
        // The coroutine debugger adds the coroutine's name after the thread's.
        assertTrue(openedOn.all { it.startsWith("disk") }, "opened on $openedOn")
        disk.close()
    }
}
