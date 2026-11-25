package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.MessageSource
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.data.db.TransactionEntity
import io.github.hisham1404.kanakku.data.db.TxnSource
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.parser.Template
import io.github.hisham1404.kanakku.parser.TemplateSet
import io.github.hisham1404.kanakku.parser.categories.CategoryLayer
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.ReviewReason
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The parse step end to end with the real parser and ledger pipeline, against the in-memory DAOs
 * in Fakes.kt. Every message is made up, in the shapes of the parser's fixtures.
 */
class ParseRunnerTest {
    private var clock = 5_000L
    private val ledger = FakeLedger { clock }
    private val dao = ledger.dao
    private val runner = ledger.runner()

    private val iciciBankVersion = SmsParser().versions().getValue("icici-bank")
    private val iciciCardVersion = SmsParser().versions().getValue("icici-card")
    private val receivedAt = ZonedDateTime.parse("2026-11-21T10:15:00+05:30").toInstant().toEpochMilli()
    private val dayMs = 24 * 60 * 60 * 1_000L

    private val iciciSavings = AccountEntity(id = 1, name = "ICICI savings", type = AccountType.BANK_ACCOUNT, bank = Bank.ICICI, digits = "512", createdAt = 0)
    private val iciciCard = AccountEntity(id = 3, name = "ICICI card", type = AccountType.CREDIT_CARD, bank = Bank.ICICI, digits = "4001", createdAt = 0)
    private val sliceCard = AccountEntity(id = 5, name = "slice card", type = AccountType.CREDIT_CARD, bank = Bank.SLICE, digits = null, createdAt = 0)

    private val upiDebit =
        "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; ROHAN MEHRA credited. UPI:604512398765. " +
            "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000."
    private val statement =
        "ICICI Bank Credit Card XX4001 Statement is sent to ab**********yz@example.com. " +
            "Total of Rs 12,345.00 or minimum of Rs 620.00 is due by 02-DEC-26."
    private val notUnderstood =
        "We're unable to confirm UPI Payment txn of 1250.00 on ICICI Bank Savings Acc XX512 on 21-NOV-26. " +
            "To dispute call 1800000000. To unblock call 1800000000 or 9000000000 if not in India"
    private val sliceReminder = "Rs. 12,345 is due on your slice credit card by 5th Dec 2026. Pay now in the slice app - slice"

    private fun stored(id: Long, body: String, sender: String = "AX-ICICIT-S", receivedAt: Long = this.receivedAt) = RawMessageEntity(
        id = id,
        sender = sender,
        body = body,
        receivedAt = receivedAt,
        sentAt = null,
        subId = null,
        source = MessageSource.LIVE,
        dedupeKey = "key-$id",
    ).also(dao::add)

    /** A row an earlier parser made from message [rawMessageId], as a newer one finds it stored. */
    private fun oldRow(rawMessageId: Long, amountPaise: Long) = TransactionEntity(
        rawMessageId = rawMessageId,
        source = TxnSource.SMS,
        bank = Bank.ICICI,
        instrument = Instrument.BANK_ACCOUNT,
        accountDigits = "512",
        amountPaise = amountPaise,
        direction = Direction.DEBIT,
        kind = Kind.SPEND,
        kindReason = "An earlier parse",
        kindSure = false,
        channel = Channel.UPI,
        counterparty = "ROHAN MEHRA",
        reference = "604512398765",
        txnDate = LocalDate.of(2026, 11, 21),
        receivedAt = receivedAt,
        createdAt = 1,
        updatedAt = 1,
    )

