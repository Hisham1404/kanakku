package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.NoticeType
import io.github.hisham1404.kanakku.parser.ParsedTransaction
import io.github.hisham1404.kanakku.parser.Sms
import io.github.hisham1404.kanakku.parser.SmsOutcome
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.EDGE_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SBI_SAVINGS
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SLICE_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SLICE_SAVINGS
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The six cases the template review left for the ledger, and the cases a later review of the
 * ledger found, from invented SMS through the real parser and every ledger step, in arrival order,
 * the way the app's worker will run them.
 */
class LedgerNotesTest {
    private val parser = SmsParser()
    private val context = LedgerContext(TestAccounts.ALL)

    /** One invented SMS and when it arrived. */
    private class Message(val sender: String, val body: String, val receivedAt: Instant)

    private fun sms(sender: String, body: String, time: String, day: LocalDate = TEST_DAY) = Message(sender, body, at(time, day))

    private fun outcomeOf(message: Message): SmsOutcome = parser.parse(Sms(message.sender, message.body, message.receivedAt))

    /** The transaction a template reads from [message]. */
    private fun txnOf(message: Message): ParsedTransaction =
        assertIs<BankMessage.Transaction>(assertIs<SmsOutcome.Recognised>(outcomeOf(message)).message).txn

    /** Parses [messages] in order and runs them through the ledger. Each must be a message a template reads, or an OTP. */
    private fun run(context: LedgerContext, vararg messages: Message): LedgerReplay {
        val replay = LedgerReplay(context)
        messages.forEachIndexed { index, message ->
            val outcome = outcomeOf(message)
            assertTrue(outcome is SmsOutcome.Recognised || outcome is SmsOutcome.Otp, "Message ${index + 1} was not read: $outcome")
            replay.add(index + 1L, message.receivedAt, outcome)
        }
        return replay
    }

    // Note 1.

    private val collectApproved = sms(
        "VM-SBIUPI-S",
        "Dear SBI UPI User, ur Collect Req of Rs300 to kavya.reddy@okexample (Ref No 604512398775) has been approved by Payer on 21Nov26",
        "19:30",
    )
    private val creditAlert = sms(
        "VM-SBIUPI-S",
        "Dear SBI UPI User, ur A/cX3456 credited by Rs300 on 21Nov26 by (Ref no 604512398775)",
        "19:31",
    )

    @Test
    fun `note 1 - SBI's digit-less collect alert joins the single SBI account, and its credit alert is the same money`() {
        assertNull(txnOf(collectApproved).accountDigits, "The collect alert names no account")
        val replay = run(context, collectApproved, creditAlert)
        val (collect, credit) = replay.steps
        assertEquals(AccountMatch.Found(SBI_SAVINGS), collect.match)
        assertEquals(SBI_SAVINGS.id, replay.entry(collect.entryId).accountId)
        assertEquals("3456", collect.txn.accountDigits, "Taken from the credit alert")
        assertEquals(AccountMatch.Found(SBI_SAVINGS), credit.match)
        assertEquals(collect.entryId, credit.duplicate?.originalId)
        assertTrue(replay.entry(credit.entryId).excluded)
        val counted = replay.entries.filter { !it.excluded }
        assertEquals(listOf(30_000L), counted.map { it.amountPaise })
        assertEquals(Kind.INCOME, counted.single().kind)
    }

    @Test
    fun `note 1 and note 5 - a nameless credit alert first still becomes a self-transfer once the collect alert names your UPI ID`() {
        val mine = context.copy(selfNames = listOf("Rohan Mehra"), selfVpas = listOf("rohan.fed@okexample"))
        val fromFederal = sms(
            "VM-SBIUPI-S",
            "Dear SBI UPI User, ur Collect Req of Rs300 to rohan.fed@okexample (Ref No 604512398775) has been approved by Payer on 21Nov26",
            "19:31",
        )
        val replay = run(mine, creditAlert.copyAt("19:30"), fromFederal)
        val (credit, collect) = replay.steps
        assertEquals(credit.entryId, collect.duplicate?.originalId)
        val kept = replay.entry(credit.entryId)
        assertFalse(kept.excluded)
        assertEquals(Kind.SELF_TRANSFER, kept.kind)
        assertEquals("rohan.fed@okexample", kept.vpa)
        assertEquals(KindRule.SELF_NAME, credit.decision.rule)
        assertTrue(replay.entries.none { it.kind == Kind.INCOME })
    }

