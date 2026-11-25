package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ParsedTransaction
import io.github.hisham1404.kanakku.parser.Sms
import io.github.hisham1404.kanakku.parser.SmsOutcome
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.ICICI_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.ICICI_SAVINGS
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SBI_SAVINGS
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SLICE_CARD
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts.SLICE_SAVINGS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Part 4: the ordered rules that decide each row's kind. */
class KindResolutionTest {
    private val joint = Account(8, "ICICI joint", Bank.ICICI, AccountType.BANK_ACCOUNT, "778")
    private val context = LedgerContext(
        accounts = TestAccounts.ALL + joint,
        selfNames = listOf("Rohan Mehra"),
        selfVpas = listOf("rohan.mehra@okexample"),
    )

    private fun decide(t: ParsedTransaction, account: Account?, ctx: LedgerContext = context) = resolveKind(t, account, ctx)

    private fun bankCredit(counterparty: String?, hints: Set<TxnHint> = emptySet(), channel: Channel = Channel.UPI) =
        txn(direction = Direction.CREDIT, counterparty = counterparty, hints = hints, channel = channel)

    private fun bankDebit(counterparty: String?, hints: Set<TxnHint> = emptySet(), channel: Channel = Channel.UPI, vpa: String? = null) =
        txn(direction = Direction.DEBIT, counterparty = counterparty, hints = hints, channel = channel, vpa = vpa)

    private fun assertDecision(expected: Kind, sure: Boolean, rule: KindRule, actual: KindDecision) {
        assertEquals(expected, actual.kind, actual.reason)
        assertEquals(sure, actual.sure, "sure, for: ${actual.reason}")
        assertEquals(rule, actual.rule, actual.reason)
    }

    // a.

    @Test
    fun `a - a payment received on a credit card is a card payment`() {
        val t = txn(Instrument.CREDIT_CARD, Direction.CREDIT, channel = Channel.OTHER, hints = setOf(TxnHint.CARD_BILL_PAYMENT))
        assertDecision(Kind.CARD_PAYMENT, true, KindRule.CARD_BILL_RECEIVED, decide(t, ICICI_CARD))
    }

    // b.

    @Test
    fun `b - a debit with the ATM hint is a cash withdrawal`() {
        val t = bankDebit(null, setOf(TxnHint.ATM_WITHDRAWAL), Channel.ATM)
        assertDecision(Kind.CASH_WITHDRAWAL, true, KindRule.ATM, decide(t, SBI_SAVINGS))
    }

    @Test
    fun `b - an ATM debit without the hint, such as the failed alert, is a cash withdrawal to check`() {
        val t = bankDebit(null, channel = Channel.ATM)
        assertDecision(Kind.CASH_WITHDRAWAL, false, KindRule.ATM, decide(t, SBI_SAVINGS))
    }

    @Test
    fun `b - money back from an ATM with the reversal hint is a refund by rule d, never a withdrawal`() {
        val t = bankCredit("REVERSE ATM WDL", setOf(TxnHint.REVERSAL, TxnHint.ATM_WITHDRAWAL), Channel.ATM)
        assertDecision(Kind.REFUND, true, KindRule.REFUND, decide(t, SBI_SAVINGS))
    }

    @Test
    fun `b - money back from an ATM without the reversal hint is a refund to check`() {
        val d = decide(bankCredit("NFS CASH WDL", setOf(TxnHint.ATM_WITHDRAWAL), Channel.ATM), ICICI_SAVINGS)
        assertDecision(Kind.REFUND, false, KindRule.ATM, d)
        assertEquals("Money back from an ATM, taken as a reversal", d.reason)
    }

    // c.

    @Test
    fun `c - a debit with the fee hint is a fee`() {
        assertDecision(Kind.FEE, true, KindRule.FEE, decide(bankDebit("ATM PENDING AMC", setOf(TxnHint.FEE), Channel.OTHER), SBI_SAVINGS))
    }

