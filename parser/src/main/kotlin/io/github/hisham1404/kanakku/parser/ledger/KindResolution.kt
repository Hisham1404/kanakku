package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.ParsedTransaction
import io.github.hisham1404.kanakku.parser.TxnHint

/** Which rule of [resolveKind] decided a row's kind. The letters follow the order the rules run in. */
enum class KindRule {
    /** a. A payment received on a credit card. */
    CARD_BILL_RECEIVED,

    /** b. Cash taken out at an ATM, or money that came back from one. */
    ATM,

    /** c. A bank charge or fee. */
    FEE,

    /** d. A refund, a reversal or cashback. */
    REFUND,

    /** Salary or interest, which always stays income. */
    SALARY_OR_INTEREST,

    /** e. A payee on the investment list. */
    INVESTMENT_PAYEE,

    /** f. Your own name or UPI ID on the other side. */
    SELF_NAME,

    /** g. The other side is an account or card number, checked against your accounts. */
    OWN_ACCOUNT,

    /** h. A payee that looks like a credit card bill. */
    CARD_BILL_PAYEE,

    /** i. Money back on a credit card with no reason given. */
    CARD_CREDIT,

    /** j. None of the above: income or spending. */
    DEFAULT,
}

/**
 * The kind [resolveKind] chose, and why.
 *
 * @property reason plain words for the app to show, such as "Cash withdrawn at an ATM".
 * @property sure false when the row should go to the review inbox.
 * @property rule the rule that decided, to store with the row.
 * @property needsPair true when the kind becomes sure only once the other side is paired (rules g
 *   and h: a bank debit that looks like a card bill payment waits for the card's credit).
 * @property ownAccount for rule g, the account or card of yours that the other side's digits
 *   matched. [deriveCardLeg] uses it.
 */
data class KindDecision(
    val kind: Kind,
    val reason: String,
    val sure: Boolean,
    val rule: KindRule,
    val needsPair: Boolean = false,
    val ownAccount: Account? = null,
)

/**
 * Decides the kind of one parsed transaction (step 5 of "How one SMS becomes a transaction" in the
 * PRD). [account] is the account it matched, or null; [context] holds your accounts, names and
 * UPI IDs. The first rule that applies decides:
 *
 * - a. A credit on a credit card that is a bill payment: [Kind.CARD_PAYMENT].
 * - b. A debit with the ATM-withdrawal hint: [Kind.CASH_WITHDRAWAL]. A debit on the ATM channel
 *   without that hint, such as SBI's failed-withdrawal alert, is a withdrawal too, not sure. A
 *   credit is never a withdrawal (see d and j), and neither is a debit with the fee hint, such as
 *   SBI's "ATM WDL CHGS", a charge for using an ATM: rule c decides it.
 * - c. A debit with the fee hint: [Kind.FEE].
 * - d. A credit with the refund, reversal or cashback hint: [Kind.REFUND]. A credit with the salary
 *   or interest hint stays [Kind.INCOME], whatever the later rules would say.
 * - e. A counterparty or UPI ID on the investment list: [Kind.INVESTMENT], either way. Sure when
 *   the payee is [InvestmentPayee.sure], or when the money moved by autopay, the way SIPs are paid.
 * - f. Your own name or UPI ID on the other side: [Kind.SELF_TRANSFER]. This covers money from an
 *   account Kanakku does not track, such as the old Federal Bank account: never income (template
 *   review note 5). A name counts inside a UPI ID too, without its handle. Your name with an
 *   initial, your UPI ID as SBI cuts it short, and the word SELF, a bank's word for you, count
 *   too, not sure.
 * - g. The other side is an account number that matches another of your accounts or cards:
 *   [Kind.SELF_TRANSFER]. A bank debit to one of your credit cards pays its bill instead:
 *   [Kind.CARD_PAYMENT], sure once the card's side is paired. Digits that match more than one of
 *   yours are a self-transfer, not sure when a bank debit's matches include a card. A debit to an
 *   account that is not yours goes on to the next rules. A credit from an account or card that is
 *   not in your accounts is a self-transfer, not sure: only your own card pays into your account
 *   this way, and the credit is never income (template review note 3).
 * - h. A bank debit whose payee looks like a credit card bill: "credit card", "card bill",
 *   "cc payment", the CRED app (CRED as a word, or a UPI ID starting "cred."), or the digits of
 *   one of your cards: [Kind.CARD_PAYMENT], sure once paired. A payee that names the issuer of
 *   one of your cards, such as slice, is a card payment for review, unless it is an insurer that
 *   shares the issuer's name, such as ICICI Lombard. A UPI ID's handle (after the "@") never
 *   counts here.
 * - i. Any other credit on a credit card: [Kind.REFUND], assumed, because a card credit is never income.
 * - j. Otherwise a credit is [Kind.INCOME] and a debit [Kind.SPEND]. A credit with the
 *   ATM-withdrawal hint is money back from an ATM: [Kind.REFUND], not sure.
 */