    private val sbiSalary = Account(9, "SBI salary", Bank.SBI, AccountType.BANK_ACCOUNT, "778")

    @Test
    fun `note 1 - with two SBI accounts the digit-less alert waits for review, until its credit alert names the account`() {
        val twoAccounts = context.copy(accounts = context.accounts + sbiSalary)
        val waiting = run(twoAccounts, collectApproved)
        val alone = waiting.steps.single()
        assertEquals(AccountMatch.Ambiguous(listOf(SBI_SAVINGS, sbiSalary)), alone.match)
        assertNull(waiting.entry(alone.entryId).accountId, "Kept with no account, never dropped")

        val replay = run(twoAccounts, collectApproved, creditAlert)
        val (collect, credit) = replay.steps
        assertEquals(collect.entryId, credit.duplicate?.originalId)
        assertEquals(AccountMatch.Found(SBI_SAVINGS), collect.match, "Matched again with the credit alert's digits")
        assertEquals(SBI_SAVINGS.id, replay.entry(collect.entryId).accountId)
        assertEquals(1, replay.entries.count { !it.excluded })
    }

    @Test
    fun `note 1 - with two SBI accounts the collect alert first still pairs with your transfer once its credit alert names the account`() {
        val mine = context.copy(accounts = context.accounts + sbiSalary, selfNames = listOf("Rohan Mehra"))
        val fromIcici = sms(
            "AX-ICICIT-S",
            "ICICI Bank Acct XX512 debited for Rs 300.00 on 21-Nov-26; ROHAN MEHRA credited. UPI:604512398775. " +
                "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000.",
            "19:29",
        )
        val approvedFromIcici = sms(
            "VM-SBIUPI-S",
            "Dear SBI UPI User, ur Collect Req of Rs300 to rohan.icici@okexample (Ref No 604512398775) has been approved by Payer on 21Nov26",
            "19:30",
        )
        val replay = run(mine, fromIcici, approvedFromIcici, creditAlert)
        val (debit, collect, credit) = replay.steps
        assertEquals(collect.entryId, credit.duplicate?.originalId)
        assertTrue(replay.entry(credit.entryId).excluded)
        val kept = replay.entry(collect.entryId)
        assertEquals(SBI_SAVINGS.id, kept.accountId, "The account comes from the credit alert's digits")
        assertEquals(debit.entryId, kept.linkedId)
        assertEquals(collect.entryId, replay.entry(debit.entryId).linkedId)
        assertEquals(PairStrength.STRONG, collect.pair?.strength, "Both sides carry the same reference")
        assertEquals(Kind.SELF_TRANSFER, kept.kind)
        assertTrue(replay.entries.filter { !it.excluded }.none { it.kind == Kind.INCOME })
    }

    // Note 2.

    private val atmWithdrawal = sms(
        "VM-ATMSBI-S",
        "Dear SBI Customer, Rs.500 withdrawn at SBI ATM S1BW000123456 from A/cX3456 on 21Nov26 Transaction Number 2345. " +
            "Available Balance Rs.8120.55. If not withdrawn by you, forward this SMS to 9000000000 / call 1800000000 or " +
            "1800000000 to block your card. Call 1800000000 if cash not received.",
        "10:05",
    )
    private val atmFailed = sms(
        "VM-ATMSBI-S",
        "Dear SBI Customer, Rs.500 debited from A/c.x3456 at SBI ATM S1BW000123457 on 21Nov26 Transaction Number 2345 " +
            "failed due to technical reasons, reversal initiated. Inconvenience is regretted.",
        "10:20",
    )
    private val atmReversal = sms(
        "JD-CBSSBI-S",
        "Your AC XXXXX123456 Credited INR 500.00 on 22/11/26 -REVERSE ATM WDL. Avl Bal INR 8,620.55.-SBI",
        "09:00",
        TEST_DAY.plusDays(1),
    )

