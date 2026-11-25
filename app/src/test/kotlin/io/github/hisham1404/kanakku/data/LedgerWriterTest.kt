package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.MessageSource
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.data.db.TxnSource
import io.github.hisham1404.kanakku.data.db.toLedgerRow
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.NoticeType
import io.github.hisham1404.kanakku.parser.Sms
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.parser.Template
import io.github.hisham1404.kanakku.parser.TemplateSet
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.CategoryLayer
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.LeftOut
import io.github.hisham1404.kanakku.parser.ledger.ReviewReason
import io.github.hisham1404.kanakku.parser.ledger.counts
import io.github.hisham1404.kanakku.parser.ledger.leftOut
import io.github.hisham1404.kanakku.parser.templates.TemplateSets
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The ledger rows the writer saves, end to end with the real parser and ledger pipeline, against
 * the in-memory DAOs in Fakes.kt. Every message is made up, in the shapes of the parser's fixtures.
 */
class LedgerWriterTest {
    private var clock = 5_000L
    private val ledger = FakeLedger { clock }
    private val dao = ledger.dao
    private val runner = ledger.runner()

    private val iciciSavings = AccountEntity(id = 1, name = "ICICI savings", type = AccountType.BANK_ACCOUNT, bank = Bank.ICICI, digits = "512", createdAt = 0)
    private val iciciCard = AccountEntity(id = 3, name = "ICICI card", type = AccountType.CREDIT_CARD, bank = Bank.ICICI, digits = "4001", createdAt = 0)
    private val sbiSavings = AccountEntity(id = 2, name = "SBI savings", type = AccountType.BANK_ACCOUNT, bank = Bank.SBI, digits = "4001", createdAt = 0)
    private val sliceSavings = AccountEntity(id = 4, name = "slice savings", type = AccountType.BANK_ACCOUNT, bank = Bank.SLICE, digits = "3321", createdAt = 0)
    private val sliceCard = AccountEntity(id = 5, name = "slice card", type = AccountType.CREDIT_CARD, bank = Bank.SLICE, digits = "4417", createdAt = 0)

    private val upiDebit =
        "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; ROHAN MEHRA credited. UPI:604512398765. " +
            "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000."
    /** ₹1,240 into the SBI savings account by IMPS from Rohan Mehra, yourself in these tests. */
    private val impsFromRohan =
        "Dear Customer, Your a/c no. XXXXXXXX4001 is credited by Rs.1240.00 on 21-11-26 by a/c linked to mobile " +
            "9XXXXXX000-ROHAN MEHRA (IMPS Ref no 604512398776). -SBI"
    private val sweep =
        "Rs. 1,200 received in savings a/c xx3321 on 18-Nov-26 from credit card ending xx4417 " +
            "(Txn Ref: 3f2a9c4e-7b1d-4e8a-9c2f-5d6e7f8a9b0c) - slice"

    /** A ₹450 ICICI card charge at a cinema that leaves [limit] of the card's limit. */
    private fun cardCharge(limit: String) =
        "INR 450.00 spent using ICICI Bank Card XX4001 on 21-Nov-26 on STARLINE CINEMAS. Avl Limit: INR $limit. " +
            "If not you, call 1800000000/SMS BLOCK 4001 to 9000000000"

    /** The time [time] in India on [day], in epoch milliseconds. */
    private fun at(time: String, day: String = "2026-11-21") = ZonedDateTime.parse("${day}T$time:00+05:30").toInstant().toEpochMilli()

    private fun stored(id: Long, sender: String, body: String, receivedAt: Long) = RawMessageEntity(
        id = id,
        sender = sender,
        body = body,
        receivedAt = receivedAt,
        sentAt = null,
        subId = null,
        source = MessageSource.LIVE,
        dedupeKey = "key-$id",
    ).also(dao::add)

    private fun rowsOf(messageId: Long) = dao.transactions.filter { it.rawMessageId == messageId }.sortedBy { it.derived }

