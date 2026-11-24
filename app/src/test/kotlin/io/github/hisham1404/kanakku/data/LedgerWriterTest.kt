package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.MessageSource
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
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
import io.github.hisham1404.kanakku.parser.ledger.ReviewReason
import io.github.hisham1404.kanakku.parser.templates.TemplateSets
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.test.assertEquals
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
    private val sliceSavings = AccountEntity(id = 4, name = "slice savings", type = AccountType.BANK_ACCOUNT, bank = Bank.SLICE, digits = "3321", createdAt = 0)
    private val sliceCard = AccountEntity(id = 5, name = "slice card", type = AccountType.CREDIT_CARD, bank = Bank.SLICE, digits = "4417", createdAt = 0)

    private val upiDebit =
        "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; ROHAN MEHRA credited. UPI:604512398765. " +
            "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000."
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
        // A kind or a link can change other rows, so they ask for a rebuild, and queue it.
        assertTrue(ledger.settings.isLedgerRebuildNeeded())
        assertEquals(2, ledger.rebuildsQueued)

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
        assertTrue(freed.handUnlinked, "You said c is not a's other side")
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