    private fun assertNetsToZero(replay: LedgerReplay) {
        for (countCash in listOf(true, false)) {
            val line = spendline(YearMonth.from(TEST_DAY), replay.entries, countCash)
            assertEquals(0L, line.totalPaise, "cash counted: $countCash")
        }
    }

    @Test
    fun `note 2 - SBI's ATM withdrawal, its failed alert and REVERSE ATM WDL net to zero`() {
        val replay = run(context, atmWithdrawal, atmFailed, atmReversal)
        val (withdrawal, failed, reversal) = replay.steps
        assertEquals(Kind.CASH_WITHDRAWAL, withdrawal.decision.kind)
        assertEquals(withdrawal.entryId, failed.duplicate?.originalId, "One debit: the same ATM transaction number")
        assertEquals(Kind.REFUND, reversal.decision.kind)
        assertEquals(AccountMatch.Found(SBI_SAVINGS), reversal.match)
        val pair = assertNotNull(reversal.pair)
        assertEquals(PairType.ATM_REVERSAL, pair.type)
        assertEquals(withdrawal.entryId, pair.match.id)
        assertEquals(reversal.entryId, replay.entry(withdrawal.entryId).linkedId)
        assertNetsToZero(replay)
    }

    @Test
    fun `note 2 - when the failed alert comes first it is the debit that stays, and the sum is still zero`() {
        val replay = run(context, atmFailed.copyAt("10:04"), atmWithdrawal, atmReversal)
        val (failed, withdrawal, reversal) = replay.steps
        assertEquals(Kind.CASH_WITHDRAWAL, failed.decision.kind)
        assertFalse(failed.decision.sure)
        assertEquals(failed.entryId, withdrawal.duplicate?.originalId)
        assertEquals(failed.entryId, reversal.pair?.match?.id)
        assertNetsToZero(replay)
    }

    /** The same message, arriving at [time] on the same day. */
    private fun Message.copyAt(time: String) = Message(sender, body, at(time, receivedAt.atZone(IST).toLocalDate()))

    // Note 3.

    private val sweepDay = LocalDate.of(2026, 11, 18)

    @Test
    fun `note 3 - slice's refund sweep is a card refund and a self-transfer with a derived card leg, never income`() {
        val replay = run(
            context,
            sms("JD-SLCBNK-S", "Refund of Rs. 1,200 from Urban Threads has been successfully processed to your credit card xxxx4417 - slice", "16:05", sweepDay),
            sms(
                "AX-SLCBNK-S",
                "Rs. 1,200 received in savings a/c xx3321 on 18-Nov-26 from credit card ending xx4417 " +
                    "(Txn Ref: 3f2a9c4e-7b1d-4e8a-9c2f-5d6e7f8a9b0c) - slice",
                "16:07",
                sweepDay,
            ),
        )
        val (refund, sweep) = replay.steps
        assertEquals(AccountMatch.Found(SLICE_CARD), refund.match)
        assertEquals(Kind.REFUND, refund.decision.kind)

        assertEquals(AccountMatch.Found(SLICE_SAVINGS), sweep.match)
        assertEquals(KindRule.OWN_ACCOUNT, sweep.decision.rule)
        assertEquals(SLICE_CARD, sweep.decision.ownAccount)
        assertNull(sweep.duplicate, "Not a duplicate of the refund: one has a reference and the other none")
        assertNull(sweep.pair)
        val leg = assertNotNull(sweep.derived)

        val savings = replay.entry(sweep.entryId)
        val card = replay.entry(leg.cardDebit.id)
        assertEquals(Kind.SELF_TRANSFER, savings.kind)
        assertEquals(card.id, savings.linkedId)
        assertEquals(savings.id, card.linkedId)
        assertEquals(SLICE_CARD.id, card.accountId)
        assertTrue(card.derived)
        assertEquals(savings.rawSmsId, card.rawSmsId)
        assertEquals(120_000L, card.amountPaise)

        assertTrue(replay.entries.none { it.kind == Kind.INCOME })
        assertEquals(-120_000L, spendline(YearMonth.from(sweepDay), replay.entries).totalPaise, "Only the refund changes spending")
    }

