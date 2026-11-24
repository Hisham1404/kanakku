package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Instrument

/**
 * What a ledger row is. The kind decides whether the row counts as spending (CLAUDE.md rule 6:
 * not everything is spending):
 *
 * - [SPEND] and [FEE] count as spending, and a [REFUND] takes its amount off again.
 * - [CASH_WITHDRAWAL] counts only while the setting "count cash withdrawals as spending" is on.
 *   It is on by default (see [spendline]). A refund linked to a withdrawal, such as an ATM
 *   reversal, follows the same setting, so the two always cancel out.
 * - [INCOME], [SELF_TRANSFER], [CARD_PAYMENT] and [INVESTMENT] never count: they only move money.
 */
enum class Kind {
    /** Money paid for something: a purchase, a bill, a payment to a person. Spending. */
    SPEND,

    /** Money earned or received from someone else, such as salary or interest. Not spending. */
    INCOME,

    /** Money moved between two of your own accounts, or to or from one Kanakku does not track. Not spending. */
    SELF_TRANSFER,

    /** A credit card bill paid: the bank debit and the matching card credit. Not spending. */
    CARD_PAYMENT,

    /** Money given back: a refund, the reversal of a failed payment, or cashback. Lowers spending. */
    REFUND,

    /** A bank charge, a fee or the GST on one. Spending. */
    FEE,

    /** Money put into, or taken out of, an investment: a broker, a mutual fund, NPS. Not spending. */
    INVESTMENT,

    /** Cash taken out at an ATM. Spending only while the cash setting is on. */
    CASH_WITHDRAWAL,
}

/** The three kinds of account the ledger knows. */
enum class AccountType { BANK_ACCOUNT, CREDIT_CARD, CASH }

/**
 * The account type an SMS instrument belongs to. A debit card spends from its bank account, so
 * [Instrument.DEBIT_CARD] belongs to a [AccountType.BANK_ACCOUNT].
 *
 * This is an extension property: it adds `accountType` to [Instrument] from outside the enum, so
 * `txn.instrument.accountType` reads like a field of its own.
 */
val Instrument.accountType: AccountType
    get() = when (this) {
        Instrument.BANK_ACCOUNT, Instrument.DEBIT_CARD -> AccountType.BANK_ACCOUNT
        Instrument.CREDIT_CARD -> AccountType.CREDIT_CARD
    }
