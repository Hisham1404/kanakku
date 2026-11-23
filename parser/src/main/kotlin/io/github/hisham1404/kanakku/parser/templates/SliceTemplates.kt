package io.github.hisham1404.kanakku.parser.templates

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.NoticeType
import io.github.hisham1404.kanakku.parser.Template
import io.github.hisham1404.kanakku.parser.TemplateSet
import io.github.hisham1404.kanakku.parser.TxnHint

// The example above each template is made up, in the shape of a real slice message.
// Names, amounts, references, links and phone numbers in them are invented. Real messages
// live only in private/.

/**
 * The slice credit card. Card and savings account messages come from the same sender IDs
 * (SLCBNK, and the older SLCEIT), so this set is tried first and only matches wording that
 * names the card. It has no catch-all last template: that would take savings account notices.
 */
object SliceCardTemplates : TemplateSet(id = "slice-card", bank = Bank.SLICE, version = 2) {

    override val templates = listOf(
        // Rs. 1,240 spent on your credit card xx4001 at RIVERSIDE CAFE on 21-Nov-26 (UPI Ref: 604512398765). Not you? Call 1800000000 - slice
        Template(
            "upi-spend",
            """${P.money()} spent on your credit card ${P.masked()} at (?<party>.+?) on ${P.date()} \(UPI Ref: (?<ref>\d+)\)""",
        ) { f, sms -> transaction(f, sms, Instrument.CREDIT_CARD, Direction.DEBIT, Channel.UPI) },

        // USD 20.00 | Rs. 1,712.40 spent on your credit card xx4001 at NIMBUS CLOUD HILLVIEW US on 14-Sep-26. Not you? Call 1800000000 - slice
        Template(
            "spend-foreign",
            """^(?<fcur>(?!INR\b)[A-Z]{3}) ${P.bare("famount")} \| ${P.money()} spent on your credit card ${P.masked()} at (?<party>.+?) on ${P.date()}""",
        ) { f, sms -> transaction(f, sms, Instrument.CREDIT_CARD, Direction.DEBIT, Channel.CARD) },

        // Your slice credit card transaction of Rs. 450 on STARLINE CINEMAS is successful. If not you, call 1800000000 - slice
        // Your slice credit card transaction of Rs. USD 9.99 on NIMBUS CLOUD is successful. If not you, call 1800000000 - slice
        // No date and no card digits: the date is the day the SMS arrived. A payment in a foreign
        // currency puts the currency code (any three letters but INR) after a stray "Rs." and gives no
        // rupee amount, so the transaction waits in review until the statement shows what was charged.
        // INR glued to the amount, as in "Rs. INR450.00", is neither, so that message goes to the
        // unknown queue.
        Template(
            "transaction-successful",
            """Your slice credit card transaction of (?:${P.money()}|(?:Rs\.? ?)?(?<fcur>(?!INR)[A-Z]{3}) ?${P.bare("famount")}) on (?<party>.+?) is successful""",
        ) { f, sms -> transaction(f, sms, Instrument.CREDIT_CARD, Direction.DEBIT, Channel.CARD) },

        // Refund of Rs. 1,200 from Urban Threads has been successfully processed to your credit card xxxx4001 - slice
        Template(
            "refund",
            """Refund of ${P.money()} from (?<party>.+?) has been (?:successfully )?processed to your credit card ${P.masked()}""",
        ) { f, sms -> transaction(f, sms, Instrument.CREDIT_CARD, Direction.CREDIT, Channel.CARD, setOf(TxnHint.REFUND)) },

        // Repayment of Rs.8,500.50 received for the slice credit card. The amount has been credited to your card account - slice
        Template(
            "repayment-received",
            """Repayment of ${P.money()} received for the slice credit card""",
        ) { f, sms ->
            transaction(f, sms, Instrument.CREDIT_CARD, Direction.CREDIT, Channel.OTHER, setOf(TxnHint.CARD_BILL_PAYMENT))
        },

        // Your repayment of Rs.2,450.75 has failed. Any amount deducted would be credited back in 5-7 days to your original source account. Please try again - slice
        // The SMS gives no reason, so the reason is the fact itself.
        Template(
            "repayment-failed",
            """Your repayment of ${P.money()} has failed""",
        ) { f, _ -> BankMessage.Declined(Instrument.CREDIT_CARD, null, f.paise("amount"), "repayment failed") },

        // Rs. 12,345 is due on your slice credit card by 5th Dec 2026. Pay now in the slice app - slice
        Template(
            "payment-due",
            """${P.money("total")} is due on your slice credit card by ${P.date("due")}""",
        ) { f, _ -> BankMessage.CardBill(null, f.paise("total"), null, f.date("due")) },

        // International online transactions have been enabled on your credit card xx4001. Not you? Call 1800000000 - slice
        // International merchant outlet (POS) transactions have been disabled on your credit card xx4001. Not you? Call 1800000000 - slice
        Template(
            "card-controls",
            """transactions have been (?:enabled|disabled) on your credit card ${P.masked()}""",
        ) { f, _ -> notice(f, NoticeType.CARD_SETTINGS) },

        // The PIN for your credit card ending in 4001 has been successfully set. For help contact 1800000000 or ... - slice
        // Your credit card has been ordered successfully. For help contact 1800000000 or ... - slice
        // Your credit card has been delivered. Set your PIN on the slice app to activate it. For help contact ... - slice
        Template(
            "card-service",
            """(?:PIN for your credit card ending in (?<digits>\d{4}) has been (?:successfully )?set|Your credit card has been (?:ordered|delivered))""",
        ) { f, _ -> notice(f, NoticeType.CARD_SETTINGS) },
    )
}