    @Test
    fun `note 3 - a payment to slice itself goes to review until the card's repayment pairs with it`() {
        val replay = run(
            context,
            sms(
                "VM-SBIUPI-S",
                "Dear UPI user A/C X3456 debited by 2500.0 on date 21Nov26 trf to slice Refno 604512398765. If not u? call 1800000000. -SBI",
                "10:00",
            ),
            sms(
                "AX-SLCBNK-S",
                "Repayment of Rs.2,500 received for the slice credit card. The amount has been credited to your card account - slice",
                "10:02",
            ),
        )
        val (payment, repayment) = replay.steps
        assertEquals(Kind.CARD_PAYMENT, payment.decision.kind)
        assertEquals(KindRule.CARD_BILL_PAYEE, payment.decision.rule)
        assertFalse(payment.decision.sure, "Goes to the review inbox")
        assertTrue(payment.decision.needsPair)

        assertEquals(AccountMatch.Found(SLICE_CARD), repayment.match)
        assertEquals(Kind.CARD_PAYMENT, repayment.decision.kind)
        val pair = assertNotNull(repayment.pair)
        assertEquals(PairType.CARD_BILL, pair.type)
        assertEquals(PairStrength.STRONG, pair.strength)
        assertEquals(payment.entryId, pair.match.id)
        assertEquals(0L, spendline(YearMonth.from(TEST_DAY), replay.entries).totalPaise)
        assertTrue(replay.rows.all { it.kindSure }, "The pair makes the payment's kind sure")
        assertTrue(replay.rows.none { it.needsReview }, "So neither row waits for review")
    }

    @Test
    fun `a failed slice repayment's money back on the 8th day, later in the day than the payment, pairs with it and counts nothing`() {
        val replay = run(
            context,
            sms(
                "VM-SBIUPI-S",
                "Dear UPI user A/C X3456 debited by 2450.75 on date 21Nov26 trf to slice Refno 604512398765. If not u? call 1800000000. -SBI",
                "10:00",
            ),
            sms(
                "AX-SLCBNK-S",
                "Your repayment of Rs.2,450.75 has failed. Any amount deducted would be credited back in 5-7 days to your original source account. Please try again - slice",
                "10:01",
            ),
            sms(
                "VM-SBIUPI-S",
                "Dear SBI UPI User, ur A/c X3456 credited with Rs2450.75 on 29Nov26 against reversal of txn (Ref no 604512398765)",
                "14:00",
                TEST_DAY.plusDays(8),
            ),
        )
        val (payment, moneyBack) = replay.steps
        assertEquals(Kind.CARD_PAYMENT, payment.decision.kind)
        assertEquals(Kind.REFUND, moneyBack.decision.kind)
        val pair = assertNotNull(moneyBack.pair, "The payment, 8 days and 4 hours earlier, is still among the rows looked at")
        assertEquals(PairType.REVERSAL, pair.type)
        assertEquals(payment.entryId, pair.match.id)
        assertEquals(0L, spendline(YearMonth.from(TEST_DAY), replay.entries).totalPaise)
    }

    // Note 4.

    private val octFifth = LocalDate.of(2026, 10, 5)