    /**
     * Saves message [id] as a newer parser that reads it as before would, through the writer
     * alone, so no rebuild runs after it and a rebuild it asks for stays visible.
     */
    private suspend fun saveAgain(id: Long) {
        val message = dao.messages.getValue(id)
        val outcome = SmsParser().parse(Sms(sender = message.sender, body = message.body, receivedAt = Instant.ofEpochMilli(message.receivedAt)))
        val decision = assertIs<ParseDecision.Save>(ParseDecision.of(message.copy(parserVersion = 0), outcome, emptyList()))
        ledger.writer.save(id, decision, ledger.inputs.pipeline(), parsedAt = clock)
    }

    @Test
    fun `one category answer files the payee's other rows too, history included, through the rebuild it queues`() = runTest {
        dao.accounts += iciciSavings
        stored(1, "AX-ICICIT-S", upiDebit, at("10:15"))
        val october = upiDebit.replace("1,240.00", "860.00").replace("21-Nov-26", "02-Oct-26").replace("604512398765", "604512398799")
        stored(2, "AX-ICICIT-S", october, at("09:40", day = "2026-10-02"))
        runner.parse(listOf(1, 2))
        val answered = rowsOf(1).single().id
        assertNotEquals(Categories.GIFTS, rowsOf(2).single().categoryKey)
        var learnedWhenQueued = false
        ledger.onRebuildQueued = { learnedWhenQueued = ledger.memory.entries.isNotEmpty() }

        ledger.repository.setCategory(listOf(answered), Categories.GIFTS)

        // What it learned is saved with the answer, before the rebuild is queued once (decision 18).
        assertTrue(learnedWhenQueued, "The rebuild could run before the answer was learned")
        assertEquals(1, ledger.rebuildsQueued)
        assertTrue(runner.rebuildLedgerIfNeeded())
        val other = rowsOf(2).single()
        assertEquals(Categories.GIFTS, other.categoryKey)
        assertEquals(CategoryLayer.CORRECTION, other.categoryLayer)
        assertNull(other.handCategoryKey, "Only the row you answered is set by hand")
        assertEquals(Categories.GIFTS, rowsOf(1).single().handCategoryKey)
    }

    @Test
    fun `two equal card charges minutes apart that leave different limits are two payments, not a duplicate`() = runTest {
        dao.accounts += iciciCard
        stored(1, "AD-ICICIT-S", cardCharge(limit = "54,320.00"), at("21:05"))
        stored(2, "AD-ICICIT-S", cardCharge(limit = "53,870.00"), at("21:09"))

        // Separate batches, so the first charge is read back from the database when the second comes.
        runner.parse(listOf(1))
        runner.parse(listOf(2))

        val first = rowsOf(1).single()
        val second = rowsOf(2).single()
        assertEquals(5_432_000L, first.availableLimitPaise)
        assertEquals(5_387_000L, second.availableLimitPaise)
        for (row in listOf(first, second)) {
            assertEquals(45_000L, row.amountPaise)
            assertNull(row.duplicateOf)
            assertFalse(row.excluded)
            assertFalse(ReviewReason.POSSIBLE_DUPLICATE in row.reviewReasons)
        }
    }

    @Test
    fun `slice's refund sweep makes two rows for one message, and reading it again keeps both`() = runTest {
        dao.accounts += listOf(sliceSavings, sliceCard)
        stored(1, "AX-SLCBNK-S", sweep, at("16:07", day = "2026-11-18"))

        runner.parse(listOf(1))

        val (savings, card) = rowsOf(1)
        assertFalse(savings.derived)
        assertTrue(card.derived)
        assertEquals(card.id, savings.linkedTxnId)
        assertEquals(savings.id, card.linkedTxnId)
        assertEquals(Kind.SELF_TRANSFER, savings.kind)
        assertEquals(Kind.SELF_TRANSFER, card.kind)
        assertEquals(sliceSavings.id, savings.accountId)
        assertEquals(sliceCard.id, card.accountId)
        assertEquals(120_000L, card.amountPaise)

        // A newer parser that reads it as before keeps both rows as they are, and asks for no rebuild.
        val before = dao.transactions.toList()
        clock = 9_000L
        saveAgain(1)
        assertEquals(before, dao.transactions)
        assertFalse(ledger.settings.isLedgerRebuildNeeded())
        assertEquals(0, ledger.rebuildsQueued)

        // A rebuild keeps both rows too, with their ids.
        ledger.settings.markLedgerRebuildNeeded()
        assertTrue(runner.rebuildLedgerIfNeeded())
        assertEquals(before, dao.transactions)
    }