/** The slice savings account, at slice small finance bank (formerly North East Small Finance Bank, NESFB). */
object SliceBankTemplates : TemplateSet(id = "slice-bank", bank = Bank.SLICE, version = 2) {

    override val templates = listOf(
        // Rs. 1,240 sent from a/c xx3321 on 21-Nov-26 to ROHAN MEHRA (UPI Ref: 604512398767). Not you? Call 1800000000 - slice
        Template(
            "upi-debit",
            """${P.money()} sent from a/c ${P.masked()} on ${P.date()} to (?<party>.+?) \(UPI Ref: (?<ref>\d+)\)""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.DEBIT, Channel.UPI) },

        // Rs. 1,500.50 received in savings a/c xx3321 on 18-Nov-26 from credit card ending xx4001 (Txn Ref: 3f2a9c4e-7b1d-4e8a-9c2f-5d6e7f8a9b0c) - slice
        // Money moved from the slice credit card into the savings account. The other side is the card's mask.
        Template(
            "credit-from-card",
            """${P.money()} received in savings a/c ${P.masked()} on ${P.date()} from credit card ending (?<party>[X*]+\d{3,6}) \(Txn Ref: (?<ref>[a-z0-9-]+)\)""",
        ) { f, sms ->
            transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.OTHER, setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT))
        },

        // Rs. 5.25 received in a/c xx3321 on 12-Jan-26 from offer-internal (Ref: ) - slice
        // "offer-internal" is slice's own name for an offer payout. The empty "(Ref: )" gives no reference.
        Template(
            "cashback",
            """${P.money()} received in a/c ${P.masked()} on ${P.date()} from (?<party>offer-internal) \(Ref: ?(?<ref>[^)]*)\)""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.OTHER, setOf(TxnHint.CASHBACK)) },

        // Rs. 3,000 received in a/c xx3321 on 21-Jun-26 from KAVYA REDDY (UPI Ref: 604512398769) - slice(NESFB)
        // Rs. 2,500 received in slice bank account xx3321 on 14-Dec-25 from KAVYA REDDY (UPI Ref: 604512398770) - slice
        // Rs. 4,000 received in slice A/c xx3321 on 21-Aug-26 from ROHAN MEHRA via UPI (Ref ID: 604512398771). Avl. Bal. Rs. 12,450.75 - slice
        Template(
            "upi-credit",
            """${P.money()} received in (?:slice )?(?:bank account|A/c) ${P.masked()} on ${P.date()} from (?<party>.+?)(?: via UPI)? \((?:UPI Ref|Ref ID): (?<ref>\d+)\)(?:\. Avl\. Bal\. ${P.money("balance")})?""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.UPI) },

        // Rs. 2,000 is successfully added to your slice savings account. Your updated balance is Rs. 14,450.75 - slice(NESFB)
        // No date and no account digits: the date is the day the SMS arrived.
        Template(
            "money-added",
            """${P.money()} is successfully added to your slice savings account\. Your updated balance is ${P.money("balance")}""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.OTHER) },

        // MANGO MART has requested money from you on your slice app. On approving the request, Rs. 499 will be debited from your account. https://example.com/t?c=Ab12Cd3 - slice
        Template(
            "collect-request",
            """has requested money from you\b.*?${P.money()} will be debited""",
        ) { f, _ -> notice(f, NoticeType.COLLECT_REQUEST) },

        // Your Video KYC call is scheduled for today at 6:30 pm. Click here to complete now https://example.com/s?c=Xy34Zw - slice(NESFB)
        // Your savings account interest rate is now 5.5% p.a., tracking 105% of the RBI repo rate. Effective Jun 1. For help: ... - slice
        Template(
            "account-service",
            """(?:Video KYC call is scheduled|savings account interest rate is now)""",
        ) { _, _ -> BankMessage.Notice(NoticeType.ACCOUNT_SERVICE) },

        // Important! Due to a scheduled maintenance activity, debit card services will be temporarily unavailable on 25th and 26th October ... - slice
        serviceNotice(),
    )
}