    private fun jupiterBill(rupees: String, day: LocalDate) = sms(
        "VM-JTEDGE-S",
        "Your Edge CSB Bank RuPay Credit Card bill for Rs.$rupees has been generated. Tap here to track your spends and " +
            "pay instantly: short.example/Ab1Cd2 Thanks for using the Jupiter app.",
        "10:00",
        day,
    )

    private val jupiterMonth = arrayOf(
        jupiterBill("1,000.00", octFifth),
        sms(
            "VM-JTEDGE-S",
            "Rs.249.00 debited to your Edge CSB Bank RuPay Credit Card ending 9876 on 10/12/26, 7:42 PM - " +
                "(UPI Ref no.604512398765). To dispute, call 1800000000. Thanks for using the Jupiter App.",
            "19:43",
            LocalDate.of(2026, 10, 12),
        ),
        // A ₹250 charge whose only SMS is its OTP, which is never stored.
        sms(
            "VM-JTEDGE-S",
            "482913 is the OTP for txn of INR 250.00 on your Edge CSB Bank RuPay Credit Card ending 9876 done on NIMBUS CLOUD. " +
                "If not done by you, please call 1800000000. Thanks for using the Jupiter app.",
            "13:00",
            LocalDate.of(2026, 10, 15),
        ),
        sms(
            "VM-JTEDGE-S",
            "Rs.640.75 debited to your Edge CSB Bank RuPay Credit Card ending 9876 on 10/20/26, 1:15 PM - " +
                "(UPI Ref no.604512398766). To dispute, call 1800000000. Thanks for using the Jupiter App.",
            "13:16",
            LocalDate.of(2026, 10, 20),
        ),
    )

    @Test
    fun `note 4 - a Jupiter bill higher than the card's tracked spends raises a gap for review`() {
        assertEquals(SmsOutcome.Otp, outcomeOf(jupiterMonth[2]))
        val replay = run(context, *jupiterMonth, jupiterBill("1,139.75", LocalDate.of(2026, 11, 5)))
        assertEquals(2, replay.steps.size, "The OTP is not a ledger row")
        val (first, second) = replay.bills
        assertEquals(LedgerReplay.BillStatus.FIRST, first.status)
        assertEquals(EDGE_CARD.id, first.cardId)
        assertEquals(LedgerReplay.BillStatus.CHECKED, second.status)
        val gap = assertNotNull(second.gap)
        assertEquals(88_975L, gap.trackedPaise)
        assertEquals(25_000L, gap.gapPaise)
        assertEquals(octFifth, gap.from)
        assertEquals(LocalDate.of(2026, 11, 5), gap.to)
        assertTrue(replay.entries.none { it.amountPaise == 25_000L }, "A gap never becomes a transaction")
    }

    @Test
    fun `note 4 - a Jupiter bill that matches the tracked spends raises nothing`() {
        val replay = run(context, *jupiterMonth, jupiterBill("889.75", LocalDate.of(2026, 11, 5)))
        val checked = replay.bills.last()
        assertEquals(LedgerReplay.BillStatus.CHECKED, checked.status)
        assertNull(checked.gap)
    }

    @Test
    fun `note 4 - a spend later on a bill's day belongs to the next bill`() {
        val replay = run(
            context,
            jupiterBill("1,000.00", octFifth),
            sms(
                "VM-JTEDGE-S",
                "Rs.249.00 debited to your Edge CSB Bank RuPay Credit Card ending 9876 on 10/05/26, 7:42 PM - " +
                    "(UPI Ref no.604512398765). To dispute, call 1800000000. Thanks for using the Jupiter App.",
                "19:43",
                octFifth,
            ),
            jupiterBill("249.00", LocalDate.of(2026, 11, 5)),
        )
        val checked = replay.bills.last()
        assertEquals(LedgerReplay.BillStatus.CHECKED, checked.status)
        assertNull(checked.gap, "The 5 Oct bill was made before the spend, so the 5 Nov bill holds it")
    }