    @Test
    fun `a bank alert becomes a ledger row, and the message records who parsed it`() = runTest {
        // The account the alert names is yours: a row whose account is not added counts nowhere and asks nothing (decision 26).
        dao.accounts += iciciSavings
        stored(1, upiDebit)

        assertEquals(0, runner.parse(listOf(1)))

        val message = dao.messages.getValue(1)
        assertEquals(ParseStatus.TRANSACTION, message.parseStatus)
        assertEquals("icici-bank", message.parserSet)
        assertEquals(iciciBankVersion, message.parserVersion)
        assertEquals(5_000L, message.parsedAt)

        val row = dao.transactions.single()
        assertEquals(1L, row.rawMessageId)
        assertEquals(iciciSavings.id, row.accountId)
        assertEquals(124_000L, row.amountPaise)
        assertEquals(Direction.DEBIT, row.direction)
        assertEquals("512", row.accountDigits)
        assertEquals("ROHAN MEHRA", row.counterparty)
        assertEquals("604512398765", row.reference)
        assertEquals(LocalDate.of(2026, 11, 21), row.txnDate)
        assertEquals(Kind.SPEND, row.kind)
        // A payment to a person no one has labelled waits in People for review.
        assertEquals("people", row.categoryKey)
        assertEquals(CategoryLayer.PERSON_DEFAULT, row.categoryLayer)
        assertTrue(ReviewReason.CATEGORY in row.reviewReasons)
        assertTrue(row.needsReview)
        assertTrue(row.kindReason.isNotBlank())
    }

    @Test
    fun `parsing a message a second time changes nothing`() = runTest {
        stored(1, upiDebit)
        runner.parse(listOf(1))
        val first = dao.transactions.single()

        clock = 9_000L
        runner.parse(listOf(1))

        assertEquals(first, dao.transactions.single())
        assertEquals(5_000L, dao.messages.getValue(1).parsedAt)
    }

    /** Marks message [id] as read by the version before the current one of [set]. */
    private fun readByOlderVersion(id: Long, status: ParseStatus, set: String, currentVersion: Int) {
        dao.messages[id] = dao.messages.getValue(id).copy(
            parseStatus = status,
            parserSet = set,
            parserVersion = currentVersion - 1,
            parsedAt = 100,
        )
    }

    @Test
    fun `a message an older parser read differently has its row corrected in place, by a rebuild`() = runTest {
        stored(1, upiDebit)
        readByOlderVersion(1, ParseStatus.TRANSACTION, "icici-bank", iciciBankVersion)
        val oldId = dao.insertTransaction(oldRow(rawMessageId = 1, amountPaise = 12_400).copy(handCategoryKey = "food", note = "lunch with Rohan"))

        runner.parse(listOf(1))

        // The batch asked for a rebuild and queued it once; the rebuild runs as work of its own.
        assertEquals(1, ledger.rebuildsQueued)
        assertTrue(runner.rebuildLedgerIfNeeded())

        val row = dao.transactions.single()
        assertEquals(oldId, row.id)
        assertEquals(124_000L, row.amountPaise)
        // What you set by hand stays (decision 4), and the rows are worked out again.
        assertEquals("food", row.categoryKey)
        assertEquals(CategoryLayer.MANUAL, row.categoryLayer)
        assertEquals("lunch with Rohan", row.note)
        assertFalse(ReviewReason.CATEGORY in row.reviewReasons)
        assertEquals(iciciBankVersion, dao.messages.getValue(1).parserVersion)
        assertFalse(ledger.settings.isLedgerRebuildNeeded())
    }

    @Test
    fun `a newer parser that reads a message as before leaves its row as it is`() = runTest {
        stored(1, upiDebit)
        runner.parse(listOf(1))
        val first = dao.transactions.single()
        readByOlderVersion(1, ParseStatus.TRANSACTION, "icici-bank", iciciBankVersion)

        clock = 9_000L
        runner.parse(listOf(1))

        assertEquals(listOf(first), dao.transactions)
        assertEquals(iciciBankVersion, dao.messages.getValue(1).parserVersion)
        assertEquals(9_000L, dao.messages.getValue(1).parsedAt)
        assertFalse(ledger.settings.isLedgerRebuildNeeded())
        assertEquals(0, ledger.rebuildsQueued)
    }