    @Test
    fun `what you set by hand survives a newer parser and a rebuild, on rows that keep their ids`() = runTest {
        dao.accounts += listOf(iciciSavings, iciciCard)
        stored(1, "AX-ICICIT-S", upiDebit, at("10:15"))
        stored(2, "AD-ICICIT-S", cardCharge(limit = "54,320.00"), at("21:05"))
        runner.parse(listOf(1, 2))
        val debitId = rowsOf(1).single().id
        val chargeId = rowsOf(2).single().id

        ledger.repository.setKind(debitId, Kind.SELF_TRANSFER)
        ledger.repository.link(debitId, chargeId)
        ledger.repository.setCategory(listOf(chargeId), Categories.ENTERTAINMENT)
        ledger.repository.setNote(chargeId, "Film with Tanvi")
        // A kind or a link can change other rows, and a category teaches the payee's other rows
        // (decision 18), so each asks for a rebuild, and queues it. A note does not.
        assertTrue(ledger.settings.isLedgerRebuildNeeded())
        assertEquals(3, ledger.rebuildsQueued)

        // A newer parser reads both messages; then the rebuild runs.
        dao.messages.replaceAll { _, message -> message.copy(parserVersion = 0) }
        clock = 9_000L
        runner.parse(listOf(1, 2))
        assertTrue(runner.rebuildLedgerIfNeeded())

        assertFalse(ledger.settings.isLedgerRebuildNeeded())
        val debit = rowsOf(1).single()
        val charge = rowsOf(2).single()
        assertEquals(listOf(debitId, chargeId), listOf(debit.id, charge.id))
        assertEquals(Kind.SELF_TRANSFER, debit.kind)
        assertEquals(Kind.SELF_TRANSFER, debit.handKind)
        assertEquals("You set this", debit.kindReason)
        assertEquals(chargeId, debit.linkedTxnId)
        assertEquals(chargeId, debit.handLinkedId)
        assertEquals(debitId, charge.linkedTxnId)
        assertEquals(debitId, charge.handLinkedId)
        assertEquals(Categories.ENTERTAINMENT, charge.categoryKey)
        assertEquals(Categories.ENTERTAINMENT, charge.handCategoryKey)
        assertEquals(CategoryLayer.MANUAL, charge.categoryLayer)
        assertEquals("Film with Tanvi", charge.note)
        assertFalse(ReviewReason.CATEGORY in charge.reviewReasons)

        // Rebuilt again, the ledger stays as it is.
        val rebuilt = dao.transactions.toList()
        ledger.settings.markLedgerRebuildNeeded()
        assertTrue(runner.rebuildLedgerIfNeeded())
        assertEquals(rebuilt, dao.transactions)
    }

    @Test
    fun `a row you set something on stays, set aside, while its SMS is no longer a transaction, and counts again when it is`() = runTest {
        dao.accounts += iciciSavings
        stored(1, "AX-ICICIT-S", upiDebit, at("10:15"))
        runner.parse(listOf(1))
        val id = rowsOf(1).single().id
        ledger.repository.setCategory(listOf(id), Categories.GIFTS)
        ledger.repository.setNote(id, "Birthday gift for Rohan Mehra")

        // A newer ICICI set reads the alert as a notice, and still reads other alerts as before.
        val noticeRunner = runnerWithIciciBank(iciciBank.version + 1, listOf(asNotice) + iciciBank.templates)
        noticeRunner.parse(listOf(1))

        val aside = rowsOf(1).single()
        assertEquals(id, aside.id)
        assertTrue(aside.excluded, "It counts nowhere")
        assertEquals(Categories.GIFTS, aside.handCategoryKey)
        assertEquals("Birthday gift for Rohan Mehra", aside.note)
        assertTrue(noticeRunner.rebuildLedgerIfNeeded())
        assertEquals(listOf(aside), rowsOf(1), "A rebuild keeps it as it is")

        // An alert for the same money counts: the row set aside repeats nothing and pairs with nothing.
        stored(2, "AX-ICICIT-S", upiDebit.replace("ROHAN MEHRA", "KAVYA REDDY"), at("10:16"))
        noticeRunner.parse(listOf(2))
        assertFalse(rowsOf(2).single().excluded)

        // A later set reads the first alert as a transaction again: after the rebuild that asks for, its row
        // counts again, with its id and what you set, and the second alert repeats it.
        val laterRunner = runnerWithIciciBank(iciciBank.version + 2, iciciBank.templates)
        laterRunner.parse(listOf(1))
        assertTrue(laterRunner.rebuildLedgerIfNeeded())
        val back = rowsOf(1).single()
        assertEquals(id, back.id)
        assertFalse(back.excluded)
        assertEquals(Categories.GIFTS, back.categoryKey)
        assertEquals(CategoryLayer.MANUAL, back.categoryLayer)
        assertEquals("Birthday gift for Rohan Mehra", back.note)
        assertEquals(id, rowsOf(2).single().duplicateOf)
    }

