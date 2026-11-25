package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ParsedTransaction
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.CategoryLayer
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.ICICI_SAVINGS
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SLICE_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SLICE_SAVINGS
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [LedgerPipeline] called the way the app calls it: one SMS transaction at a time against stored
 * rows, and the whole ledger rebuilt. Every payee, UPI ID, reference and amount here is invented.
 */
class LedgerPipelineTest {
    private val context = LedgerContext(TestAccounts.ALL, selfNames = listOf("Rohan Mehra"))
    private val pipeline = LedgerPipeline(context, FIRST_RUN_CATEGORISER)

    /** SMS number [smsId] from [bank], read as [txn] and received at [time] on [day], the day it is dated by default. */
    private fun sms(smsId: Long, bank: Bank, time: String, txn: ParsedTransaction, day: LocalDate = txn.date) =
        SmsTransaction(smsId, bank, txn, at(time, day))

    // Invented messages, as the parser reads them.

    /** ₹450 by UPI from the ICICI savings account to Kavya Verma, a person. */
    private val toKavya = txn(digits = "512", amountPaise = 45_000, counterparty = "KAVYA VERMA", vpa = "kavya.verma@okexample")

    /** ₹2,000 from the ICICI savings account to yourself. */
    private val iciciToRohan = txn(digits = "512", amountPaise = 200_000, counterparty = "ROHAN MEHRA")

    /** ₹2,000 into the SBI savings account from yourself. */
    private val sbiFromRohan = txn(direction = Direction.CREDIT, digits = "3456", amountPaise = 200_000, counterparty = "ROHAN MEHRA")

    /** ₹3,000 out of the ICICI savings account, with no payee. */
    private val plainDebit = txn(digits = "512", amountPaise = 300_000)

    /** ₹3,000 into the SBI savings account, with no payer. */
    private val plainCredit = txn(direction = Direction.CREDIT, digits = "3456", amountPaise = 300_000)

    /** A ₹350 slice card charge at Urban Threads, with no reference, balance or limit. */
    private val cardCharge = txn(
        instrument = Instrument.CREDIT_CARD, digits = "4417", amountPaise = 35_000, channel = Channel.CARD, counterparty = "URBAN THREADS",
    )

    /** An SBI debit on the ATM channel that does not say cash came out: a withdrawal, not sure. */
    private val atmDebit = txn(digits = "3456", amountPaise = 100_000, channel = Channel.ATM)

    /** SBI's credit alert for ₹300, which names no payer. */
    private val sbiCredit = txn(direction = Direction.CREDIT, digits = "3456", amountPaise = 30_000, reference = "604512398775")

    /** SBI's collect-request alert for the same ₹300: no account digits, but the payer's UPI ID. */
    private val sbiCollect = txn(direction = Direction.CREDIT, amountPaise = 30_000, vpa = "kavya.reddy@okexample", reference = "604512398775")

    private val sweepDay = LocalDate.of(2026, 11, 18)