    @Test
    fun `c - a charge for using an ATM is a fee, not a withdrawal`() {
        // SBI's "ATM WDL CHGS" narration gives the ATM channel and the fee hint.
        val sms = Sms("JD-CBSSBI-S", "Your AC XXXXX123456 Debited INR 23.60 on 21/11/26 -ATM WDL CHGS. Avl Bal INR 620.55.-SBI", at("10:00"))
        val charge = assertIs<BankMessage.Transaction>(assertIs<SmsOutcome.Recognised>(SmsParser().parse(sms)).message).txn
        assertEquals(Channel.ATM, charge.channel)
        assertDecision(Kind.FEE, true, KindRule.FEE, decide(charge, SBI_SAVINGS))
        val bothHints = bankDebit(null, setOf(TxnHint.ATM_WITHDRAWAL, TxnHint.FEE), Channel.ATM)
        assertDecision(Kind.FEE, true, KindRule.FEE, decide(bothHints, SBI_SAVINGS))
    }

    // d.

    @Test
    fun `d - refund, reversal and cashback credits are refunds`() {
        for (hint in listOf(TxnHint.REFUND, TxnHint.REVERSAL, TxnHint.CASHBACK)) {
            assertDecision(Kind.REFUND, true, KindRule.REFUND, decide(bankCredit("MANGO MART", setOf(hint)), SBI_SAVINGS))
        }
    }

    @Test
    fun `salary and interest stay income even when a later rule would match`() {
        val salary = decide(bankCredit("NIMBUS MF SERVICES PVT LTD", setOf(TxnHint.SALARY), Channel.NEFT), SBI_SAVINGS)
        assertDecision(Kind.INCOME, true, KindRule.SALARY_OR_INTEREST, salary)
        val interest = decide(bankCredit("ROHAN MEHRA", setOf(TxnHint.INTEREST), Channel.OTHER), SBI_SAVINGS)
        assertDecision(Kind.INCOME, true, KindRule.SALARY_OR_INTEREST, interest)
    }

    // e.

    @Test
    fun `e - a payee on the investment list is an investment either way`() {
        assertDecision(Kind.INVESTMENT, true, KindRule.INVESTMENT_PAYEE, decide(bankDebit("ZERODHA BROKING LTD"), SBI_SAVINGS))
        val back = decide(bankCredit("Groww Invest Tech"), SBI_SAVINGS)
        assertDecision(Kind.INVESTMENT, true, KindRule.INVESTMENT_PAYEE, back)
        assertTrue("Groww" in back.reason, back.reason)
        assertDecision(Kind.INVESTMENT, true, KindRule.INVESTMENT_PAYEE, decide(bankDebit("INDIAN CLEARING CORPORATION LTD"), SBI_SAVINGS))
        assertDecision(Kind.INVESTMENT, true, KindRule.INVESTMENT_PAYEE, decide(bankDebit("NIMBUS MUTUAL FUND"), SBI_SAVINGS))
    }

    @Test
    fun `e - a UPI ID that starts with a broker name is an investment`() {
        val t = bankDebit("NIMBUS", vpa = "zerodhabroking@okexample")
        assertDecision(Kind.INVESTMENT, true, KindRule.INVESTMENT_PAYEE, decide(t, SBI_SAVINGS))
    }