fun resolveKind(txn: ParsedTransaction, account: Account?, context: LedgerContext): KindDecision {
    val type = account?.type ?: txn.instrument.accountType
    val credit = txn.direction == Direction.CREDIT
    val hints = txn.hints

    // a.
    if (credit && type == AccountType.CREDIT_CARD && TxnHint.CARD_BILL_PAYMENT in hints) {
        return KindDecision(Kind.CARD_PAYMENT, "A payment received on your credit card", true, KindRule.CARD_BILL_RECEIVED)
    }
    // b. A charge for using an ATM carries the fee hint, and is left to rule c.
    val atmCharge = TxnHint.FEE in hints
    if (!credit && !atmCharge && TxnHint.ATM_WITHDRAWAL in hints) {
        return KindDecision(Kind.CASH_WITHDRAWAL, "Cash withdrawn at an ATM", true, KindRule.ATM)
    }
    if (!credit && !atmCharge && txn.channel == Channel.ATM) {
        return KindDecision(
            Kind.CASH_WITHDRAWAL,
            "An ATM debit that does not say cash came out, such as a failed withdrawal. Taken as cash until its reversal arrives",
            false,
            KindRule.ATM,
        )
    }
    // c.
    if (!credit && TxnHint.FEE in hints) {
        return KindDecision(Kind.FEE, "A bank charge or fee", true, KindRule.FEE)
    }
    // d, and salary or interest.
    if (credit) {
        when {
            TxnHint.REFUND in hints -> return KindDecision(Kind.REFUND, "A refund", true, KindRule.REFUND)
            TxnHint.REVERSAL in hints ->
                return KindDecision(Kind.REFUND, "A failed or cancelled payment coming back", true, KindRule.REFUND)
            TxnHint.CASHBACK in hints -> return KindDecision(Kind.REFUND, "Cashback", true, KindRule.REFUND)
            TxnHint.SALARY in hints -> return KindDecision(Kind.INCOME, "Salary", true, KindRule.SALARY_OR_INTEREST)
            TxnHint.INTEREST in hints ->
                return KindDecision(Kind.INCOME, "Interest earned", true, KindRule.SALARY_OR_INTEREST)
        }
    }
    // e.
    InvestmentPayees.find(txn.counterparty, txn.vpa, context.investmentPayees)?.let { payee ->
        val what = if (credit) "Money from ${payee.name}" else "Paid to ${payee.name}"
        // A SIP is paid by an autopay mandate, so autopay makes even a short word such as SIP sure.
        val sure = payee.sure || txn.channel == Channel.AUTOPAY || TxnHint.AUTOPAY in hints
        val reason = if (sure) {
            "$what, which is on the investment list"
        } else {
            "$what, which is on the investment list, but the word also turns up in other names, so check it"
        }
        return KindDecision(Kind.INVESTMENT, reason, sure, KindRule.INVESTMENT_PAYEE)
    }
    // f.
    selfDecision(txn, credit, context)?.let { return it }
    // g.
    ownAccountDecision(txn, credit, type, account, context)?.let { return it }
    // h.
    if (!credit && type == AccountType.BANK_ACCOUNT) {
        cardBillPayeeDecision(txn, context)?.let { return it }
    }
    // i.
    if (credit && type == AccountType.CREDIT_CARD) {
        return KindDecision(
            Kind.REFUND,
            "Money back on your credit card with no reason given. Assumed to be a refund, since a card credit is never income",
            false,
            KindRule.CARD_CREDIT,
        )
    }
    // j.
    if (credit && TxnHint.ATM_WITHDRAWAL in hints) {
        return KindDecision(Kind.REFUND, "Money back from an ATM, taken as a reversal", false, KindRule.ATM)
    }
    return if (credit) {
        KindDecision(Kind.INCOME, "Money received", true, KindRule.DEFAULT)
    } else {
        KindDecision(Kind.SPEND, "Money spent", true, KindRule.DEFAULT)
    }
}

