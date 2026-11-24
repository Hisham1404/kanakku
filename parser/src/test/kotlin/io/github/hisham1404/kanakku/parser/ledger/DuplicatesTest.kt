package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Sms
import io.github.hisham1404.kanakku.parser.SmsOutcome
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.ICICI_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.ICICI_SAVINGS
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SBI_SAVINGS
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SLICE_CARD
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Part 6: the same money reported twice. */
class DuplicatesTest {

    /** A slice card alert read by the real parser, on the single slice card. */
    private fun sliceCardAlert(id: Long, body: String, time: String, sender: String = "VM-SLCEIT-S"): LedgerEntry {
        val outcome = assertIs<SmsOutcome.Recognised>(SmsParser().parse(Sms(sender, body, at(time))))
        val txn = assertIs<BankMessage.Transaction>(outcome.message).txn
        return LedgerEntry.fromParsed(id, 1000 + id, outcome.bank, txn, at(time), SLICE_CARD, Kind.SPEND)
    }

    // The same reference.

    @Test
    fun `note 1 - the collect alert with no digits and the credit alert with digits are one credit`() {
        val collect = entry(
            1, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, amountPaise = 30_000,
            reference = "604512398775", counterparty = "kavya.reddy@okexample", accountDigits = null,
        )
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, amountPaise = 30_000, receivedAt = at("10:01"), reference = "604512398775")
        val duplicate = findDuplicate(credit, listOf(collect))
        assertEquals(1L, duplicate?.originalId)
        assertEquals("The same reference, amount and day as an earlier alert", duplicate?.reason)
    }

    @Test
    fun `note 1 - a row with no account still finds its duplicate by reference`() {
        // With two SBI accounts the collect alert matches neither, but it is the same money.
        val collect = entry(
            1, null, Direction.CREDIT, Kind.INCOME, amountPaise = 30_000, bank = Bank.SBI,
            reference = "604512398775", counterparty = "kavya.reddy@okexample",
        )
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, amountPaise = 30_000, receivedAt = at("10:01"), reference = "604512398775")
        assertEquals(1L, findDuplicate(credit, listOf(collect))?.originalId)
    }

    @Test
    fun `note 2 - the failed ATM alert with the same transaction number is the same debit`() {
        val withdrawal = entry(
            1, SBI_SAVINGS, Direction.DEBIT, Kind.CASH_WITHDRAWAL,
            channel = Channel.ATM, reference = "2345", hints = setOf(TxnHint.ATM_WITHDRAWAL),
        )
        // Hours later, and with the digits written another way: neither matters with a shared reference.
        val failed = entry(
            2, SBI_SAVINGS, Direction.DEBIT, Kind.CASH_WITHDRAWAL,
            receivedAt = at("13:30"), channel = Channel.ATM, reference = "2345", accountDigits = "123456",
        )
        assertEquals(1L, findDuplicate(failed, listOf(withdrawal))?.originalId)
    }

    @Test
    fun `the same reference on another day is not a duplicate`() {
        val a = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("23:58"), reference = "604512398765")
        val b = entry(2, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("00:03", TEST_DAY.plusDays(1)), reference = "604512398765")
        assertNull(findDuplicate(b, listOf(a)))
    }

    @Test
    fun `different references are two payments`() {
        val a = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, reference = "604512398765")
        val b = entry(2, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:01"), reference = "604512398766")
        assertNull(findDuplicate(b, listOf(a)))
    }

    @Test
    fun `a reference on only one of them is not enough to call them one payment`() {
        val a = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, reference = "604512398765", counterparty = "RIVERSIDE CAFE")
        val b = entry(2, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:01"), counterparty = "RIVERSIDE CAFE")
        assertNull(findDuplicate(b, listOf(a)))
        assertNull(findDuplicate(a.copy(receivedAt = at("10:02")), listOf(b)))
    }

    @Test
    fun `references compare ignoring case`() {
        val a = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, reference = "N326260451239876")
        val b = entry(2, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:01"), reference = "n326260451239876")
        assertEquals(1L, findDuplicate(b, listOf(a))?.originalId)
    }

    // No reference on either.

    @Test
    fun `no references - the same account and payee, ignoring case and spaces, within 10 minutes may be one payment`() {
        val a = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, counterparty = "Riverside Cafe")
        val b = entry(2, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:10"), counterparty = "RIVERSIDE  CAFE")
        val c = entry(3, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:04"), counterparty = "RiversideCafe")
        val duplicate = findDuplicate(b, listOf(a))
        assertEquals(1L, duplicate?.originalId)
        // No balance or limit shows they are one payment, so the review inbox asks.
        assertEquals(false, duplicate?.sure)
        assertEquals(
            "The same account, amount and payee as an alert a few minutes earlier, but two equal payments would look the same, so check it",
            duplicate?.reason,
        )
        assertEquals(1L, findDuplicate(c, listOf(a))?.originalId)
    }

    @Test
    fun `no references - two equal slice card charges with nothing to tell them apart go to review`() {
        // slice's card alert prints no reference, digits, balance or limit, so two tickets bought
        // four minutes apart look the same as one alert sent twice.
        val body = "Your slice credit card transaction of Rs. 450 on STARLINE CINEMAS is successful. If not you, call 1800000000 - slice"
        val first = sliceCardAlert(1, body, "20:15")
        val second = sliceCardAlert(2, body, "20:19")
        val duplicate = assertNotNull(findDuplicate(second, listOf(first)))
        assertEquals(1L, duplicate.originalId)
        assertFalse(duplicate.sure, "The second ticket stays in the ledger until you answer the review")
        // The same SMS stored twice arrives at the same moment, so it is surely one payment.
        assertTrue(assertNotNull(findDuplicate(first.copy(id = 3), listOf(first))).sure)
    }

    @Test
    fun `no references - two foreign-currency charges are never one payment, since neither has its rupee amount yet`() {
        val small = sliceCardAlert(
            1, "Your slice credit card transaction of Rs. USD 9.99 on NIMBUS CLOUD is successful. If not you, call 1800000000 - slice",
            "20:00", sender = "AX-SLCBNK-S",
        )
        val large = sliceCardAlert(
            2, "Your slice credit card transaction of Rs. USD 20.00 on NIMBUS CLOUD is successful. If not you, call 1800000000 - slice",
            "20:05", sender = "AX-SLCBNK-S",
        )
        assertEquals(0L, small.amountPaise, "Both wait for the statement to give their rupee amounts")
        assertEquals(0L, large.amountPaise)
        assertTrue(TxnHint.INR_AMOUNT_MISSING in small.hints)
        assertNull(findDuplicate(large, listOf(small)))
    }

    @Test
    fun `no references - one payee missing still counts`() {
        val a = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, counterparty = "MANGO MART")
        val b = entry(2, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:05"), counterparty = null)
        assertEquals(1L, findDuplicate(b, listOf(a))?.originalId)
    }

    @Test
    fun `no references - different payees are two payments`() {
        val a = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, counterparty = "MANGO MART")
        val b = entry(2, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:05"), counterparty = "RIVERSIDE CAFE")
        assertNull(findDuplicate(b, listOf(a)))
    }

    @Test
    fun `no references - two equal card charges with different limits left are two payments`() {
        // ICICI's card alert has no reference, so only the limit left after each charge tells two charges apart.
        val parser = SmsParser()
        fun charge(id: Long, limit: String, time: String): LedgerEntry {
            val body = "INR 450.00 spent using ICICI Bank Card XX4001 on 21-Nov-26 on STARLINE CINEMAS. Avl Limit: INR $limit. If not you, call 1800000000"
            val outcome = assertIs<SmsOutcome.Recognised>(parser.parse(Sms("JX-ICICIT-S", body, at(time))))
            val txn = assertIs<BankMessage.Transaction>(outcome.message).txn
            return LedgerEntry.fromParsed(id, 1000 + id, outcome.bank, txn, at(time), ICICI_CARD, Kind.SPEND)
        }
        val first = charge(1, "54,320.00", "21:02")
        assertEquals(5_432_000L, first.availableLimitPaise)
        assertNull(findDuplicate(charge(2, "53,870.00", "21:06"), listOf(first)))
        // The same alert again prints the same limit, and is surely one payment.
        val again = assertNotNull(findDuplicate(charge(3, "54,320.00", "21:03"), listOf(first)))
        assertEquals(1L, again.originalId)
        assertTrue(again.sure)
    }

    @Test
    fun `no references - different balances left are two payments, and one missing proves nothing`() {
        val a = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, counterparty = "MANGO MART", balancePaise = 812_055)
        val b = entry(2, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:05"), counterparty = "MANGO MART", balancePaise = 762_055)
        assertNull(findDuplicate(b, listOf(a)))
        assertEquals(1L, findDuplicate(b.copy(balancePaise = null), listOf(a))?.originalId)
    }

    @Test
    fun `no references - more than 10 minutes apart are two payments`() {
        val a = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, counterparty = "MANGO MART")
        val b = entry(2, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:11"), counterparty = "MANGO MART")
        assertNull(findDuplicate(b, listOf(a)))
    }

    @Test
    fun `no references - two accounts at one bank are two payments`() {
        val joint = Account(8, "ICICI joint", Bank.ICICI, AccountType.BANK_ACCOUNT, "778")
        val a = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, counterparty = "MANGO MART")
        val b = entry(2, joint, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:01"), counterparty = "MANGO MART")
        assertNull(findDuplicate(b, listOf(a)))
    }

    @Test
    fun `no references - with no account matched, the printed digits decide`() {
        val a = entry(1, null, Direction.DEBIT, Kind.SPEND, bank = Bank.ICICI, accountDigits = "4512", counterparty = "MANGO MART")
        val b = entry(2, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:01"), counterparty = "MANGO MART")
        assertEquals(1L, findDuplicate(b, listOf(a))?.originalId)
        val other = entry(3, null, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:02"), bank = Bank.ICICI, accountDigits = "778", counterparty = "MANGO MART")
        assertNull(findDuplicate(other, listOf(b)))
    }

    // What must always match.

    @Test
    fun `bank, direction and amount must match`() {
        val a = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, reference = "604512398765")
        val otherBank = entry(2, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:01"), reference = "604512398765")
        val otherWay = entry(3, SBI_SAVINGS, Direction.CREDIT, Kind.REFUND, receivedAt = at("10:01"), reference = "604512398765")
        val otherAmount = entry(4, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, amountPaise = 50_001, receivedAt = at("10:01"), reference = "604512398765")
        assertNull(findDuplicate(otherBank, listOf(a)))
        assertNull(findDuplicate(otherWay, listOf(a)))
        assertNull(findDuplicate(otherAmount, listOf(a)))
    }

    @Test
    fun `the earliest original wins`() {
        val first = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, reference = "604512398765")
        val second = entry(2, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:02"), reference = "604512398765")
        val third = entry(3, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:05"), reference = "604512398765")
        assertEquals(1L, findDuplicate(third, listOf(first, second))?.originalId)
        assertEquals(1L, findDuplicate(third, listOf(second, first))?.originalId)
    }

    @Test
    fun `only an earlier row can be the original`() {
        val first = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, reference = "604512398765")
        val later = entry(2, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:02"), reference = "604512398765")
        assertNull(findDuplicate(first, listOf(later)))
    }

    @Test
    fun `the same SMS stored twice is a duplicate of the first copy`() {
        val first = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, counterparty = "MANGO MART")
        val copy = first.copy(id = 2)
        assertEquals(1L, findDuplicate(copy, listOf(first))?.originalId)
        assertEquals(true, findDuplicate(copy, listOf(first))?.sure)
        assertNull(findDuplicate(first, listOf(copy)))
    }

    @Test
    fun `a sure original wins over an earlier one that only might be the same payment`() {
        // Two ₹450 tickets four minutes apart, and the second ticket's alert stored twice.
        val first = entry(1, SLICE_CARD, Direction.DEBIT, Kind.SPEND, amountPaise = 45_000, receivedAt = at("20:15"), counterparty = "STARLINE CINEMAS")
        val second = first.copy(id = 2, receivedAt = at("20:19"))
        val copy = second.copy(id = 3)
        val duplicate = assertNotNull(findDuplicate(copy, listOf(first, second)))
        assertEquals(2L, duplicate.originalId)
        assertTrue(duplicate.sure)
    }

    @Test
    fun `a derived row is never a duplicate`() {
        val swept = entry(1, SLICE_CARD, Direction.DEBIT, Kind.SPEND, reference = "3f2a9c4e-7b1d-4e8a-9c2f-5d6e7f8a9b0c")
        val derived = entry(
            2, SLICE_CARD, Direction.DEBIT, Kind.SELF_TRANSFER,
            receivedAt = at("10:01"), reference = "3f2a9c4e-7b1d-4e8a-9c2f-5d6e7f8a9b0c", derived = true,
        )
        assertNull(findDuplicate(derived, listOf(swept)))
    }

    // An older alert that joins the ledger after the newer one (decision 2).

    @Test
    fun `an older alert stored late repeats the newer row that already counts`() {
        val newer = entry(1, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("19:31"), reference = "604512398775")
        val older = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("19:30"), reference = "604512398775")
        assertNull(findDuplicate(older, listOf(newer)), "findDuplicate looks only back")
        assertEquals(DuplicateMatch(1, "The same reference, amount and day as a later alert"), findLaterDuplicate(older, listOf(newer)))
        assertNull(findLaterDuplicate(newer, listOf(older)), "Only a later row can be the original here")
        assertNull(findLaterDuplicate(older, listOf(newer.copy(excluded = true))), "A row set aside counts nowhere, so it is no original")
        assertNull(findLaterDuplicate(older, listOf(newer.copy(derived = true))))
        assertNull(findLaterDuplicate(older.copy(derived = true), listOf(newer)))
    }

    @Test
    fun `an older alert stored late follows the rules findDuplicate follows`() {
        // Two ₹450 tickets four minutes apart, the later one stored first, and its alert stored twice.
        val later = entry(1, SLICE_CARD, Direction.DEBIT, Kind.SPEND, amountPaise = 45_000, receivedAt = at("20:19"), counterparty = "STARLINE CINEMAS")
        val laterCopy = later.copy(id = 2)
        val earlier = later.copy(id = 3, receivedAt = at("20:15"))
        val possible = assertNotNull(findLaterDuplicate(earlier, listOf(later)))
        assertEquals(1L, possible.originalId)
        assertFalse(possible.sure, "Two equal tickets look the same, so the review inbox asks")
        assertEquals(
            "The same account, amount and payee as an alert a few minutes later, but two equal payments would look the same, so check it",
            possible.reason,
        )
        // The same SMS stored twice: the copy with the smaller id is the one that came first.
        val copy = assertNotNull(findLaterDuplicate(later, listOf(laterCopy)))
        assertEquals(2L, copy.originalId)
        assertTrue(copy.sure)
        assertEquals("The same account, amount and payee as an alert a few minutes later", copy.reason)
        // More than 10 minutes apart are two payments, whichever came in first.
        assertNull(findLaterDuplicate(earlier.copy(receivedAt = at("20:05")), listOf(later)))
    }

    // What the duplicate adds to the original.

    @Test
    fun `note 1 - the original takes the payee and UPI ID it lacks from its duplicate`() {
        val credit = txn(direction = Direction.CREDIT, digits = "3456", reference = "604512398775")
        val collect = txn(direction = Direction.CREDIT, counterparty = "rohan.fed@okexample", vpa = "rohan.fed@okexample", reference = "604512398775")
        val filled = assertNotNull(fillFromDuplicate(credit, collect))
        assertEquals("rohan.fed@okexample", filled.counterparty)
        assertEquals("rohan.fed@okexample", filled.vpa)
        assertEquals("3456", filled.accountDigits, "Everything else stays the original's")
    }

    @Test
    fun `note 1 - the original takes the account digits it lacks from its duplicate`() {
        // SBI's collect alert names no account, and its credit alert does.
        val collect = txn(direction = Direction.CREDIT, counterparty = "kavya.reddy@okexample", vpa = "kavya.reddy@okexample", reference = "604512398775")
        val credit = txn(direction = Direction.CREDIT, digits = "3456", reference = "604512398775")
        val filled = assertNotNull(fillFromDuplicate(collect, credit))
        assertEquals("3456", filled.accountDigits)
        assertEquals("kavya.reddy@okexample", filled.counterparty, "Everything else stays the original's")
        assertEquals("kavya.reddy@okexample", filled.vpa)
    }

    @Test
    fun `the original keeps what it has, and a duplicate with nothing new adds nothing`() {
        val named = txn(direction = Direction.CREDIT, counterparty = "KAVYA REDDY")
        val withUpiId = txn(direction = Direction.CREDIT, counterparty = "kavya.reddy@okexample", vpa = "kavya.reddy@okexample")
        val filled = assertNotNull(fillFromDuplicate(named, withUpiId))
        assertEquals("KAVYA REDDY", filled.counterparty)
        assertEquals("kavya.reddy@okexample", filled.vpa)
        assertNull(fillFromDuplicate(withUpiId, named))
        assertNull(fillFromDuplicate(named, txn(direction = Direction.CREDIT)))
    }

    @Test
    fun `an account number taken from the duplicate keeps its hint`() {
        val nameless = txn(direction = Direction.CREDIT, channel = Channel.OTHER)
        val fromCard = txn(direction = Direction.CREDIT, channel = Channel.OTHER, counterparty = "xx4417", hints = setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT))
        assertEquals(setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT), fillFromDuplicate(nameless, fromCard)?.hints)
    }
}