    @Test
    fun `a row kept set aside stays set aside when you change its category, even one you had counted`() = runTest {
        dao.accounts += iciciSavings
        stored(1, "AX-ICICIT-S", upiDebit, at("10:15"))
        runner.parse(listOf(1))
        val id = rowsOf(1).single().id
        ledger.repository.setCounted(id, true)
        // A newer ICICI set reads the alert as a notice, so the row is kept, set aside, for what you set.
        val noticeRunner = runnerWithIciciBank(iciciBank.version + 1, listOf(asNotice) + iciciBank.templates)
        noticeRunner.parse(listOf(1))
        assertTrue(rowsOf(1).single().excluded)

        ledger.repository.setCategory(listOf(id), Categories.GIFTS)

        val filed = rowsOf(1).single()
        assertTrue(filed.keptAside, "It stays set aside")
        assertFalse(counts(filed.toLedgerRow()), "It still counts nowhere")
        assertTrue(filed.reviewReasons.isEmpty())
        assertEquals(Categories.GIFTS, filed.handCategoryKey)
    }

    @Test
    fun `a rebuild that sets a row aside before its message is read again leaves no new alert repeating it`() = runTest {
        dao.accounts += iciciSavings
        stored(1, "AX-ICICIT-S", upiDebit, at("10:15"))
        runner.parse(listOf(1))
        val id = rowsOf(1).single().id
        ledger.repository.setCategory(listOf(id), Categories.GIFTS)
        // A newer ICICI set reads the alert as a notice. A waiting rebuild runs before the message is
        // read again, as CatchUpWorker runs one before it queues the re-reads.
        val noticeRunner = runnerWithIciciBank(iciciBank.version + 1, listOf(asNotice) + iciciBank.templates)
        ledger.settings.markLedgerRebuildNeeded()
        assertTrue(noticeRunner.rebuildLedgerIfNeeded())
        assertTrue(rowsOf(1).single().excluded)

        // An alert for the same money, same reference and same day.
        stored(2, "AX-ICICIT-S", upiDebit.replace("ROHAN MEHRA", "KAVYA REDDY"), at("10:16"))
        noticeRunner.parse(listOf(2))

        val second = rowsOf(2).single()
        assertNull(second.duplicateOf, "It repeats no row that counts")
        assertFalse(second.excluded)
        assertEquals(ParseStatus.NOTICE, dao.messages.getValue(1).parseStatus, "The rebuild saved the message's new status")
    }