    @Test
    fun `a message that no longer reports money moving loses its row`() = runTest {
        stored(1, notUnderstood, sender = "JX-ICICIT-S")
        readByOlderVersion(1, ParseStatus.TRANSACTION, "icici-bank", iciciBankVersion)
        dao.insertTransaction(oldRow(rawMessageId = 1, amountPaise = 125_000))

        runner.parse(listOf(1))

        assertEquals(ParseStatus.UNKNOWN, dao.messages.getValue(1).parseStatus)
        assertTrue(dao.transactions.isEmpty())
        // The rebuild that puts right any row linked to it is queued, and runs.
        assertEquals(1, ledger.rebuildsQueued)
        assertTrue(runner.rebuildLedgerIfNeeded())
        assertFalse(ledger.settings.isLedgerRebuildNeeded())
    }

    @Test
    fun `a stored message the parser now reads as an OTP is forgotten, with its rows`() = runTest {
        stored(1, "Your OTP for login is 482913. Do not share it with anyone.")
        dao.insertTransaction(oldRow(rawMessageId = 1, amountPaise = 50_000))

        runner.parse(listOf(1))

        assertNull(dao.messages[1])
        assertTrue(dao.transactions.isEmpty())
    }

    @Test
    fun `a stored transaction that the OTP detector now reads as an OTP is forgotten by a rebuild, not kept`() = runTest {
        // An older detector let this OTP through as a card payment, and its set is still at the same version.
        stored(1, "Your OTP is 482913 for Rs 1,500.00 to be debited from ICICI Bank Credit Card XX4001", sender = "AD-ICICIT-S")
        dao.messages[1] = dao.messages.getValue(1).copy(
            parseStatus = ParseStatus.TRANSACTION,
            parserSet = "icici-card",
            parserVersion = iciciCardVersion,
            parsedAt = 100,
        )
        dao.insertTransaction(oldRow(rawMessageId = 1, amountPaise = 150_000))
        ledger.settings.markLedgerRebuildNeeded()

        assertTrue(runner.rebuildLedgerIfNeeded())

        assertNull(dao.messages[1], "An OTP is never kept (CLAUDE.md rule 5)")
        assertTrue(dao.transactions.isEmpty())
        assertFalse(ledger.settings.isLedgerRebuildNeeded(), "The rebuild that forgot it asks for no other")
    }

    @Test
    fun `a message no template understands goes to the unknown queue and nothing else`() = runTest {
        stored(1, notUnderstood, sender = "JX-ICICIT-S")

        runner.parse(listOf(1))

        val message = dao.messages.getValue(1)
        assertEquals(ParseStatus.UNKNOWN, message.parseStatus)
        assertNull(message.parserSet)
        assertNull(message.parserVersion)
        assertTrue(dao.transactions.isEmpty())
        assertTrue(dao.cardCycles.isEmpty())
    }

    @Test
    fun `a card statement becomes a card cycle when the card is known`() = runTest {
        dao.accounts += AccountEntity(
            id = 3,
            name = "ICICI card",
            type = AccountType.CREDIT_CARD,
            bank = Bank.ICICI,
            digits = "4001",
            createdAt = 0,
        )
        stored(1, statement, sender = "AD-ICICIT-S")

        runner.parse(listOf(1))

        assertEquals(ParseStatus.CARD_BILL, dao.messages.getValue(1).parseStatus)
        val cycle = dao.cardCycles.single()
        assertEquals(3L, cycle.accountId)
        assertEquals(1_234_500L, cycle.totalDuePaise)
        assertEquals(62_000L, cycle.minDuePaise)
        assertEquals(LocalDate.of(2026, 12, 2), cycle.dueDate)
        assertEquals(1L, cycle.rawMessageId)
    }

    @Test
    fun `a card statement for a card you have not added only records its status`() = runTest {
        stored(1, statement, sender = "AD-ICICIT-S")

        runner.parse(listOf(1))

        assertEquals(ParseStatus.CARD_BILL, dao.messages.getValue(1).parseStatus)
        assertTrue(dao.cardCycles.isEmpty())
    }