/** Rule f: your own UPI ID, your own name, your UPI ID cut short, or the bank's word SELF on the other side. */
private fun selfDecision(txn: ParsedTransaction, credit: Boolean, context: LedgerContext): KindDecision? {
    val counterpartyVpa = txn.counterparty?.takeIf { '@' in it }
    if (context.isOwnVpa(txn.vpa) || context.isOwnVpa(counterpartyVpa)) {
        val reason = if (credit) "Money from your own UPI ID. Not income" else "Money sent to your own UPI ID"
        return KindDecision(Kind.SELF_TRANSFER, reason, true, KindRule.SELF_NAME)
    }
    when (SelfNames.matchParty(txn.counterparty, txn.vpa, context.selfNames)) {
        NameMatch.SAME -> {
            val reason = if (credit) {
                "Money from your own name, such as an account Kanakku does not track. Not income"
            } else {
                "Money sent to your own name"
            }
            return KindDecision(Kind.SELF_TRANSFER, reason, true, KindRule.SELF_NAME)
        }
        NameMatch.INITIALS -> return KindDecision(
            Kind.SELF_TRANSFER,
            "The name looks like yours written with an initial. It could be a relative, so check it",
            false,
            KindRule.SELF_NAME,
        )
        NameMatch.NONE -> {}
    }
    if (context.isCutOwnVpa(txn.counterparty)) {
        return KindDecision(
            Kind.SELF_TRANSFER,
            "The payee is the start of your own UPI ID, which SBI cuts short. It could be someone else's UPI ID, so check it",
            false,
            KindRule.SELF_NAME,
        )
    }
    if (SelfNames.isSelfWord(txn.counterparty)) {
        return KindDecision(
            Kind.SELF_TRANSFER,
            "The bank writes SELF, meaning you, such as when you deposit your own cash. Check it if it was a payment to you",
            false,
            KindRule.SELF_NAME,
        )
    }
    return null
}

/**
 * Rule g: the other side is an account or card number, checked against your other accounts.
 * [type] is the row's own account type.
 */
private fun ownAccountDecision(
    txn: ParsedTransaction,
    credit: Boolean,
    type: AccountType,
    account: Account?,
    context: LedgerContext,
): KindDecision? {
    if (TxnHint.COUNTERPARTY_IS_ACCOUNT !in txn.hints) return null
    val printed = accountDigitsIn(txn.counterparty)
    val named = context.accounts.filter { other ->
        other.id != account?.id && other.type != AccountType.CASH && printed.any { digitsMatch(it, other.digits) }
    }
    // An account you archived is still yours, but only when no other account has the digits (decision 26).
    val own = named.filter { !it.archived }.ifEmpty { named }
    // The one account or card of yours that the digits name, or null.
    val other = own.singleOrNull()
    return when {
        // A bank debit to one of your credit cards pays the card's bill, as in rule h.
        other != null && !credit && type == AccountType.BANK_ACCOUNT && other.type == AccountType.CREDIT_CARD -> KindDecision(
            Kind.CARD_PAYMENT,
            "Paid to your ${describe(other)}. Sure once the card's side is paired",
            false,
            KindRule.OWN_ACCOUNT,
            needsPair = true,
            ownAccount = other,
        )
        other != null -> {
            val reason = if (credit) "Moved from your ${describe(other)}" else "Moved to your ${describe(other)}"
            KindDecision(Kind.SELF_TRANSFER, reason, true, KindRule.OWN_ACCOUNT, ownAccount = other)
        }
        // A bank debit whose digits fit one of your cards as well may have paid that card's bill.
        own.size > 1 && !credit && type == AccountType.BANK_ACCOUNT && own.any { it.type == AccountType.CREDIT_CARD } -> KindDecision(
            Kind.SELF_TRANSFER,
            "The other side's digits match more than one of your accounts, one of them a card. Check whether this paid the card's bill",
            false,
            KindRule.OWN_ACCOUNT,
        )
        own.size > 1 -> KindDecision(
            Kind.SELF_TRANSFER,
            "The other side's digits match more than one of your accounts",
            true,
            KindRule.OWN_ACCOUNT,
        )
        credit -> KindDecision(
            Kind.SELF_TRANSFER,
            "Money from an account or card that is not in your accounts. Taken as your own money, never income. Add the card or account to be sure",
            false,
            KindRule.OWN_ACCOUNT,
        )
        // A payment to an account that is not yours: the later rules decide.
        else -> null
    }
}