    @Test
    fun `linking a row to another frees the row it was linked to before, so every link goes both ways`() = runTest {
        dao.accounts += listOf(iciciSavings, iciciCard)
        stored(1, "AX-ICICIT-S", upiDebit, at("10:15"))
        stored(2, "AD-ICICIT-S", cardCharge(limit = "54,320.00"), at("21:05"))
        stored(3, "AD-ICICIT-S", cardCharge(limit = "53,870.00"), at("21:09"))
        runner.parse(listOf(1, 2, 3))
        val (a, b, c) = listOf(1L, 2L, 3L).map { rowsOf(it).single().id }

        ledger.repository.link(a, c)
        // c was the wrong row: b is the other side.
        ledger.repository.link(a, b)
        assertTrue(runner.rebuildLedgerIfNeeded())

        val rows = dao.transactions.associateBy { it.id }
        for (row in rows.values) {
            row.linkedTxnId?.let { assertEquals(row.id, rows.getValue(it).linkedTxnId, "Row ${row.id} links to a row that links back") }
            row.handLinkedId?.let { assertEquals(row.id, rows.getValue(it).handLinkedId, "Row ${row.id} is linked by hand both ways") }
        }
        assertEquals(b, rows.getValue(a).handLinkedId)
        val freed = rows.getValue(c)
        assertNull(freed.linkedTxnId)
        assertNull(freed.handLinkedId)
        assertFalse(freed.handUnlinked, "Freed, not unlinked: you never said c has no other side (decision 39)")
    }

    @Test
    fun `linking a row frees the other side the rules had paired it with, in the same edit, so the rebuild may pair that side again`() = runTest {
        dao.accounts += listOf(iciciSavings, iciciCard, sbiSavings)
        ledger.settings.setSelfNames(listOf("Rohan Mehra"))
        stored(1, "AX-ICICIT-S", upiDebit, at("10:15"))
        stored(2, "JM-SBIINB-S", impsFromRohan, at("10:20"))
        // A second ₹1,240 to yourself, a few minutes later, with its own reference.
        stored(3, "AX-ICICIT-S", upiDebit.replace("604512398765", "604512398799"), at("10:25"))
        stored(4, "AD-ICICIT-S", cardCharge(limit = "54,320.00"), at("21:05"))
        runner.parse(listOf(1, 2, 3, 4))
        runner.rebuildLedgerIfNeeded()
        val (first, credit, second, charge) = listOf(1L, 2L, 3L, 4L).map { rowsOf(it).single().id }
        assertEquals(first, rowsOf(2).single().linkedTxnId, "The rules paired the credit with the first payment")

        ledger.repository.link(first, charge)

        val freed = rowsOf(2).single()
        assertNull(freed.linkedTxnId, "Freed in the same edit, so no row links to a row linked elsewhere")
        assertNull(freed.linkStrength)
        assertNull(freed.handLinkedId)
        assertFalse(freed.handUnlinked)
        assertTrue(runner.rebuildLedgerIfNeeded())
        assertEquals(second, rowsOf(2).single().linkedTxnId, "The rebuild paired the credit with the second payment")
        assertEquals(credit, rowsOf(3).single().linkedTxnId)
    }

    @Test
    fun `a row whose only setting is a link goes when its SMS is no longer a transaction, and frees its other side`() = runTest {
        dao.accounts += listOf(iciciSavings, iciciCard)
        stored(1, "AX-ICICIT-S", upiDebit, at("10:15"))
        stored(2, "AD-ICICIT-S", cardCharge(limit = "54,320.00"), at("21:05"))
        runner.parse(listOf(1, 2))
        val (debit, charge) = listOf(1L, 2L).map { rowsOf(it).single().id }
        ledger.repository.link(debit, charge)
        assertTrue(runner.rebuildLedgerIfNeeded())

        val noticeRunner = runnerWithIciciBank(iciciBank.version + 1, listOf(asNotice) + iciciBank.templates)
        noticeRunner.parse(listOf(1))

        assertTrue(rowsOf(1).isEmpty(), "With its link gone, nothing you set is left on it")
        assertTrue(noticeRunner.rebuildLedgerIfNeeded())
        val freed = rowsOf(2).single()
        assertNull(freed.linkedTxnId)
        assertNull(freed.handLinkedId)
        assertNull(freed.linkStrength)
    }