    @Test
    fun `two due reminders for the same card and due date make one statement`() = runTest {
        dao.accounts += sliceCard
        stored(1, sliceReminder, sender = "JD-SLCBNK-S", receivedAt = receivedAt)
        stored(2, sliceReminder, sender = "JD-SLCBNK-S", receivedAt = receivedAt + 3 * dayMs)

        assertEquals(0, runner.parse(listOf(1, 2)))

        assertEquals(ParseStatus.CARD_BILL, dao.messages.getValue(1).parseStatus)
        assertEquals(ParseStatus.CARD_BILL, dao.messages.getValue(2).parseStatus)
        val cycle = dao.cardCycles.single()
        assertEquals(5L, cycle.accountId)
        assertEquals(1_234_500L, cycle.totalDuePaise)
        assertEquals(LocalDate.of(2026, 12, 5), cycle.dueDate)
        assertEquals(1L, cycle.rawMessageId)
    }

    @Test
    fun `the earliest SMS about a statement is its evidence, and its amounts come first`() = runTest {
        dao.accounts += sliceCard
        // The later reminder, after a part payment, is parsed first.
        stored(1, sliceReminder.replace("12,345", "5,000"), sender = "JD-SLCBNK-S", receivedAt = receivedAt + 3 * dayMs)
        stored(2, sliceReminder, sender = "JD-SLCBNK-S", receivedAt = receivedAt)

        assertEquals(0, runner.parse(listOf(1, 2)))

        val cycle = dao.cardCycles.single()
        assertEquals(2L, cycle.rawMessageId)
        assertEquals(1_234_500L, cycle.totalDuePaise)
    }

    @Test
    fun `a bill parsed again keeps its statement, with its id and the day you paid it`() = runTest {
        dao.accounts += iciciCard
        stored(1, statement, sender = "AD-ICICIT-S")
        runner.parse(listOf(1))
        val first = dao.cardCycles.single()
        dao.cardCycles[0] = first.copy(paidOn = LocalDate.of(2026, 11, 28))
        readByOlderVersion(1, ParseStatus.CARD_BILL, "icici-card", iciciCardVersion)

        assertEquals(0, runner.parse(listOf(1)))

        val cycle = dao.cardCycles.single()
        assertEquals(first.id, cycle.id)
        assertEquals(LocalDate.of(2026, 11, 28), cycle.paidOn)
        assertEquals(1_234_500L, cycle.totalDuePaise)
        assertEquals(iciciCardVersion, dao.messages.getValue(1).parserVersion)
    }

    @Test
    fun `a bill whose card you archived keeps its statement when a newer parser reads it again`() = runTest {
        dao.accounts += iciciCard
        stored(1, statement, sender = "AD-ICICIT-S")
        runner.parse(listOf(1))
        val paid = dao.cardCycles.single().copy(paidOn = LocalDate.of(2026, 11, 28))
        dao.cardCycles[0] = paid
        // You archive the card, so the parser no longer finds it. Then a newer parser reads the bill again.
        dao.accounts.replaceAll { if (it.id == iciciCard.id) it.copy(archived = true) else it }
        readByOlderVersion(1, ParseStatus.CARD_BILL, "icici-card", iciciCardVersion)

        assertEquals(0, runner.parse(listOf(1)))

        assertEquals(listOf(paid), dao.cardCycles)
        assertEquals(ParseStatus.CARD_BILL, dao.messages.getValue(1).parseStatus)
        assertEquals(iciciCardVersion, dao.messages.getValue(1).parserVersion)
    }