    /** slice's "received in savings a/c xx3321 ... from credit card ending xx4417". */
    private val sweep = txn(
        direction = Direction.CREDIT,
        amountPaise = 120_000,
        digits = "3321",
        channel = Channel.OTHER,
        counterparty = "xx4417",
        reference = "3f2a9c4e-7b1d-4e8a-9c2f-5d6e7f8a9b0c",
        hints = setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT),
        date = sweepDay,
    )

    // Decision 1: one SMS transaction at a time.

    @Test
    fun `add makes one row from the SMS, with the parser's numbers, its account, its kind and its category`() {
        val update = pipeline.add(sms(7, Bank.ICICI, "10:00", toKavya), emptyList(), rowId = 1, derivedId = 2)
        val row = update.added.single()
        assertEquals(row, update.row)
        assertTrue(update.changed.isEmpty())
        assertEquals(1L, row.entry.id)
        assertEquals(7L, row.entry.rawSmsId, "The row keeps its SMS")
        assertEquals(45_000L, row.entry.amountPaise)
        assertEquals(Direction.DEBIT, row.entry.direction)
        assertEquals(TEST_DAY, row.entry.date)
        assertEquals(ICICI_SAVINGS.id, row.entry.accountId)
        assertEquals(AccountMatch.Found(ICICI_SAVINGS), update.match)
        assertEquals(Kind.SPEND, row.entry.kind)
        assertEquals(update.decision.reason, row.kindReason)
        assertTrue(row.kindSure)
        assertEquals(FIRST_RUN_CATEGORISER.categorise(row.entry), row.category)
        assertEquals(ByHand.NONE, row.byHand)
    }

    @Test
    fun `add sets a sure duplicate aside and gives the row it repeats what only the duplicate knew`() {
        val credit = pipeline.add(sms(1, Bank.SBI, "19:30", sbiCredit), emptyList(), 1, 2).row
        val update = pipeline.add(sms(2, Bank.SBI, "19:31", sbiCollect), listOf(credit), 3, 4)
        val collect = update.row
        assertTrue(collect.entry.excluded)
        assertEquals(DuplicateMatch(1, "The same reference, amount and day as an earlier alert"), collect.duplicate)
        val filled = update.changed.single()
        assertEquals(1L, filled.entry.id)
        assertEquals("kavya.reddy@okexample", filled.entry.vpa)
        assertFalse(filled.entry.excluded)
        assertEquals(1L, assertNotNull(update.refill).originalId)
    }

    @Test
    fun `add links a new pair, and returns the stored side as changed`() {
        val credit = pipeline.add(sms(1, Bank.SBI, "10:05", sbiFromRohan), emptyList(), 1, 2).row
        val update = pipeline.add(sms(2, Bank.ICICI, "10:20", iciciToRohan), listOf(credit), 3, 4)
        val pair = assertNotNull(update.pair)
        assertEquals(PairType.TRANSFER, pair.type)
        val link = RowLink(PairType.TRANSFER, PairStrength.STRONG, "Your own name or UPI ID is on both sides")
        assertEquals(1L, update.row.entry.linkedId)
        assertEquals(link, update.row.link)
        val other = update.changed.single()
        assertEquals(3L, other.entry.linkedId)
        assertEquals(link, other.link)
        assertEquals(listOf(Kind.SELF_TRANSFER, Kind.SELF_TRANSFER), listOf(update.row.entry.kind, other.entry.kind))
    }

    @Test
    fun `add refuses ids that are in use`() {
        val stored = pipeline.add(sms(1, Bank.ICICI, "10:00", toKavya), emptyList(), 1, 2).row
        assertFailsWith<IllegalArgumentException> { pipeline.add(sms(2, Bank.ICICI, "10:05", toKavya), listOf(stored), 1, 5) }
        assertFailsWith<IllegalArgumentException> { pipeline.add(sms(2, Bank.ICICI, "10:05", toKavya), listOf(stored), 5, 1) }
        assertFailsWith<IllegalArgumentException> { pipeline.add(sms(2, Bank.ICICI, "10:05", toKavya), listOf(stored), 5, 5) }
    }

    @Test
    fun `add refuses an SMS that is in the ledger already, which only a rebuild reads again`() {
        val stored = pipeline.add(sms(1, Bank.ICICI, "10:00", toKavya), emptyList(), 1, 2).row
        assertFailsWith<IllegalArgumentException> { pipeline.add(sms(1, Bank.ICICI, "10:00", toKavya), listOf(stored), 3, 4) }
    }

    // Decision 2: recent rows by transaction time.

    @Test
    fun `an older SMS added late still sees the newer row it pairs with, whatever order the rows come in`() {
        val newer = pipeline.add(sms(2, Bank.SBI, "10:30", sbiFromRohan), emptyList(), 1, 2).row
        val unrelated = pipeline.add(sms(3, Bank.ICICI, "11:00", toKavya), emptyList(), 3, 4).row
        val older = sms(1, Bank.ICICI, "10:00", iciciToRohan)
        val update = pipeline.add(older, listOf(newer, unrelated), 5, 6)
        assertEquals(1L, update.pair?.match?.id)
        assertEquals(5L, update.changed.single().entry.linkedId)
        assertEquals(update, pipeline.add(older, listOf(unrelated, newer), 5, 6))
    }

    @Test
    fun `an older SMS added late is set aside when a newer row already counts the same money`() {
        // The phone caught SBI's collect alert, and a catch-up scan stores the credit alert of a
        // minute before it later.
        val collect = pipeline.add(sms(2, Bank.SBI, "19:31", sbiCollect), emptyList(), 1, 2).row
        val update = pipeline.add(sms(1, Bank.SBI, "19:30", sbiCredit), listOf(collect), 3, 4)
        val credit = update.row
        assertTrue(credit.entry.excluded, "The money counts once, on the row that was stored first")
        assertEquals(DuplicateMatch(1, "The same reference, amount and day as a later alert"), credit.duplicate)
        assertTrue(credit.review.isEmpty())
        val filled = update.changed.single()
        assertEquals(1L, filled.entry.id)
        assertEquals("3456", filled.entry.accountDigits, "The newer row takes the digits only the older alert printed")
        assertFalse(filled.entry.excluded)

        // A rebuild adds the two in order, so it sets the newer one aside instead. Either way the
        // money counts once, and each row keeps its id.
        val rebuilt = pipeline.rebuild(
            listOf(sms(1, Bank.SBI, "19:30", sbiCredit), sms(2, Bank.SBI, "19:31", sbiCollect)),
            listOf(credit, filled),
            nextId = 5,
        ).rows
        assertEquals(listOf(3L, 1L), rebuilt.map { it.entry.id })
        assertEquals(listOf(false, true), rebuilt.map { it.entry.excluded })

        // A newer row you counted by hand is the original all the same, so the money still counts
        // once, as it does after a rebuild (decision 37).
        val counted = collect.copy(byHand = ByHand(counted = true))
        val late = pipeline.add(sms(1, Bank.SBI, "19:30", sbiCredit), listOf(counted), 3, 4)
        assertEquals(1L, late.duplicate?.originalId)
        assertTrue(late.row.entry.excluded)
        assertFalse(counts(late.row))
    }

    @Test
    fun `a rebuild keeps an older SMS added late set aside when you set something on the newer row it repeats`() {
        // As above: the collect alert counts, and the credit alert stored late is set aside.
        val collect = pipeline.add(sms(2, Bank.SBI, "19:31", sbiCollect), emptyList(), 1, 2).row
        val update = pipeline.add(sms(1, Bank.SBI, "19:30", sbiCredit), listOf(collect), 3, 4)
        // Then you set the kind of the row that counts, and add a note.
        val yours = update.changed.single().copy(byHand = ByHand(kind = Kind.SELF_TRANSFER, note = "Moved from my wallet"))
        val transactions = listOf(sms(1, Bank.SBI, "19:30", sbiCredit), sms(2, Bank.SBI, "19:31", sbiCollect))

        val rebuilt = pipeline.rebuild(transactions, listOf(update.row, yours), nextId = 5)

        val counts = rebuilt.rows.single { !it.entry.excluded }
        assertEquals(1L, counts.entry.id, "The row you set things on still counts")
        assertEquals(Kind.SELF_TRANSFER, counts.entry.kind)
        assertEquals(yours.byHand, counts.byHand)
        val aside = rebuilt.rows.single { it.entry.excluded }
        assertEquals(3L, aside.entry.id)
        assertEquals(1L, aside.duplicate?.originalId)
        assertTrue(rebuilt.removedIds.isEmpty())
        assertEquals(rebuilt, pipeline.rebuild(transactions, rebuilt.rows, nextId = 5), "Rebuilt again, nothing changes")
    }

    // Decision 37: the rows that count are the same right after an edit and after the rebuild it queues.

    /** The collect alert stored first and counting, and the credit alert of a minute before it stored late and set aside. */
    private fun latePair(): Pair<LedgerRow, LedgerRow> {
        val collect = pipeline.add(sms(2, Bank.SBI, "19:31", sbiCollect), emptyList(), 1, 2).row
        val update = pipeline.add(sms(1, Bank.SBI, "19:30", sbiCredit), listOf(collect), 3, 4)
        return update.row to update.changed.single()
    }

    private val latePairMessages = listOf(sms(1, Bank.SBI, "19:30", sbiCredit), sms(2, Bank.SBI, "19:31", sbiCollect))

    @Test
    fun `not counting the older SMS set aside late changes only that row, after the rebuild too`() {
        val (older, newer) = latePair()
        val notCounted = pipeline.refresh(older.copy(byHand = ByHand(counted = false)))

        val rebuilt = pipeline.rebuild(latePairMessages, listOf(notCounted, newer), nextId = 5).rows

        val stillCounts = rebuilt.single { it.entry.id == newer.entry.id }
        assertFalse(stillCounts.entry.excluded, "The newer row still counts")
        val aside = rebuilt.single { it.entry.id == older.entry.id }
        assertTrue(aside.entry.excluded)
        assertEquals(newer.entry.id, aside.duplicate?.originalId, "The pair keeps its direction")
        assertEquals(ByHand(counted = false), aside.byHand)
        assertEquals(listOf(notCounted, newer), listOf(aside, stillCounts), "As right after the edit")
        assertEquals(listOf(false, true), listOf(counts(aside), counts(stillCounts)))
    }

    @Test
    fun `counting the older SMS set aside late keeps its duplicate record, and both rows count, after the rebuild too`() {
        val (older, newer) = latePair()
        val counted = pipeline.refresh(older.copy(byHand = ByHand(counted = true)))

        val rebuilt = pipeline.rebuild(latePairMessages, listOf(counted, newer), nextId = 5).rows

        val original = rebuilt.single { it.entry.id == newer.entry.id }
        assertFalse(original.entry.excluded, "Its original keeps counting")
        val yours = rebuilt.single { it.entry.id == older.entry.id }
        assertEquals(DuplicateMatch(newer.entry.id, "The same reference, amount and day as a later alert"), yours.duplicate)
        assertEquals(ByHand(counted = true), yours.byHand)
        assertEquals(listOf(counted, newer), listOf(yours, original), "As right after the edit")
        assertEquals(listOf(true, true), listOf(counts(yours), counts(original)))
    }

    // Decision 38: a row kept set aside.

    @Test
    fun `a row kept set aside stays set aside after you change its category, even one you had counted`() {
        val row = pipeline.add(sms(1, Bank.ICICI, "10:00", toKavya), emptyList(), 1, 2).row
        val aside = pipeline.setAside(row.copy(byHand = ByHand(counted = true)))

        val filed = pipeline.refresh(aside.copy(byHand = aside.byHand.copy(categoryKey = Categories.GIFTS)))

        assertTrue(filed.entry.excluded, "It still counts nowhere")
        assertTrue(filed.review.isEmpty())
        assertTrue(filed.keptAside)
        assertFalse(counts(filed))
        assertEquals(Categories.GIFTS, filed.category?.categoryKey)
    }

    @Test
    fun `a row kept set aside is never the original of a new alert, even when the app passes it in`() {
        val first = pipeline.add(sms(1, Bank.SBI, "19:30", sbiCredit), emptyList(), 1, 2).row
        val aside = pipeline.setAside(first.copy(byHand = ByHand(note = "From Kavya Reddy")))

        val update = pipeline.add(sms(2, Bank.SBI, "19:40", sbiCredit), listOf(aside), 3, 4)

        assertNull(update.duplicate)
        assertFalse(update.row.entry.excluded, "It repeats no row that counts")
        assertTrue(update.changed.isEmpty(), "The row kept aside is not filled in")
    }

    @Test
    fun `an older SMS added late that only might repeat a newer row puts the question on the newer row, where a rebuild puts it`() {
        // The 12:03 charge was stored first; a catch-up scan stores the 12:00 one later.
        val newer = pipeline.add(sms(2, Bank.SLICE, "12:03", cardCharge), emptyList(), 1, 2).row
        val update = pipeline.add(sms(1, Bank.SLICE, "12:00", cardCharge), listOf(newer), 3, 4)
        assertNull(update.duplicate)
        assertFalse(update.row.entry.excluded)
        assertFalse(ReviewReason.POSSIBLE_DUPLICATE in update.row.review)
        val asked = update.changed.single()
        assertEquals(1L, asked.entry.id)
        assertEquals(3L, asked.duplicate?.originalId)
        assertEquals(false, asked.duplicate?.sure)
        assertTrue(ReviewReason.POSSIBLE_DUPLICATE in asked.review)

        // The same as adding the two in order, so your answer on the newer row survives a rebuild.
        val inOrder = pipeline.rebuild(
            listOf(sms(1, Bank.SLICE, "12:00", cardCharge), sms(2, Bank.SLICE, "12:03", cardCharge)),
            listOf(update.row, asked),
            nextId = 5,
        ).rows
        assertEquals(listOf(update.row, asked), inOrder)
        val answered = asked.copy(byHand = ByHand(counted = true))
        val rebuilt = pipeline.rebuild(
            listOf(sms(1, Bank.SLICE, "12:00", cardCharge), sms(2, Bank.SLICE, "12:03", cardCharge)),
            listOf(update.row, answered),
            nextId = 5,
        ).rows
        assertTrue(rebuilt.none { it.needsReview && ReviewReason.POSSIBLE_DUPLICATE in it.review }, "Answered once, asked no more")
    }

    @Test
    fun `the steps look back 32 days by transaction time, and no further`() {
        assertEquals(Duration.ofDays(32), LedgerPipeline.LOOKBACK)
        val now = at("10:00")
        assertEquals(now.minus(Duration.ofDays(32)), LedgerPipeline.lookbackStart(now))

        // The same reference on both sides pairs them whatever the time between, so only the
        // lookback keeps an old row out.
        fun debitAt(time: Instant): LedgerRow {
            val debit = txn(digits = "512", amountPaise = 250_000, channel = Channel.NEFT, reference = "UTR000000777", date = time.atZone(IST).toLocalDate())
            return pipeline.add(SmsTransaction(1, Bank.ICICI, debit, time), emptyList(), 1, 2).row
        }
        val credit = SmsTransaction(
            2, Bank.SBI, txn(direction = Direction.CREDIT, digits = "3456", amountPaise = 250_000, channel = Channel.NEFT, reference = "UTR000000777"), now,
        )
        val start = LedgerPipeline.lookbackStart(now)
        assertNotNull(pipeline.add(credit, listOf(debitAt(start)), 3, 4).pair, "Arrived exactly 32 days earlier")
        assertNull(pipeline.add(credit, listOf(debitAt(start.minusSeconds(1))), 3, 4).pair, "Arrived a second too early")
    }

    @Test
    fun `money back 31 days and 5 minutes after a failed payment by the clock, dated 30 days later, still pairs`() {
        val paymentDay = LocalDate.of(2026, 10, 22)
        val payment = txn(digits = "3456", amountPaise = 99_000, counterparty = "HILLTOP BOOKS", reference = "604500000077", date = paymentDay)
        val moneyBack = txn(
            direction = Direction.CREDIT, digits = "3456", amountPaise = 99_000, reference = "604500000077",
            hints = setOf(TxnHint.REVERSAL), date = paymentDay.plusDays(30),
        )
        val stored = pipeline.add(sms(1, Bank.SBI, "00:05", payment), emptyList(), 1, 2).row
        // The alert for the 30th day comes just after midnight, on the 31st.
        val back = sms(2, Bank.SBI, "00:10", moneyBack, paymentDay.plusDays(31))
        assertEquals(Duration.ofDays(31).plusMinutes(5), Duration.between(stored.entry.receivedAt, back.receivedAt))
        assertEquals(PairType.REVERSAL, pipeline.add(back, listOf(stored), 3, 4).pair?.type)
    }

    // Decision 5: the pipeline makes the card side no SMS reports.

    @Test
    fun `add makes the card side of slice's refund sweep, a second row for the same SMS, linked both ways`() {
        val update = pipeline.add(sms(77, Bank.SLICE, "16:07", sweep), emptyList(), rowId = 10, derivedId = 11)
        val (bank, card) = update.added
        assertEquals(10L, bank.entry.id)
        assertEquals(SLICE_SAVINGS.id, bank.entry.accountId)
        assertEquals(Kind.SELF_TRANSFER, bank.entry.kind)
        assertEquals(11L, bank.entry.linkedId)
        assertEquals(11L, card.entry.id)
        assertTrue(card.entry.derived)
        assertEquals(77L, card.entry.rawSmsId, "Both rows keep the one SMS")
        assertEquals(SLICE_CARD.id, card.entry.accountId)
        assertEquals(Direction.DEBIT, card.entry.direction)
        assertEquals(10L, card.entry.linkedId)
        assertEquals(update.derived?.cardDebit, card.entry)
        assertNull(bank.link?.type)
        assertTrue(card.kindSure)
        assertTrue(update.added.none { it.needsReview })
    }

    @Test
    fun `the id for a card side is left unused when none is made`() {
        val update = pipeline.add(sms(1, Bank.ICICI, "10:00", toKavya), emptyList(), 1, 2)
        assertNull(update.derived)
        assertEquals(listOf(1L), update.added.map { it.entry.id })
    }

    // Decision 4: what you set by hand.

    @Test
    fun `a kind you set wins over the kind rules, sure, with the reason You set this`() {
        val byHand = ByHand(kind = Kind.INVESTMENT)
        val update = pipeline.add(sms(1, Bank.ICICI, "10:00", toKavya), emptyList(), 1, 2, byHand)
        val row = update.row
        assertEquals(Kind.INVESTMENT, row.entry.kind)
        assertEquals("You set this", row.kindReason)
        assertTrue(row.kindSure)
        assertEquals(byHand, row.byHand, "Kept as you set it")
        assertEquals(Kind.SPEND, update.decision.kind, "The update still reports what the rules said")
        assertNull(row.category, "An investment gets no category")
    }

    @Test
    fun `no pair changes a kind you set, on either side`() {
        val credit = pipeline.add(sms(1, Bank.SBI, "10:05", sbiFromRohan), emptyList(), 1, 2).row
        val spend = pipeline.add(sms(2, Bank.ICICI, "10:00", iciciToRohan), listOf(credit), 3, 4, ByHand(kind = Kind.SPEND))
        assertNull(spend.pair, "A transfer would make your spend a self-transfer")
        assertNull(spend.row.entry.linkedId)
        assertEquals(Kind.SPEND, spend.row.entry.kind)
        assertTrue(spend.changed.isEmpty())

        val income = pipeline.add(sms(1, Bank.SBI, "10:05", sbiFromRohan), emptyList(), 1, 2, ByHand(kind = Kind.INCOME)).row
        assertEquals(Kind.INCOME, income.entry.kind)
        assertNull(pipeline.add(sms(2, Bank.ICICI, "10:00", iciciToRohan), listOf(income), 3, 4).pair)
    }

    @Test
    fun `a reversal still links a row whose kind you set, because it changes no kind`() {
        // A fund payment that failed, which you marked as an investment.
        val payment = txn(digits = "3456", amountPaise = 99_000, counterparty = "HILLTOP BOOKS", reference = "604500000078")
        val moneyBack = txn(direction = Direction.CREDIT, digits = "3456", amountPaise = 99_000, reference = "604500000078", hints = setOf(TxnHint.REVERSAL))
        val stored = pipeline.add(sms(1, Bank.SBI, "10:00", payment), emptyList(), 1, 2, ByHand(kind = Kind.INVESTMENT)).row
        val update = pipeline.add(sms(2, Bank.SBI, "15:00", moneyBack), listOf(stored), 3, 4)
        assertEquals(PairType.REVERSAL, update.pair?.type)
        assertEquals(Kind.INVESTMENT, update.changed.single().entry.kind)
    }

    @Test
    fun `whether you counted a row changes only whether it counts, not its duplicate record`() {
        val first = pipeline.add(sms(1, Bank.SLICE, "10:00", cardCharge), emptyList(), 1, 2).row
        val second = sms(2, Bank.SLICE, "10:03", cardCharge)
        val plain = pipeline.add(second, listOf(first), 3, 4)
        assertEquals(false, plain.duplicate?.sure, "A possible duplicate when nothing is set")

        val counted = pipeline.add(second, listOf(first), 3, 4, ByHand(counted = true))
        assertEquals(plain.row.duplicate, counted.row.duplicate, "It keeps its duplicate record")
        assertFalse(counted.row.entry.excluded)
        assertTrue(counts(counted.row))
        assertFalse(ReviewReason.POSSIBLE_DUPLICATE in counted.row.review, "Answered")

        val notCounted = pipeline.add(second, listOf(first), 3, 4, ByHand(counted = false))
        assertEquals(plain.row.duplicate, notCounted.row.duplicate)
        assertFalse(notCounted.row.entry.excluded, "The pipeline did not set it aside; you left it out")
        assertFalse(counts(notCounted.row))
        assertTrue(notCounted.row.review.isEmpty())

        val alone = pipeline.add(sms(5, Bank.ICICI, "11:00", toKavya), emptyList(), 5, 6, ByHand(counted = false))
        assertFalse(counts(alone.row), "Not counted, though it repeats nothing")
    }

    @Test
    fun `a link you made stands, and the rules neither pair nor make a card side for the row`() {
        val credit = pipeline.add(sms(1, Bank.SBI, "10:05", sbiFromRohan), emptyList(), 1, 2).row
        val linked = pipeline.add(sms(2, Bank.ICICI, "10:00", iciciToRohan), listOf(credit), 3, 4, ByHand(link = HandLink.LinkedTo(42)))
        assertEquals(42L, linked.row.entry.linkedId)
        assertEquals(RowLink(null, PairStrength.STRONG, "You linked these"), linked.row.link)
        assertNull(linked.pair)
        assertTrue(linked.changed.isEmpty())

        val unlinked = pipeline.add(sms(2, Bank.ICICI, "10:00", iciciToRohan), listOf(credit), 3, 4, ByHand(link = HandLink.Unlinked))
        assertNull(unlinked.row.entry.linkedId)
        assertNull(unlinked.row.link)
        assertNull(unlinked.pair)

        val sweepAlone = pipeline.add(sms(77, Bank.SLICE, "16:07", sweep), emptyList(), 10, 11, ByHand(link = HandLink.Unlinked))
        assertNull(sweepAlone.derived)
        assertEquals(1, sweepAlone.added.size)
    }

    @Test
    fun `rows you linked or unlinked by hand are left out when another row looks for its other side`() {
        val unlinked = pipeline.add(sms(1, Bank.SBI, "10:05", sbiFromRohan), emptyList(), 1, 2, ByHand(link = HandLink.Unlinked)).row
        assertNull(pipeline.add(sms(2, Bank.ICICI, "10:00", iciciToRohan), listOf(unlinked), 3, 4).pair)
    }

    @Test
    fun `a category you chose wins over every layer`() {
        val row = pipeline.add(sms(1, Bank.ICICI, "10:00", toKavya), emptyList(), 1, 2, ByHand(categoryKey = Categories.GIFTS)).row
        val category = assertNotNull(row.category)
        assertEquals(Categories.GIFTS, category.categoryKey)
        assertEquals(CategoryLayer.MANUAL, category.layer)
        assertEquals(1.0, category.score)
        assertEquals("You chose this category", category.reason)
        assertFalse(category.needsReview)
        assertEquals(FIRST_RUN_CATEGORISER.categorise(row.entry)?.merchant, category.merchant)
    }

    @Test
    fun `a duplicate fills in the row it repeats, but the kind you set there stays`() {
        val mine = LedgerPipeline(context.copy(selfVpas = listOf("rohan.fed@okexample")), FIRST_RUN_CATEGORISER)
        val fromYou = sbiCollect.copy(vpa = "rohan.fed@okexample")
        val plain = mine.add(sms(1, Bank.SBI, "19:30", sbiCredit), emptyList(), 1, 2).row
        assertEquals(Kind.SELF_TRANSFER, mine.add(sms(2, Bank.SBI, "19:31", fromYou), listOf(plain), 3, 4).changed.single().entry.kind)

        val income = mine.add(sms(1, Bank.SBI, "19:30", sbiCredit), emptyList(), 1, 2, ByHand(kind = Kind.INCOME)).row
        val filled = mine.add(sms(2, Bank.SBI, "19:31", fromYou), listOf(income), 3, 4).changed.single()
        assertEquals("rohan.fed@okexample", filled.entry.vpa)
        assertEquals(Kind.INCOME, filled.entry.kind)
        assertEquals("You set this", filled.kindReason)
        assertEquals(ByHand(kind = Kind.INCOME), filled.byHand)
    }

    @Test
    fun `your note is kept`() {
        val note = ByHand(note = "Split with Meera Nair")
        assertEquals(note, pipeline.add(sms(1, Bank.ICICI, "10:00", toKavya), emptyList(), 1, 2, note).row.byHand)
    }

    @Test
    fun `refresh works a row out again after you set something on it`() {
        val row = pipeline.add(sms(1, Bank.ICICI, "10:00", toKavya), emptyList(), 1, 2).row

        val filed = pipeline.refresh(row.copy(byHand = ByHand(categoryKey = Categories.GIFTS)))
        assertEquals(CategoryLayer.MANUAL, filed.category?.layer)
        assertTrue(filed.review.isEmpty())

        val investment = pipeline.refresh(row.copy(byHand = ByHand(kind = Kind.INVESTMENT)))
        assertEquals(Kind.INVESTMENT, investment.entry.kind)
        assertEquals("You set this", investment.kindReason)
        assertNull(investment.category)

        val leftOut = pipeline.refresh(row.copy(byHand = ByHand(counted = false)))
        assertFalse(counts(leftOut))
        assertEquals(row.entry, leftOut.entry, "Only whether it counts changes")
    }

    @Test
    fun `refresh unlinks a row you unlinked, and the kind rules decide its kind again`() {
        val debit = pipeline.add(sms(1, Bank.ICICI, "10:00", plainDebit), emptyList(), 1, 2).row
        val paired = pipeline.add(sms(2, Bank.SBI, "10:10", plainCredit), listOf(debit), 3, 4).changed.single()
        assertEquals(Kind.SELF_TRANSFER, paired.entry.kind)

        val unlinked = pipeline.refresh(paired.copy(byHand = ByHand(link = HandLink.Unlinked)))
        assertNull(unlinked.entry.linkedId)
        assertNull(unlinked.link)
        assertEquals(Kind.SPEND, unlinked.entry.kind)
        assertEquals(debit.kindReason, unlinked.kindReason)

        val confirmed = pipeline.refresh(paired.copy(byHand = ByHand(kind = Kind.SELF_TRANSFER, link = HandLink.LinkedTo(3))))
        assertEquals(3L, confirmed.entry.linkedId)
        assertEquals(RowLink(null, PairStrength.STRONG, "You linked these"), confirmed.link)
        assertTrue(confirmed.review.isEmpty())
    }

    // Decision 7: why a row waits for review.

    @Test
    fun `a kind the rules guessed waits for review until you set it`() {
        val row = pipeline.add(sms(1, Bank.SBI, "10:00", atmDebit), emptyList(), 1, 2).row
        assertEquals(setOf(ReviewReason.KIND_UNSURE), row.review)
        assertTrue(row.needsReview)
        assertFalse(pipeline.refresh(row.copy(byHand = ByHand(kind = Kind.CASH_WITHDRAWAL))).needsReview)
    }

    @Test
    fun `a weak pair waits for review on both rows`() {
        val debit = pipeline.add(sms(1, Bank.ICICI, "10:00", plainDebit), emptyList(), 1, 2).row
        val update = pipeline.add(sms(2, Bank.SBI, "10:10", plainCredit), listOf(debit), 3, 4)
        assertEquals(PairStrength.WEAK, update.pair?.strength)
        assertEquals(setOf(ReviewReason.WEAK_PAIR), update.row.review)
        assertEquals(setOf(ReviewReason.WEAK_PAIR), update.changed.single().review)
    }

    @Test
    fun `a possible duplicate waits for review until you say whether it counts`() {
        val first = pipeline.add(sms(1, Bank.SLICE, "10:00", cardCharge), emptyList(), 1, 2).row
        val second = pipeline.add(sms(2, Bank.SLICE, "10:03", cardCharge), listOf(first), 3, 4).row
        assertTrue(ReviewReason.POSSIBLE_DUPLICATE in second.review)
        assertFalse(ReviewReason.POSSIBLE_DUPLICATE in first.review)
        assertFalse(ReviewReason.POSSIBLE_DUPLICATE in pipeline.refresh(second.copy(byHand = ByHand(counted = true))).review)
        assertTrue(pipeline.refresh(second.copy(byHand = ByHand(counted = false))).review.isEmpty(), "Left out, so nothing to ask")
    }

    @Test
    fun `a category the categoriser asks about waits for review`() {
        val row = pipeline.add(sms(1, Bank.ICICI, "10:00", toKavya), emptyList(), 1, 2).row
        assertEquals(CategoryLayer.PERSON_DEFAULT, row.category?.layer)
        assertEquals(setOf(ReviewReason.CATEGORY), row.review)
        assertEquals(row.review, reviewReasons(row))
    }

    @Test
    fun `reviewReasons names every question a row raises, and none for a row set aside`() {
        val row = pipeline.add(sms(1, Bank.ICICI, "10:00", toKavya), emptyList(), 1, 2).row
        val everything = row.copy(
            kindSure = false,
            link = RowLink(PairType.TRANSFER, PairStrength.WEAK, "An invented weak pair"),
            duplicate = DuplicateMatch(9, "An invented possible duplicate", sure = false),
        )
        assertEquals(ReviewReason.entries.toSet(), reviewReasons(everything))
        assertTrue(reviewReasons(everything.copy(entry = everything.entry.copy(excluded = true))).isEmpty())
        val nothing = everything.copy(
            kindSure = true,
            link = RowLink(PairType.TRANSFER, PairStrength.STRONG, "An invented strong pair"),
            duplicate = null,
            category = null,
        )
        assertTrue(reviewReasons(nothing).isEmpty())
    }

    @Test
    fun `a row set aside never waits for review, even with a kind the rules guessed`() {
        val withReference = atmDebit.copy(reference = "ATM000123")
        val first = pipeline.add(sms(1, Bank.SBI, "10:00", withReference), emptyList(), 1, 2).row
        val repeat = pipeline.add(sms(2, Bank.SBI, "10:01", withReference), listOf(first), 3, 4).row
        assertTrue(repeat.entry.excluded)
        assertFalse(repeat.kindSure)
        assertTrue(repeat.review.isEmpty())
        assertEquals(setOf(ReviewReason.KIND_UNSURE), first.review)
    }

    // Decision 8: history.

    @Test
    fun `history starts at the first day of the month before the first scan`() {
        assertEquals(LocalDate.of(2026, 10, 1), LedgerPipeline.historyStart(LocalDate.of(2026, 11, 24)))
        assertEquals(LocalDate.of(2026, 10, 1), LedgerPipeline.historyStart(LocalDate.of(2026, 11, 1)))
        assertEquals(LocalDate.of(2025, 12, 1), LedgerPipeline.historyStart(LocalDate.of(2026, 1, 31)))
    }

    @Test
    fun `rows dated before the cut-off are worked out as usual but never wait for review`() {
        val cutOff = LocalDate.of(2026, 10, 1)
        val withHistory = LedgerPipeline(context, FIRST_RUN_CATEGORISER, historyBefore = cutOff)
        val lastDay = cutOff.minusDays(1)
        val old = withHistory.add(sms(1, Bank.ICICI, "10:00", toKavya.copy(date = lastDay)), emptyList(), 1, 2).row
        assertEquals(CategoryLayer.PERSON_DEFAULT, old.category?.layer, "Worked out as usual")
        assertTrue(old.review.isEmpty())
        assertEquals(setOf(ReviewReason.CATEGORY), reviewReasons(old), "What it would ask if it were not history")

        val first = withHistory.add(sms(2, Bank.ICICI, "10:00", toKavya.copy(date = cutOff)), emptyList(), 3, 4).row
        assertEquals(setOf(ReviewReason.CATEGORY), first.review, "The cut-off day itself is not history")
    }

    // Decision 3 (with 1 and 5): the rebuild.

    /** Messages with a duplicate, a pair, a card side and a possible duplicate among them. */
    private val messages = listOf(
        sms(1, Bank.SLICE, "16:07", sweep),
        sms(2, Bank.SBI, "19:30", sbiCredit),
        sms(3, Bank.SBI, "19:31", sbiCollect),
        sms(4, Bank.ICICI, "11:00", iciciToRohan),
        sms(5, Bank.SBI, "11:05", sbiFromRohan),
        sms(6, Bank.SLICE, "12:00", cardCharge),
        sms(7, Bank.SLICE, "12:03", cardCharge),
        sms(8, Bank.ICICI, "13:00", toKavya),
    )

    @Test
    fun `a rebuild makes the rows that adding each SMS in arrival order makes, whatever order it gets them in`() {
        val builder = LedgerBuilder(pipeline)
        for (message in messages.sortedBy { it.receivedAt }) builder.add(message)
        val rebuilt = pipeline.rebuild(messages.shuffled(Random(7)))
        assertEquals(builder.rows, rebuilt.rows)
        assertEquals(rebuilt, pipeline.rebuild(messages.reversed()))
        assertTrue(rebuilt.removedIds.isEmpty())
    }

    @Test
    fun `a rebuild keeps each SMS's ids and what you set by hand, on both rows of a message`() {
        // Rows from an earlier run, with ids that do not follow the order the messages arrived in.
        val earlier = LedgerBuilder(pipeline)
        for ((index, message) in messages.sortedBy { it.receivedAt }.withIndex()) {
            earlier.add(message, rowId = 100L - 2 * index, derivedId = 101L - 2 * index)
        }
        val card = earlier.rows.single { it.entry.derived }
        val kavya = earlier.rows.single { it.entry.rawSmsId == 8L }
        val old = earlier.rows.map { row ->
            when (row.entry.id) {
                card.entry.id -> row.copy(byHand = ByHand(note = "slice refund sweep"))
                kavya.entry.id -> row.copy(byHand = ByHand(categoryKey = Categories.GIFTS))
                else -> row
            }
        }
        val newMessage = sms(9, Bank.ICICI, "09:00", toKavya.copy(amountPaise = 12_500))

        val rebuilt = pipeline.rebuild((messages + newMessage).shuffled(Random(3)), old, nextId = 200)
        for (before in old) {
            val after = rebuilt.rows.single { it.entry.rawSmsId == before.entry.rawSmsId && it.entry.derived == before.entry.derived }
            assertEquals(before.entry.id, after.entry.id)
            assertEquals(before.byHand, after.byHand)
        }
        assertEquals(200L, rebuilt.rows.single { it.entry.rawSmsId == 9L }.entry.id, "A new SMS gets the next id")
        assertEquals(CategoryLayer.MANUAL, rebuilt.rows.single { it.entry.id == kavya.entry.id }.category?.layer)
        assertEquals(old.map { it.entry.id }.toSet() + 200L, rebuilt.rows.map { it.entry.id }.toSet())
        assertTrue(rebuilt.removedIds.isEmpty())
    }

    @Test
    fun `a rebuild adds two copies of one SMS that arrived together in the order of their kept ids`() {
        val copyA = sms(5, Bank.ICICI, "10:00", toKavya)
        val copyB = sms(6, Bank.ICICI, "10:00", toKavya)
        val old = listOf(pipeline.add(copyA, emptyList(), 20, 21).row, pipeline.add(copyB, emptyList(), 10, 11).row)
        val rebuilt = pipeline.rebuild(listOf(copyA, copyB), old, nextId = 30)
        assertEquals(listOf(10L, 20L), rebuilt.rows.map { it.entry.id })
        assertEquals(10L, rebuilt.rows[1].duplicate?.originalId, "The smaller id is the original, as findDuplicate expects")
        assertTrue(rebuilt.rows[1].entry.excluded)
    }

    @Test
    fun `a rebuild names the rows no SMS makes any more, such as a card side you unlinked`() {
        val first = pipeline.rebuild(listOf(messages[0], messages[7]))
        val bank = first.rows.single { it.entry.rawSmsId == 1L && !it.entry.derived }
        val card = first.rows.single { it.entry.derived }
        val kavya = first.rows.single { it.entry.rawSmsId == 8L }
        val old = first.rows.map { if (it.entry.id == bank.entry.id) it.copy(byHand = ByHand(link = HandLink.Unlinked)) else it }

        // SMS 8 is no longer a transaction, as after a parser change.
        val rebuilt = pipeline.rebuild(listOf(messages[0]), old, nextId = 50)
        assertEquals(setOf(card.entry.id, kavya.entry.id), rebuilt.removedIds)
        val only = rebuilt.rows.single()
        assertEquals(bank.entry.id, only.entry.id)
        assertNull(only.entry.linkedId)
    }

    @Test
    fun `a row you set something on stays, set aside, while its SMS is no longer a transaction, and counts again when it is`() {
        val first = pipeline.rebuild(listOf(messages[0], messages[7]))
        val kavya = first.rows.single { it.entry.rawSmsId == 8L }
        val yours = kavya.copy(byHand = ByHand(categoryKey = Categories.GIFTS, note = "Birthday gift for Kavya Verma"))
        val old = first.rows.map { if (it.entry.id == kavya.entry.id) yours else it }

        // SMS 8 is no longer a transaction, as after a parser change.
        val without = pipeline.rebuild(listOf(messages[0]), old, nextId = 50)
        assertTrue(without.removedIds.isEmpty(), "Nothing you set is deleted")
        val aside = without.rows.single { it.entry.id == kavya.entry.id }
        assertTrue(aside.entry.excluded, "It counts nowhere")
        assertEquals(yours.byHand, aside.byHand)
        assertTrue(aside.review.isEmpty())

        // A later parser reads it as a transaction again: the row counts again, with its id and what you set.
        val again = pipeline.rebuild(listOf(messages[0], messages[7]), without.rows, nextId = 50)
        assertTrue(again.removedIds.isEmpty())
        val back = again.rows.single { it.entry.rawSmsId == 8L }
        assertEquals(kavya.entry.id, back.entry.id)
        assertFalse(back.entry.excluded)
        assertEquals(yours.byHand, back.byHand)
        assertEquals(CategoryLayer.MANUAL, back.category?.layer)
    }

    @Test
    fun `a row whose only setting is a link goes with its SMS, and the row it was linked to is freed`() {
        val first = pipeline.rebuild(listOf(messages[1], messages[7]))
        val credit = first.rows.single { it.entry.rawSmsId == 2L }
        val kavya = first.rows.single { it.entry.rawSmsId == 8L }
        // You linked the two by hand, and set nothing else. Then SMS 8 is no longer a transaction.
        val old = first.rows.map { row ->
            when (row.entry.id) {
                credit.entry.id -> row.copy(byHand = ByHand(link = HandLink.LinkedTo(kavya.entry.id)))
                kavya.entry.id -> row.copy(byHand = ByHand(link = HandLink.LinkedTo(credit.entry.id)))
                else -> row
            }
        }

        val rebuilt = pipeline.rebuild(listOf(messages[1]), old, nextId = 50)

        assertEquals(setOf(kavya.entry.id), rebuilt.removedIds, "With its link gone, nothing you set is left on it")
        assertEquals(listOf(credit), rebuilt.rows, "The other row is worked out as if never linked")
        assertEquals(rebuilt.rows, pipeline.rebuild(listOf(messages[1]), rebuilt.rows, nextId = 50).rows, "Rebuilt again, nothing changes")
    }

    @Test
    fun `a link you made to a row that a rebuild no longer makes goes, and the other row is worked out as if never linked`() {
        val first = pipeline.rebuild(listOf(messages[0], messages[7]))
        val bank = first.rows.single { it.entry.rawSmsId == 1L && !it.entry.derived }
        val card = first.rows.single { it.entry.derived }
        val kavya = first.rows.single { it.entry.rawSmsId == 8L }
        // You linked the payment to Kavya Verma with the card side Kanakku made for the sweep. Then you unlinked the
        // sweep's bank row, which unlinks its card side too, so that card side is no longer made.
        val old = first.rows.map { row ->
            when (row.entry.id) {
                bank.entry.id, card.entry.id -> row.copy(byHand = ByHand(link = HandLink.Unlinked))
                kavya.entry.id -> row.copy(byHand = ByHand(link = HandLink.LinkedTo(card.entry.id)))
                else -> row
            }
        }

        val rebuilt = pipeline.rebuild(listOf(messages[0], messages[7]), old, nextId = 50)

        assertEquals(setOf(card.entry.id), rebuilt.removedIds)
        val freed = rebuilt.rows.single { it.entry.id == kavya.entry.id }
        assertNull(freed.entry.linkedId)
        assertNull(freed.link)
        assertEquals(kavya, freed, "Your link went with the row, as the database clears it")
        assertTrue(rebuilt.rows.none { it.entry.linkedId in rebuilt.removedIds }, "No row links to a row that is gone")
    }

    @Test
    fun `a rebuild needs a next id above every id in use, and each SMS once`() {
        val old = pipeline.rebuild(listOf(messages[7])).rows
        assertFailsWith<IllegalArgumentException> { pipeline.rebuild(listOf(messages[7]), old, nextId = old.single().entry.id) }
        assertFailsWith<IllegalArgumentException> { pipeline.rebuild(listOf(messages[7], messages[7])) }
        val secondRow = old.single().let { it.copy(entry = it.entry.copy(id = 9)) }
        assertFailsWith<IllegalArgumentException>("Two rows of one SMS") { pipeline.rebuild(listOf(messages[7]), old + secondRow, nextId = 10) }
        assertFailsWith<IllegalArgumentException>("Two rows with one id") { pipeline.rebuild(listOf(messages[7]), old + old, nextId = 10) }
    }

    @Test
    fun `a rebuild with a history cut-off makes the same rows, with nothing from history in the review inbox`() {
        // A payment to Kavya Verma on the day of the sweep, three days before TEST_DAY.
        val older = sms(10, Bank.ICICI, "09:00", toKavya.copy(date = sweepDay))
        val all = messages + older
        val plain = pipeline.rebuild(all).rows
        assertEquals(setOf(ReviewReason.CATEGORY), plain.single { it.entry.rawSmsId == 10L }.review)

        val rebuilt = LedgerPipeline(context, FIRST_RUN_CATEGORISER, historyBefore = TEST_DAY).rebuild(all).rows
        assertEquals(plain.map { if (it.entry.date.isBefore(TEST_DAY)) it.copy(review = emptySet()) else it }, rebuilt)
        assertTrue(rebuilt.any { it.needsReview }, "Rows from the cut-off day on still wait")
    }

    // Decision 39: linking a row frees the row it was linked to before.

    @Test
    fun `freed takes a row off its other side, so the rules may pair it again, and keeps the rest of what you set`() {
        val credit = pipeline.add(sms(1, Bank.SBI, "10:05", sbiFromRohan), emptyList(), 1, 2).row
        val paired = pipeline.add(sms(2, Bank.ICICI, "10:20", iciciToRohan), listOf(credit), 3, 4).changed.single()
        assertEquals(3L, paired.entry.linkedId)

        val freed = pipeline.freed(paired.copy(byHand = ByHand(link = HandLink.LinkedTo(3), note = "Rent share")))

        assertNull(freed.entry.linkedId)
        assertNull(freed.link)
        assertNull(freed.byHand.link, "Cleared to nothing, not Unlinked: you never said it has no other side")
        assertEquals("Rent share", freed.byHand.note)
        val again = pipeline.add(sms(3, Bank.ICICI, "10:25", iciciToRohan), listOf(freed), 5, 6)
        assertEquals(1L, again.pair?.match?.id, "The rules may pair it again")
    }

    // Decision 42: rows you entered by hand.

    /** A row you entered that looks just like [row], which the pipeline made from an SMS. */
    private fun typedLike(row: LedgerRow) = row.copy(entry = row.entry.copy(rawSmsId = null))

    @Test
    fun `cashSpend makes a spend in the cash account with your category and no SMS, and it counts`() {
        val cash = pipeline.cashSpend(id = 1, amountPaise = 15_000, date = TEST_DAY, enteredAt = at("13:30"), categoryKey = Categories.FOOD)

        assertNull(cash.entry.rawSmsId)
        assertTrue(cash.entry.isManual)
        assertEquals(TestAccounts.CASH.id, cash.entry.accountId)
        assertEquals(AccountType.CASH, cash.entry.accountType)
        assertEquals(Kind.SPEND, cash.entry.kind)
        assertEquals(Direction.DEBIT, cash.entry.direction)
        assertEquals(15_000L, cash.entry.amountPaise)
        assertEquals(TEST_DAY, cash.entry.date)
        assertEquals(Categories.FOOD, cash.category?.categoryKey)
        assertEquals(CategoryLayer.MANUAL, cash.category?.layer)
        assertTrue(cash.review.isEmpty())
        assertEquals(15_000L, spendPaise(cash, null, countCashWithdrawals = false), "Cash you spent counts, whatever the cash switch says")
        assertFailsWith<IllegalArgumentException> { pipeline.cashSpend(2, 0, TEST_DAY, at("13:30"), Categories.FOOD) }
    }

    @Test
    fun `cashSpend puts the spend in the cash account you have not archived`() {
        val oldCash = Account(9, "Old cash", null, AccountType.CASH, archived = true)
        val withOldCash = LedgerPipeline(context.copy(accounts = context.accounts + oldCash), FIRST_RUN_CATEGORISER)
        val cash = withOldCash.cashSpend(1, 15_000, TEST_DAY, at("13:30"), Categories.FOOD)
        assertEquals(TestAccounts.CASH.id, cash.entry.accountId)
        assertTrue(counts(cash))
    }

    @Test
    fun `an SMS never takes a row you entered as its duplicate, its original or its other side`() {
        val credit = typedLike(pipeline.add(sms(1, Bank.SBI, "19:30", sbiCredit), emptyList(), 1, 2).row)
        val collect = pipeline.add(sms(2, Bank.SBI, "19:31", sbiCollect), listOf(credit), 3, 4)
        assertNull(collect.duplicate, "No SMS repeats a row you entered")
        assertFalse(collect.row.entry.excluded)
        assertTrue(collect.changed.isEmpty(), "Nothing fills in a row you entered")

        val laterCollect = typedLike(pipeline.add(sms(2, Bank.SBI, "19:31", sbiCollect), emptyList(), 1, 2).row)
        val lateCredit = pipeline.add(sms(1, Bank.SBI, "19:30", sbiCredit), listOf(laterCollect), 3, 4)
        assertNull(lateCredit.duplicate, "A row you entered is never the original of an SMS stored late")
        assertFalse(lateCredit.row.entry.excluded)

        val fromRohan = typedLike(pipeline.add(sms(1, Bank.SBI, "10:05", sbiFromRohan), emptyList(), 1, 2).row)
        val toRohan = pipeline.add(sms(2, Bank.ICICI, "10:20", iciciToRohan), listOf(fromRohan), 3, 4)
        assertNull(toRohan.pair, "A row you entered is no pair side")
        assertNull(toRohan.row.entry.linkedId)
        assertTrue(toRohan.changed.isEmpty())
    }

    @Test
    fun `a rebuild keeps a row you entered as it is, with what you set on it, linked only where you linked it`() {
        val first = pipeline.rebuild(messages).rows
        val kavya = first.single { it.entry.rawSmsId == 8L }
        val cash = pipeline.cashSpend(100, 45_000, TEST_DAY, at("13:10"), Categories.GIFTS)
        // You linked the cash to the payment to Kavya Verma, and wrote a note on it.
        val yours = pipeline.refresh(
            cash.copy(byHand = cash.byHand.copy(link = HandLink.LinkedTo(kavya.entry.id), note = "Gift for Kavya Verma, half in cash")),
        )
        val old = first.map { if (it.entry.id == kavya.entry.id) it.copy(byHand = ByHand(link = HandLink.LinkedTo(100))) else it } + yours

        val rebuilt = pipeline.rebuild(messages.reversed(), old, nextId = 101)

        assertTrue(rebuilt.removedIds.isEmpty())
        assertEquals(yours, rebuilt.rows.single { it.entry.id == 100L }, "Kept as it is")
        assertEquals(kavya.entry.id, yours.entry.linkedId)
        assertEquals(100L, rebuilt.rows.single { it.entry.id == kavya.entry.id }.entry.linkedId)
        assertEquals(rebuilt.rows, pipeline.rebuild(messages, rebuilt.rows, nextId = 101).rows, "Rebuilt again, nothing changes")
    }

    @Test
    fun `a rebuild drops your link from a row you entered to a row no SMS makes any more, and keeps the row`() {
        val first = pipeline.rebuild(listOf(messages[0], messages[7])).rows
        val kavya = first.single { it.entry.rawSmsId == 8L }
        val cash = pipeline.cashSpend(100, 45_000, TEST_DAY, at("13:10"), Categories.GIFTS)
        val yours = pipeline.refresh(cash.copy(byHand = cash.byHand.copy(link = HandLink.LinkedTo(kavya.entry.id))))
        val old = first.map { if (it.entry.id == kavya.entry.id) it.copy(byHand = ByHand(link = HandLink.LinkedTo(100))) else it } + yours

        // SMS 8 is no longer a transaction, as after a parser change.
        val rebuilt = pipeline.rebuild(listOf(messages[0]), old, nextId = 101)

        assertEquals(setOf(kavya.entry.id), rebuilt.removedIds, "With its link gone, nothing you set is left on it")
        assertEquals(cash, rebuilt.rows.single { it.entry.id == 100L }, "The row you entered stays, as you entered it")
    }

    @Test
    fun `a rebuild of rows you entered alone keeps every one`() {
        val lunch = pipeline.cashSpend(1, 15_000, TEST_DAY, at("13:30"), Categories.FOOD)
        val auto = pipeline.cashSpend(2, 6_000, TEST_DAY, at("18:00"), Categories.TRANSPORT)

        val rebuilt = pipeline.rebuild(emptyList(), listOf(lunch, auto), nextId = 3)

        assertEquals(listOf(lunch, auto), rebuilt.rows)
        assertTrue(rebuilt.removedIds.isEmpty())
    }

    // Decision 26: cards and accounts you have not added, or archived.

    /** ₹250 by UPI to Mango Mart from an ICICI account ending 1234, which is none of the test accounts. */
    private val fromAccountNotAdded = txn(digits = "1234", amountPaise = 25_000, counterparty = "MANGO MART", vpa = "mangomart@okexample")

    @Test
    fun `a message naming digits that are none of your accounts is kept, counts nowhere and says why, until you add the account`() {
        val unknown = pipeline.add(sms(1, Bank.ICICI, "10:00", fromAccountNotAdded), emptyList(), 1, 2).row
        assertNull(unknown.entry.accountId, "No account of yours has these digits")
        assertEquals("1234", unknown.entry.accountDigits, "The digits the SMS names are kept")
        assertTrue(unknown.notAdded)
        assertEquals(LeftOut.NOT_ADDED, leftOut(unknown))
        assertEquals("Card or account not added", leftOut(unknown)?.reason)
        assertTrue(showsInLists(unknown), "Shown muted, with the reason")
        assertTrue(unknown.review.isEmpty(), "Nothing to ask about a row that counts nowhere")
        assertEquals(0L, spendPaise(unknown, null, countCashWithdrawals = true))

        val noDigits = pipeline.add(sms(2, Bank.SBI, "19:31", sbiCollect), listOf(unknown), 3, 4).row
        assertEquals(TestAccounts.SBI_SAVINGS.id, noDigits.entry.accountId)
        assertFalse(noDigits.notAdded, "A message that names no digits counts as before")
        assertTrue(counts(noDigits))

        // You add the account, and the rebuild that change asks for counts the row, with its id and what you set.
        val messages = listOf(sms(1, Bank.ICICI, "10:00", fromAccountNotAdded), sms(2, Bank.SBI, "19:31", sbiCollect))
        val old = listOf(unknown.copy(byHand = ByHand(note = "Groceries with Meera Nair")), noDigits)
        val salary = Account(8, "ICICI salary", Bank.ICICI, AccountType.BANK_ACCOUNT, "1234")
        val withSalary = LedgerPipeline(context.copy(accounts = context.accounts + salary), FIRST_RUN_CATEGORISER)
        val rebuilt = withSalary.rebuild(messages, old, nextId = 5)
        val back = rebuilt.rows.single { it.entry.rawSmsId == 1L }
        assertEquals(unknown.entry.id, back.entry.id)
        assertEquals(salary.id, back.entry.accountId)
        assertFalse(back.notAdded)
        assertTrue(counts(back))
        assertEquals(fromAccountNotAdded.amountPaise, spendPaise(back, null, countCashWithdrawals = true))
        assertEquals("Groceries with Meera Nair", back.byHand.note)
    }

    @Test
    fun `archiving a card keeps its rows and the card side Kanakku made, with what you set, counted nowhere, and restoring it counts them again`() {
        val first = pipeline.rebuild(messages)
        val bank = first.rows.single { it.entry.rawSmsId == 1L && !it.entry.derived }
        val card = first.rows.single { it.entry.derived }
        val charge = first.rows.single { it.entry.rawSmsId == 6L }
        val again = first.rows.single { it.entry.rawSmsId == 7L }
        val old = first.rows.map { row ->
            when (row.entry.id) {
                card.entry.id -> row.copy(byHand = ByHand(note = "slice refund sweep"))
                charge.entry.id -> row.copy(byHand = ByHand(categoryKey = Categories.SHOPPING))
                else -> row
            }
        }
        val archivedCard = LedgerContext(
            TestAccounts.ALL.map { if (it == SLICE_CARD) it.copy(archived = true) else it },
            selfNames = context.selfNames,
        )

        val archived = LedgerPipeline(archivedCard, FIRST_RUN_CATEGORISER).rebuild(messages, old, nextId = 20)

        assertTrue(archived.removedIds.isEmpty(), "Nothing is deleted")
        for (before in old) {
            val after = archived.rows.single { it.entry.id == before.entry.id }
            assertEquals(before.entry.accountId, after.entry.accountId, "Every row keeps its account")
            assertEquals(before.byHand, after.byHand, "and what you set on it")
        }
        val onCard = archived.rows.filter { it.entry.accountId == SLICE_CARD.id }
        assertEquals(setOf(card.entry.id, charge.entry.id, again.entry.id), onCard.map { it.entry.id }.toSet())
        for (row in onCard) {
            assertEquals(LeftOut.NOT_ADDED, leftOut(row), "Row ${row.entry.id} counts nowhere")
            assertTrue(row.review.isEmpty(), "Row ${row.entry.id} asks nothing")
        }
        val cardSide = archived.rows.single { it.entry.id == card.entry.id }
        assertTrue(cardSide.entry.derived, "The card side is still made")
        assertEquals(card.entry.id, archived.rows.single { it.entry.id == bank.entry.id }.entry.linkedId)
        val november = YearMonth.of(2026, 11)
        assertEquals(
            spendline(november, first.rows).totalPaise - 2 * cardCharge.amountPaise,
            spendline(november, archived.rows).totalPaise,
            "The two card charges are out of spend",
        )

        // Restored, the ledger is what it was before you archived the card.
        val restored = pipeline.rebuild(messages, archived.rows, nextId = 20)
        assertTrue(restored.removedIds.isEmpty())
        assertEquals(pipeline.rebuild(messages, old, nextId = 20).rows, restored.rows)
        assertTrue(restored.rows.filter { it.entry.accountId == SLICE_CARD.id }.none { it.notAdded })
    }
}