    @Test
    fun `a cash spend you add has no message, counts in the cash account, and a rebuild keeps it as it is`() = runTest {
        val cash = AccountEntity(id = 6, name = "Cash", type = AccountType.CASH, bank = null, digits = null, createdAt = 0)
        dao.accounts += listOf(iciciSavings, cash)
        stored(1, "AX-ICICIT-S", upiDebit, at("10:15"))
        runner.parse(listOf(1))

        val id = ledger.repository.addCashSpend(15_000, Categories.FOOD, LocalDateTime.of(2026, 11, 21, 13, 30))
        ledger.repository.setNote(id, "Lunch with Nikhil Menon")

        val typed = dao.transactions.single { it.id == id }
        assertNull(typed.rawMessageId)
        assertEquals(TxnSource.MANUAL, typed.source)
        assertEquals(cash.id, typed.accountId)
        assertEquals(Kind.SPEND, typed.kind)
        assertEquals(15_000L, typed.amountPaise)
        assertEquals(LocalDate.of(2026, 11, 21), typed.txnDate)
        assertEquals(Categories.FOOD, typed.categoryKey)
        assertTrue(counts(typed.toLedgerRow()))
        assertTrue(id > rowsOf(1).single().id, "A new id, above every id in use")

        val before = dao.transactions.toList()
        ledger.settings.markLedgerRebuildNeeded()
        assertTrue(runner.rebuildLedgerIfNeeded())
        assertEquals(before, dao.transactions, "A rebuild keeps it as it is, with your note")
    }

    // Decision 26: cards and accounts you have not added, or archived.

    /** ₹350 on the slice card ending 4417 at Riverside Cafe. */
    private val sliceCardCharge =
        "Rs. 350 spent on your credit card xx4417 at RIVERSIDE CAFE on 21-Nov-26 (UPI Ref: 604512398765). Not you? Call 1800000000 - slice"

    /** ₹99 by UPI to Mango Mart from an ICICI account ending 1234, which is none of the accounts in these tests. */
    private val upiDebitFromAccountNotAdded =
        "ICICI Bank Acct XX1234 debited for Rs 99.00 on 21-Nov-26; MANGO MART credited. UPI:604512398781. " +
            "Call 1800000000 for dispute. SMS BLOCK 1234 to 9000000000."

    @Test
    fun `archiving a card keeps its rows and the card side with your note, counted nowhere, and restoring it counts them again`() = runTest {
        dao.accounts += listOf(sliceSavings, sliceCard)
        stored(1, "AX-SLCBNK-S", sweep, at("16:07", day = "2026-11-18"))
        stored(2, "VM-SLCEIT-S", sliceCardCharge, at("13:00"))
        runner.parse(listOf(1, 2))
        ledger.repository.setNote(rowsOf(1).last().id, "slice refund sweep")
        val before = dao.transactions.sortedBy { it.id }
        assertTrue(before.none { it.notAdded })

        // As AccountRepository.setArchived saves it: with a rebuild request, which the rebuild answers.
        ledger.settings.saveWithRebuild { ledger.accounts.setArchived(sliceCard.id, archived = true) }
        assertTrue(runner.rebuildLedgerIfNeeded())

        assertEquals(before.map { it.id }, dao.transactions.map { it.id }.sorted(), "Every row is kept, with its id")
        val (savings, cardSide) = rowsOf(1)
        val charge = rowsOf(2).single()
        assertEquals("slice refund sweep", cardSide.note)
        for (row in listOf(cardSide, charge)) {
            assertEquals(sliceCard.id, row.accountId, "Its rows keep the card")
            assertTrue(row.notAdded)
            assertEquals(LeftOut.NOT_ADDED, leftOut(row.toLedgerRow()))
            assertFalse(row.needsReview)
        }
        assertFalse(savings.notAdded, "The savings account is still yours")

        // Restored, the rebuild counts them again: the rows are as they were before.
        ledger.settings.saveWithRebuild { ledger.accounts.setArchived(sliceCard.id, archived = false) }
        assertTrue(runner.rebuildLedgerIfNeeded())
        assertEquals(before.map { it.copy(updatedAt = 0) }, dao.transactions.sortedBy { it.id }.map { it.copy(updatedAt = 0) })
    }