    @Test
    fun `a statement parsed before its card was added gets its card cycle once the card is added`() = runTest {
        // Onboarding scans the inbox first and has you name your cards after.
        stored(1, statement, sender = "AD-ICICIT-S")
        runner.parse(listOf(1))
        assertTrue(dao.cardCycles.isEmpty())

        dao.accounts += iciciCard
        val reset = runner.resetBillsWithoutStatement()

        assertEquals(listOf(1L), reset)
        assertEquals(ParseStatus.PENDING, dao.messages.getValue(1).parseStatus)
        assertEquals(0, runner.parse(reset))
        val cycle = dao.cardCycles.single()
        assertEquals(3L, cycle.accountId)
        assertEquals(1_234_500L, cycle.totalDuePaise)
        assertEquals(62_000L, cycle.minDuePaise)
        assertEquals(LocalDate.of(2026, 12, 2), cycle.dueDate)
        assertEquals(1L, cycle.rawMessageId)
        assertEquals(ParseStatus.CARD_BILL, dao.messages.getValue(1).parseStatus)
    }

    @Test
    fun `looking again at bills without a statement changes nothing for reminders that joined one`() = runTest {
        dao.accounts += sliceCard
        stored(1, sliceReminder, sender = "JD-SLCBNK-S", receivedAt = receivedAt)
        stored(2, sliceReminder, sender = "JD-SLCBNK-S", receivedAt = receivedAt + 3 * dayMs)
        runner.parse(listOf(1, 2))
        val first = dao.cardCycles.single()
        dao.cardCycles[0] = first.copy(paidOn = LocalDate.of(2026, 12, 1))

        repeat(2) {
            // The second reminder joined message 1's statement, so no statement points at it.
            val reset = runner.resetBillsWithoutStatement()
            assertEquals(listOf(2L), reset)
            assertEquals(0, runner.parse(reset))
        }

        assertEquals(listOf(first.copy(paidOn = LocalDate.of(2026, 12, 1))), dao.cardCycles)
        assertEquals(ParseStatus.CARD_BILL, dao.messages.getValue(2).parseStatus)
    }

    @Test
    fun `a missing message is skipped, and one that cannot be saved does not stop the rest`() = runTest {
        stored(1, upiDebit)
        stored(2, notUnderstood, sender = "JX-ICICIT-S")
        dao.failSavingMessageId = 1

        val failed = runner.parse(listOf(99, 1, 2))

        assertEquals(1, failed)
        assertEquals(ParseStatus.PENDING, dao.messages.getValue(1).parseStatus)
        assertTrue(dao.transactions.isEmpty())
        assertEquals(ParseStatus.UNKNOWN, dao.messages.getValue(2).parseStatus)
    }

    @Test
    fun `a message that fails to save three times moves to the unknown queue`() = runTest {
        stored(1, upiDebit)
        dao.failSavingMessageId = 1

        repeat(2) { assertEquals(1, runner.parse(listOf(1))) }
        assertEquals(ParseStatus.PENDING, dao.messages.getValue(1).parseStatus)

        assertEquals(1, runner.parse(listOf(1)))

        val message = dao.messages.getValue(1)
        assertEquals(ParseStatus.UNKNOWN, message.parseStatus)
        assertEquals(3, message.saveFailures)
        // The error's class name, never its text.
        assertEquals("IllegalStateException", message.failureReason)
        assertTrue(dao.messagesWithStatus(ParseStatus.PENDING).isEmpty())
        assertTrue(dao.transactions.isEmpty())
    }

    @Test
    fun `a message read before that keeps failing to save keeps its status and its row`() = runTest {
        stored(1, upiDebit)
        readByOlderVersion(1, ParseStatus.TRANSACTION, "icici-bank", iciciBankVersion)
        val rowId = dao.insertTransaction(oldRow(rawMessageId = 1, amountPaise = 124_000))
        dao.failSavingMessageId = 1

        repeat(3) { assertEquals(1, runner.parse(listOf(1))) }

        val message = dao.messages.getValue(1)
        assertEquals(ParseStatus.TRANSACTION, message.parseStatus)
        assertEquals(3, message.saveFailures)
        assertEquals(rowId, dao.transactions.single().id)
    }