    @Test
    fun `e - MF and SIP count only as whole words`() {
        val sip = decide(bankDebit("NACH DR NIMBUS MF SIP", setOf(TxnHint.AUTOPAY), Channel.AUTOPAY), SBI_SAVINGS)
        assertDecision(Kind.INVESTMENT, true, KindRule.INVESTMENT_PAYEE, sip)
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit("MFG TRADERS"), SBI_SAVINGS))
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit("GOSSIP CAFE"), SBI_SAVINGS))
    }

    @Test
    fun `e - Dhan is only a suggestion because it is also part of names`() {
        assertDecision(Kind.INVESTMENT, false, KindRule.INVESTMENT_PAYEE, decide(bankDebit("DHAN"), SBI_SAVINGS))
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit("VARDHAN STORES"), SBI_SAVINGS))
    }

    @Test
    fun `e - SIP, MF and NPS alone are only suggestions, unless paid by autopay`() {
        for (payee in listOf("SIP N SNACK CAFE", "NIMBUS MF", "NPS GREENFIELD")) {
            assertDecision(Kind.INVESTMENT, false, KindRule.INVESTMENT_PAYEE, decide(bankDebit(payee), SBI_SAVINGS))
        }
        val mandate = decide(bankDebit("NIMBUS MF", setOf(TxnHint.AUTOPAY), Channel.AUTOPAY), SBI_SAVINGS)
        assertDecision(Kind.INVESTMENT, true, KindRule.INVESTMENT_PAYEE, mandate)
    }

    @Test
    fun `e - CAMS and BSE are only suggestions too, unless paid by autopay`() {
        // A camera shop can be called CAMS.
        for (payee in listOf("MANGO CAMS", "BSE")) {
            assertDecision(Kind.INVESTMENT, false, KindRule.INVESTMENT_PAYEE, decide(bankDebit(payee), SBI_SAVINGS))
        }
        val mandate = decide(bankDebit("CAMS", setOf(TxnHint.AUTOPAY), Channel.AUTOPAY), SBI_SAVINGS)
        assertDecision(Kind.INVESTMENT, true, KindRule.INVESTMENT_PAYEE, mandate)
    }

    @Test
    fun `e - a UPI ID's handle is never read as an investment payee`() {
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit("hilltopbooks@okexample.groww"), SBI_SAVINGS))
        // The part before the @ still counts.
        assertDecision(Kind.INVESTMENT, true, KindRule.INVESTMENT_PAYEE, decide(bankDebit("groww.invest@okexample"), SBI_SAVINGS))
    }

    @Test
    fun `e - the app's payee words are read the way payees are, and blank words match nothing`() {
        val lowerCase = context.copy(investmentPayees = listOf(InvestmentPayee("Nimbus Capital", "nimbus capital")))
        assertDecision(Kind.INVESTMENT, true, KindRule.INVESTMENT_PAYEE, decide(bankDebit("NIMBUS CAPITAL LTD"), SBI_SAVINGS, lowerCase))
        val blank = context.copy(investmentPayees = listOf(InvestmentPayee("nothing", ""), InvestmentPayee("spaces", "  ", prefix = true)))
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit("MANGO MART"), SBI_SAVINGS, blank))
    }

    @Test
    fun `e - the app can add payees to the investment list`() {
        val more = context.copy(investmentPayees = InvestmentPayees.DEFAULT + InvestmentPayee("Nimbus Wealth", "NIMBUS WEALTH"))
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit("NIMBUS WEALTH"), SBI_SAVINGS))
        assertDecision(Kind.INVESTMENT, true, KindRule.INVESTMENT_PAYEE, decide(bankDebit("NIMBUS WEALTH"), SBI_SAVINGS, more))
    }

    // f.

    @Test
    fun `f - money to or from your own name is a self-transfer, in any order and with a title`() {
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.SELF_NAME, decide(bankDebit("ROHAN MEHRA"), ICICI_SAVINGS))
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.SELF_NAME, decide(bankCredit("MEHRA ROHAN"), SBI_SAVINGS))
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.SELF_NAME, decide(bankCredit("Mr. Rohan  Mehra"), SBI_SAVINGS))
    }

    @Test
    fun `f - your name inside a bank narration counts, without its payment codes`() {
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.SELF_NAME, decide(bankCredit("BY RTGS ROHAN MEHRA", channel = Channel.RTGS), SBI_SAVINGS))
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.SELF_NAME, decide(bankCredit("UPI/CR/604512398796/ROHAN MEHRA/XYZB"), SBI_SAVINGS))
        // Another name in the same place is not yours.
        assertDecision(Kind.INCOME, true, KindRule.DEFAULT, decide(bankCredit("UPI/CR/604512398797/KAVYA REDDY/XYZB"), SBI_SAVINGS))
    }

    @Test
    fun `f - your name with an initial is a self-transfer to check`() {
        assertDecision(Kind.SELF_TRANSFER, false, KindRule.SELF_NAME, decide(bankCredit("R. MEHRA"), SBI_SAVINGS))
        assertDecision(Kind.SELF_TRANSFER, false, KindRule.SELF_NAME, decide(bankCredit("ROHAN M"), SBI_SAVINGS))
    }

    @Test
    fun `f - one word, or initials alone, are never taken as your name`() {
        assertDecision(Kind.INCOME, true, KindRule.DEFAULT, decide(bankCredit("ROHAN"), SBI_SAVINGS))
        assertDecision(Kind.INCOME, true, KindRule.DEFAULT, decide(bankCredit("R M"), SBI_SAVINGS))
        val oneWordAlias = context.copy(selfNames = listOf("Rohan"))
        assertDecision(Kind.INCOME, true, KindRule.DEFAULT, decide(bankCredit("ROHAN"), SBI_SAVINGS, oneWordAlias))
        assertDecision(Kind.INCOME, true, KindRule.DEFAULT, decide(bankCredit("ROHAN VERMA"), SBI_SAVINGS))
    }

    @Test
    fun `f - your own UPI ID on the other side is a self-transfer`() {
        val t = txn(direction = Direction.DEBIT, counterparty = "MY OTHER BANK", vpa = "Rohan.Mehra@okexample")
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.SELF_NAME, decide(t, ICICI_SAVINGS))
    }

    @Test
    fun `f - your own UPI ID cut short by SBI is a self-transfer to check`() {
        // SBI's UPI alert cuts the payee at 16 characters: "trf to rohan.mehra@okex".
        val vpaOnly = LedgerContext(accounts = context.accounts, selfVpas = listOf("rohan.mehra@okexample"))
        val d = decide(txn(direction = Direction.DEBIT, counterparty = "rohan.mehra@okex", reference = "604512398767"), SBI_SAVINGS, vpaOnly)
        assertDecision(Kind.SELF_TRANSFER, false, KindRule.SELF_NAME, d)
        // A shorter start of your UPI ID is not SBI's cut, so it is someone's whole ID.
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit("rohan.mehra@ok"), SBI_SAVINGS, vpaOnly))
    }

    @Test
    fun `f - your name inside a UPI ID counts, without its handle`() {
        val namesOnly = LedgerContext(accounts = context.accounts, selfNames = listOf("Rohan Mehra"))
        val credit = txn(direction = Direction.CREDIT, counterparty = "rohan.mehra@okexample", reference = "604512398768")
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.SELF_NAME, decide(credit, ICICI_SAVINGS, namesOnly))
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.SELF_NAME, decide(bankDebit(null, vpa = "mehra.rohan@okex"), ICICI_SAVINGS, namesOnly))
        assertDecision(Kind.SELF_TRANSFER, false, KindRule.SELF_NAME, decide(bankDebit(null, vpa = "r.mehra@okex"), ICICI_SAVINGS, namesOnly))
    }

    @Test
    fun `f - the bank's word SELF is a self-transfer to check`() {
        val d = decide(bankCredit("SELF", channel = Channel.CASH_DEPOSIT), SBI_SAVINGS)
        assertDecision(Kind.SELF_TRANSFER, false, KindRule.SELF_NAME, d)
    }

    @Test
    fun `note 5 - money from the untracked Federal account to your own UPI ID is a self-transfer, not income`() {
        // SBI's collect-request alert names the payer by UPI ID: here the developer's own Federal Bank UPI ID.
        val t = txn(direction = Direction.CREDIT, counterparty = "rohan.mehra@okexample", vpa = "rohan.mehra@okexample", reference = "604512398771")
        val d = decide(t, SBI_SAVINGS)
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.SELF_NAME, d)
        assertNull(d.ownAccount, "There is no tracked other side to link")
    }

    @Test
    fun `note 5 - money from your own name is a self-transfer with no pair, never income`() {
        val d = decide(bankCredit("ROHAN MEHRA"), SBI_SAVINGS)
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.SELF_NAME, d)
        assertFalse(d.needsPair)
        assertTrue("Not income" in d.reason, d.reason)
    }

    // g.

    @Test
    fun `g - money to another of your accounts by its digits is a self-transfer`() {
        val t = bankDebit("XXX778", setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT))
        val d = decide(t, ICICI_SAVINGS)
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.OWN_ACCOUNT, d)
        assertEquals(joint, d.ownAccount)
        assertEquals("Moved to your account ending 778", d.reason)
    }

    @Test
    fun `g - a bank debit to your own credit card by its digits pays the card's bill`() {
        val d = decide(bankDebit("XX4001", setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT)), SBI_SAVINGS)
        assertDecision(Kind.CARD_PAYMENT, false, KindRule.OWN_ACCOUNT, d)
        assertTrue(d.needsPair)
        assertEquals(ICICI_CARD, d.ownAccount)
        assertEquals("Paid to your card ending 4001. Sure once the card's side is paired", d.reason)
    }

    @Test
    fun `g - an account number that is not yours goes on to the next rules`() {
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit("XXX999", setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT)), ICICI_SAVINGS))
    }

    @Test
    fun `g - the row's own account is not another of your accounts`() {
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit("XX512", setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT)), ICICI_SAVINGS))
    }

    @Test
    fun `g - digits that match two of your bank accounts are a self-transfer`() {
        // The joint account ends 778 and this one 6778, so "XXX778" fits both.
        val second = Account(9, "SBI second", Bank.SBI, AccountType.BANK_ACCOUNT, "6778")
        val d = decide(bankDebit("XXX778", setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT)), ICICI_SAVINGS, context.copy(accounts = context.accounts + second))
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.OWN_ACCOUNT, d)
        assertNull(d.ownAccount)
        assertEquals("The other side's digits match more than one of your accounts", d.reason)
    }

    @Test
    fun `g - digits that an account you archived shares with one you use name the one you use`() {
        // You archived the joint account, ending 778, and use one ending 6778, so "XXX778" fits both (decision 26).
        val archivedJoint = joint.copy(archived = true)
        val withArchived = context.copy(accounts = context.accounts.map { if (it == joint) archivedJoint else it })
        val second = Account(9, "SBI second", Bank.SBI, AccountType.BANK_ACCOUNT, "6778")
        val t = bankDebit("XXX778", setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT))

        val d = decide(t, ICICI_SAVINGS, withArchived.copy(accounts = withArchived.accounts + second))
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.OWN_ACCOUNT, d)
        assertEquals(second, d.ownAccount)

        // With no other account that fits, the one you archived is still yours.
        assertEquals(archivedJoint, decide(t, ICICI_SAVINGS, withArchived).ownAccount)
    }

    @Test
    fun `g - a bank debit whose digits match a card and another account goes to review`() {
        // The ICICI card ends 4001 and this account 5001, so "XXX001" fits both: it may have paid the card's bill.
        val second = Account(9, "SBI second", Bank.SBI, AccountType.BANK_ACCOUNT, "5001")
        val both = context.copy(accounts = context.accounts + second)
        val d = decide(bankDebit("XXX001", setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT)), ICICI_SAVINGS, both)
        assertDecision(Kind.SELF_TRANSFER, false, KindRule.OWN_ACCOUNT, d)
        assertNull(d.ownAccount)
        assertTrue("more than one of your accounts" in d.reason, d.reason)
        // Money in from either is your own money, so a credit stays sure.
        val credit = decide(bankCredit("XXX001", setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT)), ICICI_SAVINGS, both)
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.OWN_ACCOUNT, credit)
        assertNull(credit.ownAccount)
        assertEquals("The other side's digits match more than one of your accounts", credit.reason)
    }

    @Test
    fun `note 3 - money from the slice card into savings is a self-transfer, not income`() {
        val t = txn(direction = Direction.CREDIT, counterparty = "xx4417", channel = Channel.OTHER, hints = setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT))
        val d = decide(t, SLICE_SAVINGS)
        assertDecision(Kind.SELF_TRANSFER, true, KindRule.OWN_ACCOUNT, d)
        assertEquals(SLICE_CARD, d.ownAccount)
        assertEquals("Moved from your card ending 4417", d.reason)
    }

    @Test
    fun `note 3 - money from a card that is not in your accounts is a self-transfer to check, never income`() {
        val t = txn(direction = Direction.CREDIT, counterparty = "xx9999", channel = Channel.OTHER, hints = setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT))
        val d = decide(t, SLICE_SAVINGS)
        assertDecision(Kind.SELF_TRANSFER, false, KindRule.OWN_ACCOUNT, d)
        assertNull(d.ownAccount)
    }

    // h.

    @Test
    fun `h - a bank debit to a card bill payee is a card payment that needs a pair`() {
        val payees = listOf(
            bankDebit("NIMBUS CREDIT CARD"),
            bankDebit("CARD BILL PAY"),
            bankDebit("CC PAYMENT"),
            bankDebit("CRED"),
            bankDebit("NIMBUS", vpa = "cred.club@okexample"),
            bankDebit("BIL ONL XX4001"),
        )
        for (t in payees) {
            val d = decide(t, SBI_SAVINGS)
            assertDecision(Kind.CARD_PAYMENT, false, KindRule.CARD_BILL_PAYEE, d)
            assertTrue(d.needsPair, "${t.counterparty} needs a pair")
        }
    }

    @Test
    fun `h - CRED counts only as a word`() {
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit("CREDENCE BOOKS"), SBI_SAVINGS))
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit("NIMBUS", vpa = "credence@okexample"), SBI_SAVINGS))
    }

    @Test
    fun `note 3 - a payment to slice itself is a card payment that goes to review`() {
        val d = decide(bankDebit("slice"), SBI_SAVINGS)
        assertDecision(Kind.CARD_PAYMENT, false, KindRule.CARD_BILL_PAYEE, d)
        assertTrue("slice" in d.reason, d.reason)
    }

    @Test
    fun `h - each issuer of one of your cards counts`() {
        val sbiCard = Account(9, "SBI card", Bank.SBI, AccountType.CREDIT_CARD, "5566")
        val federalCard = Account(10, "Federal card", Bank.FEDERAL, AccountType.CREDIT_CARD, "6677")
        val allIssuers = context.copy(accounts = context.accounts + sbiCard + federalCard)
        for (payee in listOf("ICICI BANK", "SBI CARD", "SBICARD", "JUPITER", "CSB BANK", "FEDERAL BANK", "slice")) {
            val d = decide(bankDebit(payee), ICICI_SAVINGS, allIssuers)
            assertDecision(Kind.CARD_PAYMENT, false, KindRule.CARD_BILL_PAYEE, d)
            assertTrue(d.needsPair, payee)
        }
    }

    @Test
    fun `h - an insurer that shares an issuer's name is not a card payment`() {
        for (payee in listOf("ICICI LOMBARD GENERAL", "ICICI PRUDENTIAL LIFE", "ICICI PRU LIFE")) {
            assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit(payee), SBI_SAVINGS))
        }
    }

    @Test
    fun `h - a UPI ID's handle is never read as the payee`() {
        // The handle after the @ names the payer's bank or app, here one that holds the word SLICE.
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit("hilltopbooks@okexample.slice"), SBI_SAVINGS))
    }

    @Test
    fun `h - an issuer counts only when you have a card from it`() {
        val noSliceCard = context.copy(accounts = context.accounts - SLICE_CARD)
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit("slice"), SBI_SAVINGS, noSliceCard))
    }

    @Test
    fun `h - only a bank debit can be a card bill payment`() {
        val cardSpend = txn(Instrument.CREDIT_CARD, Direction.DEBIT, counterparty = "CRED")
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(cardSpend, ICICI_CARD))
    }

    // i.

    @Test
    fun `i - any other credit on a credit card is an assumed refund, never income`() {
        val d = decide(txn(Instrument.CREDIT_CARD, Direction.CREDIT, counterparty = "URBAN THREADS", channel = Channel.CARD), ICICI_CARD)
        assertDecision(Kind.REFUND, false, KindRule.CARD_CREDIT, d)
        assertTrue("Assumed" in d.reason, d.reason)
    }

    // j.

    @Test
    fun `j - other credits are income and other debits are spending`() {
        assertDecision(Kind.INCOME, true, KindRule.DEFAULT, decide(bankCredit("KAVYA REDDY"), SBI_SAVINGS))
        assertDecision(Kind.SPEND, true, KindRule.DEFAULT, decide(bankDebit("MANGO MART"), SBI_SAVINGS))
    }

    @Test
    fun `with no matched account the instrument decides the account type`() {
        val cardCredit = txn(Instrument.CREDIT_CARD, Direction.CREDIT, counterparty = "URBAN THREADS", channel = Channel.CARD)
        assertDecision(Kind.REFUND, false, KindRule.CARD_CREDIT, decide(cardCredit, null))
        assertDecision(Kind.CARD_PAYMENT, false, KindRule.CARD_BILL_PAYEE, decide(bankDebit("CRED"), null))
    }

    @Test
    fun `the rules run in order - a refund from a broker stays a refund, and a fee to a fund stays a fee`() {
        assertDecision(Kind.REFUND, true, KindRule.REFUND, decide(bankCredit("ZERODHA BROKING", setOf(TxnHint.REFUND)), SBI_SAVINGS))
        assertDecision(Kind.FEE, true, KindRule.FEE, decide(bankDebit("NIMBUS MF", setOf(TxnHint.FEE)), SBI_SAVINGS))
    }
}