    @Test
    fun `a payment from an account you have not added is kept and counts nowhere, until you add the account`() = runTest {
        dao.accounts += iciciSavings
        stored(1, "AX-ICICIT-S", upiDebitFromAccountNotAdded, at("10:15"))
        runner.parse(listOf(1))

        val row = rowsOf(1).single()
        assertNull(row.accountId)
        assertEquals("1234", row.accountDigits)
        assertTrue(row.notAdded)
        assertEquals("Card or account not added", leftOut(row.toLedgerRow())?.reason)
        assertFalse(row.needsReview)

        // As AccountRepository.add saves it: with a rebuild request, which the rebuild answers.
        var salaryId = 0L
        val salary = AccountEntity(name = "ICICI salary", type = AccountType.BANK_ACCOUNT, bank = Bank.ICICI, digits = "1234", createdAt = 0)
        ledger.settings.saveWithRebuild { salaryId = ledger.accounts.insert(salary) }
        assertTrue(runner.rebuildLedgerIfNeeded())

        val counted = rowsOf(1).single()
        assertEquals(row.id, counted.id)
        assertEquals(salaryId, counted.accountId)
        assertFalse(counted.notAdded)
        assertTrue(counts(counted.toLedgerRow()))
    }

    /** The ICICI savings template set as it is now. */
    private val iciciBank = TemplateSets.all.single { it.id == "icici-bank" }

    /** Reads the payment to ROHAN MEHRA as a notice, as a newer ICICI savings set might. */
    private val asNotice = Template("now a notice", "ROHAN MEHRA credited") { _, _ -> BankMessage.Notice(NoticeType.ACCOUNT_SERVICE) }

    /** A runner whose parser has the ICICI savings set at [version], made of [shapes], and every other set as it is. */
    private fun runnerWithIciciBank(version: Int, shapes: List<Template>): ParseRunner {
        val newer = object : TemplateSet("icici-bank", Bank.ICICI, version) {
            override val templates = shapes
        }
        return ledger.runner(parser = SmsParser(TemplateSets.all.map { if (it.id == "icici-bank") newer else it }))
    }

    @Test
    fun `a rebuild clears only the request it answers, so a change made while it ran asks again`() = runTest {
        stored(1, "AX-ICICIT-S", upiDebit, at("10:15"))
        runner.parse(listOf(1))
        ledger.settings.markLedgerRebuildNeeded()
        val answered = assertNotNull(ledger.settings.ledgerRebuildRequest())
        // Your names change after the rebuild read its request.
        ledger.settings.setSelfNames(listOf("Rohan Mehra"))

        ledger.writer.rebuild(emptyList(), ledger.inputs.pipeline(), answers = answered)

        assertTrue(ledger.settings.isLedgerRebuildNeeded())
    }

    @Test
    fun `a message read before that reports money only now asks for a rebuild`() = runTest {
        // An older parser read this alert as a message no template understood.
        stored(1, "AX-ICICIT-S", upiDebit, at("10:15"))
        dao.messages[1] = dao.messages.getValue(1).copy(parseStatus = ParseStatus.UNKNOWN, parsedAt = 100)

        runner.parse(listOf(1))

        assertEquals(1, rowsOf(1).size)
        assertTrue(ledger.settings.isLedgerRebuildNeeded())
        assertEquals(1, ledger.rebuildsQueued)
    }

    @Test
    fun `a message read for the first time asks for no rebuild`() = runTest {
        stored(1, "AX-ICICIT-S", upiDebit, at("10:15"))

        runner.parse(listOf(1))

        assertEquals(1, rowsOf(1).size)
        assertFalse(ledger.settings.isLedgerRebuildNeeded())
        assertEquals(0, ledger.rebuildsQueued)
    }

    @Test
    fun `rows dated before the history start are worked out as usual but do not ask for review`() = runTest {
        ledger.settings.setHistoryStartIfUnset(LocalDate.of(2026, 12, 1))
        stored(1, "AX-ICICIT-S", upiDebit, at("10:15"))

        runner.parse(listOf(1))

        // Without the cut-off, this payment to a person no one has labelled waits in review (ParseRunnerTest).
        val row = dao.transactions.single()
        assertEquals(Categories.PEOPLE, row.categoryKey)
        assertEquals(CategoryLayer.PERSON_DEFAULT, row.categoryLayer)
        assertTrue(row.reviewReasons.isEmpty())
        assertFalse(row.needsReview)
    }
}
