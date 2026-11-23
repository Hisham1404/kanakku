package io.github.hisham1404.kanakku.parser

import java.time.LocalDate
import java.time.LocalTime

/** Where the money moved: a bank account, a debit card on that account, or a credit card. */
enum class Instrument { BANK_ACCOUNT, DEBIT_CARD, CREDIT_CARD }

/**
 * DEBIT means money left the account, or was spent on the card.
 * CREDIT means money arrived, or a card bill payment or refund reduced what you owe.
 */
enum class Direction { DEBIT, CREDIT }

/** How the money moved, as far as the SMS says. */
enum class Channel { UPI, CARD, NEFT, IMPS, RTGS, NETBANKING, ATM, CASH_DEPOSIT, AUTOPAY, CHEQUE, OTHER }

/** Whether the transaction date came from the SMS text or, when the SMS has none, from the time it arrived. */
enum class DateSource { SMS_TEXT, RECEIVED_TIME }

/** Facts a template can see in the wording. Later steps use them to decide the transaction's kind. */
enum class TxnHint {
    /** "refund of Rs ... credited", "refund ... processed to your credit card" */
    REFUND,
    /** "as reversal of transaction", money returned after a failed payment */
    REVERSAL,
    /** Cashback or reward credited */
    CASHBACK,
    /** "credited with salary" */
    SALARY,
    /** Interest credited */
    INTEREST,
    /** A card bill payment: "payment of INR ... received on your credit card", "repayment ... received" */
    CARD_BILL_PAYMENT,
    /** A standing instruction, autopay mandate or NACH debit */
    AUTOPAY,
    /** Cash taken out at an ATM */
    ATM_WITHDRAWAL,
    /** Bank charges, fees, GST on fees, late payment charges */
    FEE,
    /**
     * The other side is an account or card number, not a name: "Acct XXX778 credited", or the
     * card's mask "xx4001" when money moves from a credit card into the account. It may be one
     * of your own accounts or cards; the ledger checks the digits against them.
     */
    COUNTERPARTY_IS_ACCOUNT,
    /** Spent in a foreign currency */
    FOREIGN_CURRENCY,
    /** The SMS gives no amount in rupees, only a foreign amount. The rupee amount comes from the statement. */
    INR_AMOUNT_MISSING,
}

/** An amount in a currency other than rupees, in that currency's minor units (cents for USD). */
data class ForeignAmount(val currency: String, val minorUnits: Long)

/**
 * A money movement read from one SMS. Every number here comes from deterministic
 * parsing of the SMS text (CLAUDE.md rule 3). Nothing is guessed.
 *
 * @property accountDigits the account or card digits as the SMS prints them, for example
 *   "512" from "XX512", "4001" from "XX4001" or "123456" from "XXXXX123456". Banks print
 *   3, 4 or 6 digits, so match them as a suffix, never with equality.
 * @property amountPaise the rupee amount in paise, always more than zero, except when
 *   [TxnHint.INR_AMOUNT_MISSING] is set, where it is 0 until you fill it in.
 * @property counterparty the merchant or person as the SMS writes it, before any cleaning.
 * @property reference the UPI reference, RRN, UTR or transaction number, when present.
 * @property date the transaction date. When the SMS has none, it is the day the SMS arrived
 *   and [dateSource] says so.
 * @property balancePaise the account balance after the transaction, when the SMS gives it.
 * @property availableLimitPaise the card's available limit, when the SMS gives it.
 */
data class ParsedTransaction(
    val instrument: Instrument,
    val accountDigits: String?,
    val amountPaise: Long,
    val direction: Direction,
    val channel: Channel,
    val counterparty: String? = null,
    val vpa: String? = null,
    val reference: String? = null,
    val date: LocalDate,
    val dateSource: DateSource,
    val time: LocalTime? = null,
    val balancePaise: Long? = null,
    val availableLimitPaise: Long? = null,
    val foreign: ForeignAmount? = null,
    val hints: Set<TxnHint> = emptySet(),
) {
    init {
        require(amountPaise > 0 || TxnHint.INR_AMOUNT_MISSING in hints) { "Amount must be positive: $amountPaise" }
    }
}