    // Note 5.

    @Test
    fun `note 5 - money from the old Federal account to your SBI UPI ID is a self-transfer with no pair, never income`() {
        val mine = context.copy(selfNames = listOf("Rohan Mehra"), selfVpas = listOf("rohan.mehra@okexample", "rohan.fed@okexample"))
        val august = LocalDate.of(2026, 8, 18)
        val federal = sms(
            "VM-FEDBNK-S",
            "Rs 500.00 debited from your A/c using UPI on 18-08-2026 10:15:30 and VPA rohan.mehra@okexample credited " +
                "(UPI Ref No 604512398768)-Federal Bank",
            "10:16",
            august,
        )
        val federalOutcome = assertIs<SmsOutcome.Recognised>(outcomeOf(federal))
        assertEquals(BankMessage.Notice(NoticeType.UNTRACKED_ACCOUNT, amountPaise = 50_000), federalOutcome.message)

        val replay = run(
            mine,
            federal,
            sms("JD-SBIUPI-S", "Dear SBI User, your A/c X3456-credited by Rs.500 on 18Aug26 transfer from ROHAN MEHRA Ref No 604512398768 -SBI", "10:16", august),
            sms(
                "VM-SBIUPI-S",
                "Dear SBI UPI User, ur Collect Req of Rs300 to rohan.fed@okexample (Ref No 604512398775) has been approved by Payer on 21Aug26",
                "19:30",
                LocalDate.of(2026, 8, 21),
            ),
        )
        assertEquals(2, replay.steps.size, "The Federal notice is not a ledger row")
        for (step in replay.steps) {
            assertEquals(Kind.SELF_TRANSFER, step.decision.kind, step.decision.reason)
            assertTrue(step.decision.sure, step.decision.reason)
            assertEquals(KindRule.SELF_NAME, step.decision.rule)
            assertNull(step.pair, "There is no tracked other side")
            assertNull(replay.entry(step.entryId).linkedId)
        }
        assertTrue(replay.entries.none { it.kind == Kind.INCOME })
    }

    @Test
    fun `note 5 - your own name at the end of an SBI NEFT or IMPS narration is a self-transfer, never income`() {
        val mine = context.copy(selfNames = listOf("Rohan Mehra"))
        val replay = run(
            mine,
            sms(
                "JD-CBSSBI-S",
                "Your AC XXXXX123456 Credited INR 2,500.00 on 21/11/26 -NEFT*EXMP0004512*EXMPN26325123456*ROHAN MEHRA. Avl Bal INR 3,130.55.-SBI",
                "11:00",
            ),
            sms(
                "JD-CBSSBI-S",
                "Your AC XXXXX123456 Credited INR 1,200.00 on 21/11/26 -MMT/IMPS/604512398803/RENT/ROHAN MEHRA. Avl Bal INR 1,820.55.-SBI",
                "12:00",
            ),
        )
        assertEquals(2, replay.steps.size)
        for (step in replay.steps) {
            assertEquals(Kind.SELF_TRANSFER, step.decision.kind, step.decision.reason)
            assertTrue(step.decision.sure, step.decision.reason)
            assertEquals(KindRule.SELF_NAME, step.decision.rule)
        }
        assertTrue(replay.entries.none { it.kind == Kind.INCOME })
    }

    // Note 6.

    private val sliceCardAlert = sms(
        "VM-SLCEIT-S",
        "Your slice credit card transaction of Rs. 450 on STARLINE CINEMAS is successful. If not you, call 1800000000 - slice",
        "20:15",
    )

    @Test
    fun `note 6 - slice's card alert with no digits joins the single slice card`() {
        val step = run(context, sliceCardAlert).steps.single()
        assertNull(step.txn.accountDigits)
        assertEquals(AccountMatch.Found(SLICE_CARD), step.match)
        assertEquals(Kind.SPEND, step.decision.kind)
    }