/** Words in a payee that mean a credit card bill payment. CRED is the bill-payment app. */
private val CARD_BILL_WORDS = listOf("CREDIT CARD", "CARD BILL", "CC PAYMENT", "CRED")

/** How each card issuer's name appears in a payee, for rule h. */
private val ISSUER_WORDS: Map<Bank, List<String>> = mapOf(
    Bank.ICICI to listOf("ICICI"),
    Bank.SBI to listOf("SBI CARD", "SBI CARDS", "SBICARD"),
    Bank.SLICE to listOf("SLICE"),
    Bank.JUPITER_EDGE to listOf("JUPITER", "CSB"),
    Bank.FEDERAL to listOf("FEDERAL"),
)

/**
 * Words that show a payee is an insurer sharing an issuer's name, such as ICICI Lombard or ICICI
 * Prudential (PRU for short), so rule h does not take it for the card's issuer.
 */
private val INSURER_WORDS = listOf("LOMBARD", "PRUDENTIAL", "PRU")

/**
 * The payee as rule h reads it, in [wordText] form. The UPI ID's part before "@" is read as words
 * too, so "cred.club@okexample" holds the word CRED. A UPI ID written as the counterparty loses its
 * handle the same way: the handle names the payer's bank or app, so "@okexample.slice" must not
 * read as a payment to slice.
 */
private fun payeeText(counterparty: String?, vpa: String?): String =
    wordText(withoutUpiHandles(counterparty)) + wordText(vpa?.substringBefore('@'))

/**
 * The card issuers a payee names, read as rule h reads it: "slice" names [Bank.SLICE]. Empty when
 * the payee is an insurer that shares an issuer's name, such as ICICI Lombard. [findPair] uses it
 * too, so a payment to one issuer never pairs with another issuer's card.
 */
internal fun issuersNamed(counterparty: String?, vpa: String?): Set<Bank> {
    val text = payeeText(counterparty, vpa)
    if (INSURER_WORDS.any { text.contains(" $it ") }) return emptySet()
    return ISSUER_WORDS.filterValues { words -> words.any { text.contains(" $it ") } }.keys
}

/** Rule h: a bank debit whose payee looks like a credit card bill payment. */
private fun cardBillPayeeDecision(txn: ParsedTransaction, context: LedgerContext): KindDecision? {
    val text = payeeText(txn.counterparty, txn.vpa)
    val cards = context.accounts.filter { it.type == AccountType.CREDIT_CARD }
    val printed = accountDigitsIn(txn.counterparty)
    val namesBill = CARD_BILL_WORDS.any { text.contains(" $it ") } ||
        txn.vpa?.lowercase()?.startsWith("cred.") == true
    val namesCard = cards.any { card -> printed.any { digitsMatch(it, card.digits) } }
    if (namesBill || namesCard) {
        return KindDecision(
            Kind.CARD_PAYMENT,
            "The payee looks like a credit card bill payment. Sure once the card's side is paired",
            false,
            KindRule.CARD_BILL_PAYEE,
            needsPair = true,
        )
    }
    // Only the issuer of one of your cards counts.
    val named = issuersNamed(txn.counterparty, txn.vpa)
    val issuer = cards.mapNotNull { it.bank }.distinct().firstOrNull { it in named }
    if (issuer != null) {
        return KindDecision(
            Kind.CARD_PAYMENT,
            "The payee names ${issuer.displayName}, which issued one of your credit cards. Check whether this paid the card bill",
            false,
            KindRule.CARD_BILL_PAYEE,
            needsPair = true,
        )
    }
    return null
}