    @Test
    fun `a save that works clears the count of failed ones`() = runTest {
        stored(1, upiDebit)
        dao.failSavingMessageId = 1
        runner.parse(listOf(1))
        assertEquals(1, dao.messages.getValue(1).saveFailures)

        dao.failSavingMessageId = null
        assertEquals(0, runner.parse(listOf(1)))

        val message = dao.messages.getValue(1)
        assertEquals(ParseStatus.TRANSACTION, message.parseStatus)
        assertEquals(0, message.saveFailures)
        assertNull(message.failureReason)
    }

    @Test
    fun `money moving from a sender Kanakku has no templates for goes to the unknown queue`() = runTest {
        stored(1, "Rs 250.00 debited from your A/c XX1234 on 21-11-2026 via UPI to MANGO MART. Ref 604512398775.", sender = "AX-HILLBK-S")

        runner.parse(listOf(1))

        val message = dao.messages.getValue(1)
        assertEquals(ParseStatus.UNKNOWN, message.parseStatus)
        assertNull(message.parserSet)
        assertTrue(dao.transactions.isEmpty())
    }

    @Test
    fun `a change made while a rebuild reads its inputs is not cleared by that rebuild`() = runTest {
        stored(1, upiDebit)
        runner.parse(listOf(1))
        ledger.settings.markLedgerRebuildNeeded()
        // Your names change after the rebuild has read its request, while it reads your names.
        ledger.settingsDao.beforeGet = { key ->
            if (key == SettingsRepository.KEY_SELF_NAMES) {
                ledger.settingsDao.values[SettingsRepository.KEY_LEDGER_REBUILD] = "a later request"
            }
        }

        assertTrue(runner.rebuildLedgerIfNeeded())

        assertEquals("a later request", ledger.settings.ledgerRebuildRequest())
    }

    @Test
    fun `when the parser itself fails, the message goes to the unknown queue instead of vanishing`() = runTest {
        val broken = object : TemplateSet(id = "broken", bank = Bank.ICICI, version = 1) {
            override val templates = listOf(Template("explodes", ".+") { _, _ -> error("a parser bug") })
        }
        val runnerWithBrokenParser = ledger.runner(parser = SmsParser(listOf(broken)))
        stored(1, upiDebit)

        assertEquals(0, runnerWithBrokenParser.parse(listOf(1)))

        val message = assertNotNull(dao.messages[1])
        assertEquals(ParseStatus.UNKNOWN, message.parseStatus)
        assertTrue(dao.transactions.isEmpty())
    }

    @Test
    fun `when the parser fails on a message it read before, the message keeps its row`() = runTest {
        val broken = object : TemplateSet(id = "icici-bank", bank = Bank.ICICI, version = iciciBankVersion + 1) {
            override val templates = listOf(Template("explodes", ".+") { _, _ -> error("a parser bug") })
        }
        val runnerWithBrokenParser = ledger.runner(parser = SmsParser(listOf(broken)))
        stored(1, upiDebit)
        readByOlderVersion(1, ParseStatus.TRANSACTION, "icici-bank", iciciBankVersion + 1)
        val rowId = dao.insertTransaction(oldRow(rawMessageId = 1, amountPaise = 124_000))

        runnerWithBrokenParser.parse(listOf(1))

        assertEquals(ParseStatus.TRANSACTION, dao.messages.getValue(1).parseStatus)
        assertEquals(rowId, dao.transactions.single().id)
    }

    @Test
    fun `when the parser fails during a rebuild, the rebuild waits and no row is lost`() = runTest {
        stored(1, upiDebit)
        runner.parse(listOf(1))
        val row = dao.transactions.single()
        val broken = object : TemplateSet(id = "icici-bank", bank = Bank.ICICI, version = iciciBankVersion) {
            override val templates = listOf(Template("explodes", ".+") { _, _ -> error("a parser bug") })
        }
        ledger.settings.markLedgerRebuildNeeded()

        assertFalse(ledger.runner(parser = SmsParser(listOf(broken))).rebuildLedgerIfNeeded())

        assertEquals(listOf(row), dao.transactions)
        assertTrue(ledger.settings.isLedgerRebuildNeeded())
    }
}