    @Test
    fun `note 6 - with two slice cards the alert is ambiguous but the row is kept`() {
        val second = Account(9, "slice card two", Bank.SLICE, AccountType.CREDIT_CARD, "4001")
        val replay = run(context.copy(accounts = context.accounts + second), sliceCardAlert)
        val step = replay.steps.single()
        assertEquals(AccountMatch.Ambiguous(listOf(SLICE_CARD, second)), step.match)
        val row = replay.entry(step.entryId)
        assertNull(row.accountId)
        assertEquals(45_000L, row.amountPaise)
        assertEquals(Kind.SPEND, row.kind)
        assertFalse(row.excluded)
        assertEquals(45_000L, spendline(YearMonth.from(TEST_DAY), replay.entries).totalPaise)
    }

    @Test
    fun `note 6 - two equal slice card charges a few minutes apart both stay in the ledger, the second for review`() {
        val replay = run(context, sliceCardAlert, sliceCardAlert.copyAt("20:19"))
        val (first, second) = replay.steps
        val possible = assertNotNull(second.duplicate)
        assertEquals(first.entryId, possible.originalId)
        assertFalse(possible.sure)
        assertTrue(replay.entries.none { it.excluded })
        assertEquals(90_000L, spendline(YearMonth.from(TEST_DAY), replay.entries).totalPaise)
    }

    // Card bills and catch-up scans.

    private fun sliceBill(rupees: String, due: String, day: LocalDate) =
        sms("JD-SLCBNK-S", "Rs. $rupees is due on your slice credit card by $due. Pay now in the slice app - slice", "10:00", day)

    @Test
    fun `card bills - a new due date is a new bill however soon it comes, and the same due date a reminder however late`() {
        val replay = run(
            context,
            sliceBill("3,210", "5th Dec 2026", LocalDate.of(2026, 12, 3)),
            sliceBill("12,345", "5th Jan 2027", LocalDate.of(2026, 12, 21)),
            sliceBill("12,345", "5th Jan 2027", LocalDate.of(2027, 1, 3)),
        )
        assertTrue(replay.bills.all { it.cardId == SLICE_CARD.id })
        assertEquals(
            listOf(LedgerReplay.BillStatus.FIRST, LedgerReplay.BillStatus.CHECKED, LedgerReplay.BillStatus.REMINDER),
            replay.bills.map { it.status },
        )
    }

    @Test
    fun `card bills - with no due date, a bill within 20 days of the previous one is its reminder`() {
        val replay = run(
            context,
            jupiterBill("1,000.00", octFifth),
            jupiterBill("1,000.00", LocalDate.of(2026, 10, 24)),
            jupiterBill("889.75", LocalDate.of(2026, 11, 5)),
        )
        assertEquals(
            listOf(LedgerReplay.BillStatus.FIRST, LedgerReplay.BillStatus.REMINDER, LedgerReplay.BillStatus.CHECKED),
            replay.bills.map { it.status },
        )
    }

    @Test
    fun `a catch-up scan that adds an older message after newer ones hides none of them`() {
        val mangoMart = sms(
            "AX-ICICIT-S",
            "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; MANGO MART credited. UPI:604512398765. " +
                "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000.",
            "10:00",
        )
        val catchUp = sms(
            "AX-ICICIT-S",
            "ICICI Bank Acct XX512 debited for Rs 75.00 on 01-Nov-26; MEERA NAIR credited. UPI:604512398701. " +
                "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000.",
            "09:00",
            LocalDate.of(2026, 11, 1),
        )
        val replay = run(context, mangoMart, catchUp, mangoMart.copyAt("10:05"))
        val (first, _, again) = replay.steps
        assertEquals(first.entryId, again.duplicate?.originalId, "The same alert again, with the same reference")
        assertTrue(replay.entry(again.entryId).excluded)
        assertEquals(1, replay.entries.count { !it.excluded && it.amountPaise == 124_000L })
    }
}
