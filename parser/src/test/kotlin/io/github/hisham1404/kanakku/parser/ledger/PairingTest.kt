package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.ICICI_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.ICICI_SAVINGS
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SBI_SAVINGS
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SLICE_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SLICE_SAVINGS
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Part 5: finding the other side of a transfer, a card bill payment, an ATM reversal or a failed payment's money back. */
class PairingTest {
    private val context = LedgerContext(
        accounts = TestAccounts.ALL,
        selfNames = listOf("Rohan Mehra"),
        selfVpas = listOf("rohan.mehra@okexample"),
    )

    private fun pair(entry: LedgerEntry, vararg candidates: LedgerEntry) = findPair(entry, candidates.toList(), context)

    private fun assertPair(expected: LedgerEntry, type: PairType, strength: PairStrength, actual: EntryPair?) {
        val found = assertNotNull(actual, "Expected a pair")
        assertEquals(expected.id, found.match.id, found.reason)
        assertEquals(type, found.type, found.reason)
        assertEquals(strength, found.strength, found.reason)
    }

    // Strong: the same reference.

    @Test
    fun `the same reference on both sides is a strong transfer, even hours apart`() {
        val debit = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, reference = "604512398765", counterparty = "NIMBUS")
        val credit = entry(2, ICICI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("13:00"), reference = "604512398765")
        val found = pair(credit, debit)
        assertPair(debit, PairType.TRANSFER, PairStrength.STRONG, found)
        assertEquals(credit, found!!.entry)
        assertEquals(Kind.SELF_TRANSFER, found.kind)
    }

    @Test
    fun `linking gives both rows the pair's kind and each other's id`() {
        val debit = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, reference = "604512398765")
        val credit = entry(2, ICICI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:05"), reference = "604512398765")
        val (mine, theirs) = pair(credit, debit)!!.linked()
        assertEquals(1L, mine.linkedId)
        assertEquals(2L, theirs.linkedId)
        assertEquals(Kind.SELF_TRANSFER, mine.kind)
        assertEquals(Kind.SELF_TRANSFER, theirs.kind)
    }

    @Test
    fun `the same reference from a bank account to a card is a strong card bill`() {
        val debit = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, reference = "AB12CD34")
        // Rule i only assumed this card credit was a refund; the shared reference shows it paid the bill.
        val credit = entry(2, ICICI_CARD, Direction.CREDIT, Kind.REFUND, receivedAt = at("10:05"), channel = Channel.OTHER, reference = "ab12cd34")
        val found = pair(credit, debit)
        assertPair(debit, PairType.CARD_BILL, PairStrength.STRONG, found)
        val (mine, theirs) = found!!.linked()
        assertEquals(Kind.CARD_PAYMENT, mine.kind)
        assertEquals(Kind.CARD_PAYMENT, theirs.kind)
        assertEquals(debit.id, mine.linkedId)
        assertEquals(credit.id, theirs.linkedId)
    }

    @Test
    fun `a real refund on a card never pairs with a bank debit`() {
        val debit = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.CARD_PAYMENT, counterparty = "CRED")
        val refund = entry(2, ICICI_CARD, Direction.CREDIT, Kind.REFUND, receivedAt = at("10:05"), channel = Channel.CARD, hints = setOf(TxnHint.REFUND))
        assertNull(pair(refund, debit))
    }

    // Card bill.

    @Test
    fun `card bill - a card payment debit and the card's credit within 3 days are a strong pair`() {
        val debit = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.CARD_PAYMENT, counterparty = "CRED")
        val credit = entry(
            2, ICICI_CARD, Direction.CREDIT, Kind.CARD_PAYMENT,
            receivedAt = at("09:00", TEST_DAY.plusDays(2)), channel = Channel.OTHER, hints = setOf(TxnHint.CARD_BILL_PAYMENT),
        )
        assertPair(debit, PairType.CARD_BILL, PairStrength.STRONG, pair(credit, debit))
        assertEquals(Kind.CARD_PAYMENT, pair(credit, debit)!!.kind)
    }

    @Test
    fun `card bill - a debit that does not name a card is only a weak pair`() {
        val debit = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, counterparty = "NIMBUS PAY")
        val credit = entry(
            2, ICICI_CARD, Direction.CREDIT, Kind.CARD_PAYMENT,
            receivedAt = at("10:30"), channel = Channel.OTHER, hints = setOf(TxnHint.CARD_BILL_PAYMENT),
        )
        assertPair(debit, PairType.CARD_BILL, PairStrength.WEAK, pair(credit, debit))
    }

    @Test
    fun `card bill - a debit that names the card by its digits is a strong pair`() {
        val debit = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, counterparty = "XX4001", hints = setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT))
        val credit = entry(
            2, ICICI_CARD, Direction.CREDIT, Kind.CARD_PAYMENT,
            receivedAt = at("10:30"), channel = Channel.OTHER, hints = setOf(TxnHint.CARD_BILL_PAYMENT),
        )
        assertPair(debit, PairType.CARD_BILL, PairStrength.STRONG, pair(credit, debit))
    }

    @Test
    fun `card bill - more than 3 days apart is no pair`() {
        val debit = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.CARD_PAYMENT, counterparty = "CRED")
        val credit = entry(
            2, ICICI_CARD, Direction.CREDIT, Kind.CARD_PAYMENT,
            receivedAt = at("10:01", TEST_DAY.plusDays(3)), channel = Channel.OTHER, hints = setOf(TxnHint.CARD_BILL_PAYMENT),
        )
        assertNull(pair(credit, debit))
    }

    @Test
    fun `card bill - money from a card into a bank account pairs only by reference`() {
        val cardDebit = entry(1, ICICI_CARD, Direction.DEBIT, Kind.SPEND, counterparty = "NIMBUS")
        val bankCredit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:05"))
        assertNull(pair(bankCredit, cardDebit))
    }

    @Test
    fun `card bill - a debit that names one card's issuer never pairs with another issuer's card`() {
        // Rule h made this a card payment because the payee is slice.
        val toSlice = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.CARD_PAYMENT, amountPaise = 850_000, reference = "604512398765", counterparty = "slice")
        val iciciCredit = entry(
            2, ICICI_CARD, Direction.CREDIT, Kind.CARD_PAYMENT, amountPaise = 850_000,
            receivedAt = at("10:05"), channel = Channel.OTHER, hints = setOf(TxnHint.CARD_BILL_PAYMENT),
        )
        assertNull(pair(iciciCredit, toSlice))
        val sliceCredit = entry(
            3, SLICE_CARD, Direction.CREDIT, Kind.CARD_PAYMENT, amountPaise = 850_000,
            receivedAt = at("10:06"), channel = Channel.OTHER, hints = setOf(TxnHint.CARD_BILL_PAYMENT),
        )
        assertPair(toSlice, PairType.CARD_BILL, PairStrength.STRONG, pair(sliceCredit, toSlice))
    }

    @Test
    fun `card bill - a debit that names a card by its digits is never a strong pair with a card saved without digits`() {
        val sliceNoDigits = Account(5, "slice card", Bank.SLICE, AccountType.CREDIT_CARD)
        val noSliceDigits = context.copy(accounts = TestAccounts.ALL - SLICE_CARD + sliceNoDigits)
        // Rule g made this a card payment to the ICICI card ending 4001.
        val toIciciCard = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.CARD_PAYMENT, counterparty = "XXX001", hints = setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT))
        val sliceRepayment = entry(
            2, sliceNoDigits, Direction.CREDIT, Kind.CARD_PAYMENT,
            receivedAt = at("11:20"), channel = Channel.OTHER, hints = setOf(TxnHint.CARD_BILL_PAYMENT),
        )
        assertNull(findPair(sliceRepayment, listOf(toIciciCard), noSliceDigits), "The digits are another card's")
        val iciciCredit = entry(
            3, ICICI_CARD, Direction.CREDIT, Kind.CARD_PAYMENT,
            receivedAt = at("11:30"), channel = Channel.OTHER, hints = setOf(TxnHint.CARD_BILL_PAYMENT),
        )
        assertPair(toIciciCard, PairType.CARD_BILL, PairStrength.STRONG, findPair(iciciCredit, listOf(toIciciCard), noSliceDigits))
        // Digits that are none of your accounts' may be the card saved without them: only a weak pair.
        val toUnknown = toIciciCard.copy(counterparty = "XXX999")
        assertPair(toUnknown, PairType.CARD_BILL, PairStrength.WEAK, findPair(sliceRepayment, listOf(toUnknown), noSliceDigits))
    }

    // Transfer between two bank accounts.

    @Test
    fun `transfer - your name on both sides, within 2 hours, is a strong pair`() {
        val debit = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER, counterparty = "ROHAN MEHRA")
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.SELF_TRANSFER, receivedAt = at("11:45"), counterparty = "ROHAN MEHRA")
        assertPair(debit, PairType.TRANSFER, PairStrength.STRONG, pair(credit, debit))
    }

    @Test
    fun `transfer - a side that is already a self-transfer is not evidence on its own`() {
        // Rule f makes a credit from your own name a self-transfer, even from an account Kanakku
        // does not track, so neither that kind nor that name says where this debit went.
        val debit = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER)
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.SELF_TRANSFER, receivedAt = at("11:00"))
        assertNull(pair(credit, debit))
        assertPair(debit, PairType.TRANSFER, PairStrength.WEAK, pair(credit.copy(receivedAt = at("10:20")), debit))
        // The credit as rule f makes it, from your own name: only a weak pair, within 2 hours.
        val fromYou = credit.copy(counterparty = "ROHAN MEHRA")
        assertPair(debit, PairType.TRANSFER, PairStrength.WEAK, pair(fromYou, debit))
        assertNull(pair(fromYou.copy(receivedAt = at("12:01")), debit))
    }

    @Test
    fun `transfer - money from your own name and a payment that names no one are at most a weak pair`() {
        // An IMPS credit from your own name, which can come from the untracked Federal account, and
        // the next morning a bill paid through net banking. Linked, but only for review.
        val fromYou = entry(
            1, SBI_SAVINGS, Direction.CREDIT, Kind.SELF_TRANSFER, amountPaise = 200_000, receivedAt = at("14:05"),
            channel = Channel.IMPS, reference = "604512398776", counterparty = "ROHAN MEHRA",
        )
        val bill = entry(
            2, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, amountPaise = 200_000,
            receivedAt = at("09:10", TEST_DAY.plusDays(1)), channel = Channel.NETBANKING, counterparty = "BIL*INFT*AB12",
        )
        assertPair(fromYou, PairType.TRANSFER, PairStrength.WEAK, pair(bill, fromYou))
        assertPair(bill, PairType.TRANSFER, PairStrength.WEAK, pair(fromYou, bill))
    }

    @Test
    fun `transfer - your name with an initial is not evidence`() {
        // Rule f sends R MEHRA to review, as it could be a relative.
        val debit = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER, counterparty = "R MEHRA")
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("11:00"))
        assertNull(pair(credit, debit))
        assertPair(debit, PairType.TRANSFER, PairStrength.WEAK, pair(credit.copy(receivedAt = at("10:20")), debit))
    }

    @Test
    fun `transfer - the remark in an ICICI or SBI narration names no one, however many words it has`() {
        // ICICI's INF*INFT*<reference>*<remark>* carries only what the payer typed, such as Rent.
        val joint = Account(8, "ICICI joint", Bank.ICICI, AccountType.BANK_ACCOUNT, "778")
        val withJoint = context.copy(accounts = TestAccounts.ALL + joint)
        for (remark in listOf("Rent", "House Rent")) {
            val narration = "INF*INFT*604512398803*$remark*"
            val debit = entry(1, joint, Direction.DEBIT, Kind.SPEND, amountPaise = 1_200_000, channel = Channel.NETBANKING, counterparty = narration)
            val credit = entry(
                2, ICICI_SAVINGS, Direction.CREDIT, Kind.INCOME, amountPaise = 1_200_000, receivedAt = at("10:01"),
                channel = Channel.NETBANKING, counterparty = narration,
            )
            assertPair(debit, PairType.TRANSFER, PairStrength.WEAK, findPair(credit, listOf(debit), withJoint))
        }
        // SBI's MMT/IMPS/<reference>/<remark>/<name> has the remark in the same place, and the payer's name after it.
        val debit = entry(3, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND)
        val noName = entry(4, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:10"), channel = Channel.IMPS, counterparty = "MMT/IMPS/604512398803/HOUSE RENT")
        assertPair(debit, PairType.TRANSFER, PairStrength.WEAK, pair(noName, debit))
        assertNull(pair(noName.copy(counterparty = "MMT/IMPS/604512398803/HOUSE RENT/KAVYA"), debit), "The payer's name still counts")
    }

    @Test
    fun `transfer - the remark in ICICI's IMPS narration names no one either`() {
        // ICICI's MMT*IMPS*<reference>*<remark>* has the remark where its INF*INFT form has it, and
        // here no name. Money between your own accounts written this way is a weak pair, for review.
        for (remark in listOf("Self", "Rent")) {
            val narration = "MMT*IMPS*604512398803*$remark*"
            val sent = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, channel = Channel.IMPS, counterparty = narration)
            val received = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:10"), channel = Channel.IMPS)
            assertPair(sent, PairType.TRANSFER, PairStrength.WEAK, pair(received, sent))
            // The same narration on the side the money reached.
            val paid = entry(3, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, channel = Channel.IMPS)
            val arrived = entry(4, ICICI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:10"), channel = Channel.IMPS, counterparty = narration)
            assertPair(paid, PairType.TRANSFER, PairStrength.WEAK, pair(arrived, paid))
        }
        val paid = entry(5, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND, channel = Channel.IMPS)
        val named = entry(
            6, ICICI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:10"),
            channel = Channel.IMPS, counterparty = "MMT*IMPS*604512398803*Rent*KAVYA REDDY",
        )
        assertNull(pair(named, paid), "A name after the remark still counts")
    }

    @Test
    fun `transfer - a payee or payer named by one word is someone else`() {
        val nameless = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, amountPaise = 250_000, reference = "604512398765")
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, amountPaise = 250_000, receivedAt = at("10:20"), channel = Channel.NEFT)
        assertPair(nameless, PairType.TRANSFER, PairStrength.WEAK, pair(credit, nameless))
        // A shop whose UPI name is one word.
        assertNull(pair(credit, nameless.copy(counterparty = "MANGOMART")))
        // An NEFT payer named by one word, where the UTR should be.
        assertNull(pair(credit.copy(counterparty = "NEFT*EXMP0004512*KAVYA*"), nameless))
        // SBI's "credit by Transfer ... by Bank" names the bank as the payer.
        assertNull(pair(credit.copy(channel = Channel.OTHER, counterparty = "Bank"), nameless))
    }

    @Test
    fun `transfer - your own UPI ID cut short by SBI is not someone else`() {
        // SBI cuts the payee at 16 characters, so the whole UPI ID never shows.
        val vpaOnly = LedgerContext(accounts = TestAccounts.ALL, selfVpas = listOf("rohan.mehra@okexample"))
        val debit = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER, reference = "604512398767", counterparty = "rohan.mehra@okex")
        val credit = entry(2, ICICI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:10"), channel = Channel.IMPS)
        assertPair(debit, PairType.TRANSFER, PairStrength.WEAK, findPair(credit, listOf(debit), vpaOnly))
    }

    @Test
    fun `transfer - your name inside a UPI ID counts, without its handle`() {
        val namesOnly = LedgerContext(accounts = TestAccounts.ALL, selfNames = listOf("Rohan Mehra"))
        val debit = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER, channel = Channel.IMPS, counterparty = "rohan.mehra@okexample")
        val credit = entry(2, ICICI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("11:00"))
        assertPair(debit, PairType.TRANSFER, PairStrength.WEAK, findPair(credit, listOf(debit), namesOnly))
    }

    @Test
    fun `transfer - money from your own name and a payment to someone else are two movements`() {
        val fromYou = entry(
            1, SBI_SAVINGS, Direction.CREDIT, Kind.SELF_TRANSFER, amountPaise = 500_000,
            receivedAt = at("10:16"), reference = "604512398791", counterparty = "ROHAN MEHRA",
        )
        val toKavya = entry(
            2, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, amountPaise = 500_000,
            receivedAt = at("11:30"), reference = "604512398792", counterparty = "KAVYA REDDY",
        )
        assertNull(pair(toKavya, fromYou))
        assertNull(pair(fromYou, toKavya))
    }

    @Test
    fun `transfer - two UPI payments with different references never pair`() {
        val debit = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, reference = "604512398793")
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:10"), reference = "604512398794")
        assertNull(pair(credit, debit))
        // A reference on one side only proves nothing either way.
        assertPair(debit, PairType.TRANSFER, PairStrength.WEAK, pair(credit.copy(reference = null), debit))
    }

    @Test
    fun `transfer - a side that names someone else is no pair, even next to your own name`() {
        val toKavya = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, counterparty = "KAVYA REDDY")
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:10"))
        assertNull(pair(credit, toKavya), "No weak pair with a payment to someone else")
        assertNull(pair(credit.copy(counterparty = "ROHAN MEHRA"), toKavya), "Your name on one side does not make the other side yours")
        val toTheirUpiId = entry(3, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, vpa = "kavya.reddy@okexample")
        assertNull(pair(credit, toTheirUpiId), "Nor with a payment to someone else's UPI ID")
        // A narration of payment codes and numbers alone names no one.
        val narration = entry(4, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, channel = Channel.IMPS, counterparty = "MMT/IMPS/604512398795")
        assertPair(narration, PairType.TRANSFER, PairStrength.WEAK, pair(credit, narration))
    }

    @Test
    fun `transfer - an ICICI info code is not someone else, but your name on the other side alone is a weak pair`() {
        val debit = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, channel = Channel.OTHER, counterparty = "BIL*INFT*AB12")
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.SELF_TRANSFER, receivedAt = at("11:00"), counterparty = "ROHAN MEHRA")
        assertPair(debit, PairType.TRANSFER, PairStrength.WEAK, pair(credit, debit))
    }

    @Test
    fun `transfer - your own name on one side is a weak pair, and on both sides a strong one`() {
        // Money in your own name can come from an account Kanakku does not track, so one side
        // alone does not show that the other side's money is yours.
        val debit = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, counterparty = "Mr Rohan Mehra")
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("11:00"))
        assertPair(debit, PairType.TRANSFER, PairStrength.WEAK, pair(credit, debit))
        assertPair(debit, PairType.TRANSFER, PairStrength.STRONG, pair(credit.copy(counterparty = "MEHRA ROHAN"), debit))
    }

    @Test
    fun `transfer - with evidence but more than 2 hours apart is no pair`() {
        val debit = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER, counterparty = "ROHAN MEHRA")
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.SELF_TRANSFER, receivedAt = at("12:01"))
        assertNull(pair(credit, debit))
    }

    @Test
    fun `transfer - NEFT and IMPS may take up to 24 hours`() {
        val debit = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER, channel = Channel.NEFT, counterparty = "ROHAN MEHRA")
        val nextMorning = entry(
            2, SBI_SAVINGS, Direction.CREDIT, Kind.SELF_TRANSFER, receivedAt = at("09:00", TEST_DAY.plusDays(1)), counterparty = "ROHAN MEHRA",
        )
        assertPair(debit, PairType.TRANSFER, PairStrength.STRONG, pair(nextMorning, debit))
        val tooLate = nextMorning.copy(receivedAt = at("10:01", TEST_DAY.plusDays(1)))
        assertNull(pair(tooLate, debit))
        // Your name on one side only: the same 24 hours, but a weak pair.
        val imps = entry(3, SLICE_SAVINGS, Direction.CREDIT, Kind.SELF_TRANSFER, channel = Channel.IMPS, receivedAt = at("20:00"))
        val upiDebit = entry(4, SBI_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER, counterparty = "ROHAN MEHRA")
        assertPair(upiDebit, PairType.TRANSFER, PairStrength.WEAK, pair(imps, upiDebit))
    }

    @Test
    fun `transfer - no evidence but within 30 minutes is a weak pair`() {
        val debit = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND)
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:30"))
        assertPair(debit, PairType.TRANSFER, PairStrength.WEAK, pair(credit, debit))
        assertEquals(Kind.SELF_TRANSFER, pair(credit, debit)!!.kind)
    }

    @Test
    fun `transfer - no evidence and 45 minutes apart is no pair`() {
        val debit = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND)
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:45"))
        assertNull(pair(credit, debit))
    }

    @Test
    fun `transfer - a side that names the other account by its digits is evidence`() {
        val debit = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, counterparty = "XXX456", hints = setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT))
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("11:00"))
        assertPair(debit, PairType.TRANSFER, PairStrength.STRONG, pair(credit, debit))
    }

    @Test
    fun `transfer - a side that names a different account rules the pair out`() {
        val debit = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, counterparty = "XXX999", hints = setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT))
        val credit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:05"))
        assertNull(pair(credit, debit))
    }

    @Test
    fun `transfer - cash paid in at a branch or machine never pairs`() {
        val debit = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND)
        val deposit = entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.SELF_TRANSFER, receivedAt = at("10:05"), channel = Channel.CASH_DEPOSIT, counterparty = "SELF")
        assertNull(pair(deposit, debit))
    }

    // Choosing between candidates.

    @Test
    fun `the closer of two weak candidates wins`() {
        val credit = entry(10, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:30"))
        val farther = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:05"))
        val closer = entry(2, SLICE_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:20"))
        assertPair(closer, PairType.TRANSFER, PairStrength.WEAK, pair(credit, farther, closer))
        assertPair(closer, PairType.TRANSFER, PairStrength.WEAK, pair(credit, closer, farther))
    }

    @Test
    fun `a strong candidate beats a closer weak one`() {
        val credit = entry(10, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:30"))
        // The debit names the SBI account by its digits.
        val strong = entry(
            1, ICICI_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER, receivedAt = at("09:00"),
            counterparty = "XXX456", hints = setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT),
        )
        val weak = entry(2, SLICE_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:25"))
        assertPair(strong, PairType.TRANSFER, PairStrength.STRONG, pair(credit, weak, strong))
    }

    @Test
    fun `a weak candidate with your name on one side beats a closer one with no sign at all`() {
        val credit = entry(10, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:30"))
        val named = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER, receivedAt = at("09:00"), counterparty = "ROHAN MEHRA")
        val nameless = entry(2, SLICE_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:25"))
        assertPair(named, PairType.TRANSFER, PairStrength.WEAK, pair(credit, nameless, named))
        assertPair(named, PairType.TRANSFER, PairStrength.WEAK, pair(credit, named, nameless))
    }

    @Test
    fun `a row already linked or excluded never pairs again`() {
        val credit = entry(10, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:10"))
        val linked = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER, receivedAt = at("10:05"), linkedId = 99)
        val excluded = entry(2, SLICE_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER, receivedAt = at("10:06"), excluded = true)
        assertNull(pair(credit, linked, excluded))
        val free = entry(3, ICICI_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER, receivedAt = at("10:07"))
        assertNull(pair(credit.copy(linkedId = 98), free), "An entry already linked is not paired again")
        assertNull(pair(credit.copy(excluded = true), free), "An excluded entry is never paired")
    }

    @Test
    fun `the same account, the same direction or a different amount never pairs`() {
        val debit = entry(1, SBI_SAVINGS, Direction.DEBIT, Kind.SPEND)
        assertNull(pair(entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:05")), debit))
        assertNull(pair(entry(3, ICICI_SAVINGS, Direction.DEBIT, Kind.SPEND, receivedAt = at("10:05")), debit))
        assertNull(pair(entry(4, ICICI_SAVINGS, Direction.CREDIT, Kind.INCOME, amountPaise = 50_100, receivedAt = at("10:05")), debit))
    }

    @Test
    fun `a row with no account never pairs`() {
        val debit = entry(1, ICICI_SAVINGS, Direction.DEBIT, Kind.SELF_TRANSFER, counterparty = "ROHAN MEHRA")
        val noAccount = entry(2, null, Direction.CREDIT, Kind.INCOME, receivedAt = at("10:05"), bank = Bank.SBI)
        assertNull(pair(noAccount, debit))
        assertNull(pair(debit, noAccount))
    }

    // ATM reversal.

    private val withdrawal = entry(
        1, SBI_SAVINGS, Direction.DEBIT, Kind.CASH_WITHDRAWAL,
        channel = Channel.ATM, reference = "2345", hints = setOf(TxnHint.ATM_WITHDRAWAL),
    )

    private fun reversal(
        receivedAt: Instant = at("09:00", TEST_DAY.plusDays(1)),
        account: Account = SBI_SAVINGS,
        channel: Channel = Channel.ATM,
        counterparty: String? = "REVERSE ATM WDL",
        hints: Set<TxnHint> = setOf(TxnHint.REVERSAL),
    ) = entry(2, account, Direction.CREDIT, Kind.REFUND, receivedAt = receivedAt, channel = channel, counterparty = counterparty, hints = hints, accountDigits = "123456")

    @Test
    fun `note 2 - REVERSE ATM WDL pairs with the withdrawal on the same account`() {
        val found = pair(reversal(), withdrawal)
        assertPair(withdrawal, PairType.ATM_REVERSAL, PairStrength.STRONG, found)
        assertNull(found!!.kind, "An ATM reversal keeps each row's own kind")
        val (mine, theirs) = found.linked()
        assertEquals(Kind.REFUND, mine.kind)
        assertEquals(Kind.CASH_WITHDRAWAL, theirs.kind)
        assertEquals(withdrawal.id, mine.linkedId)
        assertEquals(mine.id, theirs.linkedId)
    }

    @Test
    fun `ATM reversal - up to 7 days later, never more`() {
        assertNotNull(pair(reversal(receivedAt = at("10:00", TEST_DAY.plusDays(7))), withdrawal))
        assertNull(pair(reversal(receivedAt = at("10:01", TEST_DAY.plusDays(7))), withdrawal))
    }

    @Test
    fun `ATM reversal - money back before the withdrawal is no pair`() {
        assertNull(pair(reversal(receivedAt = at("09:00")), withdrawal))
    }

    @Test
    fun `ATM reversal - the narration alone can say ATM`() {
        assertPair(withdrawal, PairType.ATM_REVERSAL, PairStrength.STRONG, pair(reversal(channel = Channel.OTHER), withdrawal))
    }

    @Test
    fun `ATM reversal - money back with only the ATM-withdrawal hint pairs too`() {
        val back = reversal(counterparty = null, hints = setOf(TxnHint.ATM_WITHDRAWAL))
        assertPair(withdrawal, PairType.ATM_REVERSAL, PairStrength.STRONG, pair(back, withdrawal))
    }

    @Test
    fun `ATM reversal - a reversal that does not say ATM does not pair`() {
        assertNull(pair(reversal(channel = Channel.UPI, counterparty = "MANGO MART"), withdrawal))
    }

    @Test
    fun `ATM reversal - a reversal on another account does not pair`() {
        assertNull(pair(reversal(account = ICICI_SAVINGS), withdrawal))
    }

    // Money back for a failed payment.

    private fun failedPayment(kind: Kind) =
        entry(1, SBI_SAVINGS, Direction.DEBIT, kind, amountPaise = 245_075, reference = "604512398765", counterparty = "slice")

    private fun moneyBack(reference: String? = "604512398765", amountPaise: Long = 245_075, receivedAt: Instant = at("10:00", TEST_DAY.plusDays(5))) =
        entry(2, SBI_SAVINGS, Direction.CREDIT, Kind.REFUND, amountPaise = amountPaise, receivedAt = receivedAt, reference = reference, hints = setOf(TxnHint.REVERSAL))

    @Test
    fun `reversal - money back with the same reference pairs with the failed payment on the same account, each keeping its kind`() {
        for (kind in listOf(Kind.CARD_PAYMENT, Kind.SELF_TRANSFER, Kind.INVESTMENT, Kind.SPEND)) {
            val payment = failedPayment(kind)
            val found = pair(moneyBack(), payment)
            assertPair(payment, PairType.REVERSAL, PairStrength.STRONG, found)
            assertNull(found!!.kind, "A reversal keeps each row's own kind")
            val (back, paid) = found.linked()
            assertEquals(Kind.REFUND, back.kind)
            assertEquals(kind, paid.kind)
            assertEquals(paid.id, back.linkedId)
            assertEquals(back.id, paid.linkedId)
        }
    }

    @Test
    fun `reversal - another reference, another amount or money back before the payment is no pair`() {
        val payment = failedPayment(Kind.CARD_PAYMENT)
        assertNull(pair(moneyBack(reference = "604512398766"), payment))
        assertNull(pair(moneyBack(reference = null), payment))
        assertNull(pair(moneyBack(amountPaise = 245_000), payment))
        assertNull(pair(moneyBack(receivedAt = at("09:59")), payment))
    }

    @Test
    fun `reversal - money back with the payment's reference pairs up to 30 calendar days later, whatever the time`() {
        // The payment is at 10:00 on 21 Nov. slice promises the money back in 5 to 7 days; a bank can take weeks.
        val payment = failedPayment(Kind.CARD_PAYMENT)
        assertNotNull(pair(moneyBack(receivedAt = at("14:00", TEST_DAY.plusDays(7))), payment), "The 7th day, later in the day than the payment")
        assertNotNull(pair(moneyBack(receivedAt = at("23:59", TEST_DAY.plusDays(30))), payment), "The 30th day")
        assertNull(pair(moneyBack(receivedAt = at("00:00", TEST_DAY.plusDays(31))), payment))
        // The days are counted on the transaction dates, not on when the alerts arrived.
        val datedLastDay = moneyBack(receivedAt = at("00:20", TEST_DAY.plusDays(31))).copy(date = TEST_DAY.plusDays(30))
        assertNotNull(pair(datedLastDay, payment))
    }
}
