package io.github.hisham1404.kanakku.parser.templates

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.DateSource
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Fields
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.NoticeType
import io.github.hisham1404.kanakku.parser.SmsDates
import io.github.hisham1404.kanakku.parser.Template
import io.github.hisham1404.kanakku.parser.TemplateSet
import io.github.hisham1404.kanakku.parser.TxnHint

// The example above each template is made up, in the shape of a real Jupiter or CSB Bank
// message. Names, amounts, references, links and phone numbers in them are invented. Real
// messages live only in private/.

/**
 * The Jupiter Edge+ RuPay credit card, issued by CSB Bank and managed in the Jupiter app.
 *
 * The same Jupiter sender IDs also carry messages about an old Federal Bank savings account
 * opened through Jupiter, and its debit card. Kanakku does not track that account, so money
 * arriving there becomes a [NoticeType.UNTRACKED_ACCOUNT] notice, never a transaction.
 */
object JupiterEdgeCardTemplates : TemplateSet(id = "jupiter-edge-card", bank = Bank.JUPITER_EDGE, version = 2) {

    override val templates = listOf(
        // Rs.249.00 debited to your Edge CSB Bank RuPay Credit Card ending 4001 on 11/21/26, 7:42 PM - (UPI Ref no.604512398765). To dispute, call 1800000000. Thanks for using the Jupiter App.
        Template(
            "upi-spend",
            """${P.money()} debited to your Edge CSB Bank RuPay Credit Card ending (?<digits>\d{4}) on (?<month>\d{1,2})/(?<day>\d{1,2})/(?<year>\d{4}|\d{2}),? ${P.time()} - \(UPI Ref no\.? ?(?<ref>\d+)\)""",
        ) { f, sms -> withMonthFirstDate(f, transaction(f, sms, Instrument.CREDIT_CARD, Direction.DEBIT, Channel.UPI)) },

        // Your payment of Rs 640.75 for your Edge CSB Bank RuPay Credit Card was successful. Thanks for using the Jupiter app.
        Template(
            "bill-payment",
            """Your payment of ${P.money()} for your Edge CSB Bank RuPay Credit Card was successful""",
        ) { f, sms ->
            transaction(f, sms, Instrument.CREDIT_CARD, Direction.CREDIT, Channel.OTHER, setOf(TxnHint.CARD_BILL_PAYMENT))
        },

        // Your Edge CSB Bank RuPay Credit Card bill for Rs.8.50 has been generated. Tap here to track your spends and pay instantly: short.example/Ab1Cd2 Thanks for using the Jupiter app.
        Template(
            "bill-generated",
            """Your Edge CSB Bank RuPay Credit Card bill for ${P.money("total")} has been generated""",
        ) { f, _ -> BankMessage.CardBill(null, f.paise("total"), null, null) },

        // Update! INR4.5 was credited to your Federal Bank account xxxx3321 on the Jupiter app. Happy Banking!
        // Hi Rohan, ₹ 320.5 was credited to your Federal (Jupiter) account xxxx3321 on Nov 14, 2025. Happy Banking! Team Jupiter
        // The same old account is also written "Federal account" or "Jupiter account". The pattern
        // is not anchored to the start, so a greeting such as "Hi Rohan," does not stop it matching.
        Template(
            "federal-credit",
            """${P.money()} was credited to your (?:Federal(?: Bank)?(?: \(Jupiter\))?|Jupiter) account ${P.masked()}""",
        ) { f, _ -> notice(f, NoticeType.UNTRACKED_ACCOUNT) },

        // Rs.4 quarterly interest credited to your Federal Bank Savings Account XXXX3321 on Jupiter! Save it in a Pot & earn 7.25% interest p.a. short.example/Xy7Za - Jupiter
        Template(
            "federal-interest",
            """${P.money()} quarterly interest credited to your Federal Bank Savings Account ${P.masked()}""",
        ) { f, _ -> notice(f, NoticeType.UNTRACKED_ACCOUNT) },

        // You've bought Gold! 24K Gold worth INR 50 is deposited to your Gold Pot on Jupiter. Visit https://app.jupiter.money/pots/gold-pot-details/?potId=1000001 to check Gold Pot balance.
        // The Gold Pot is not an account Kanakku tracks. If a tracked account paid for the gold,
        // that account's own SMS records the payment.
        Template(
            "gold-pot",
            """Gold worth ${P.money()} is deposited to your Gold Pot""",
        ) { f, _ -> notice(f, NoticeType.UNTRACKED_ACCOUNT) },

        // Your transaction limit for your Edge+ CSB Bank Credit Card has been changed. Thanks for using the Jupiter app.
        // We received a request for linking your Edge CSB Bank RuPay Credit Card ending 4001 for UPI. If not requested by you, please reach out to us at 1800000000. Thanks for using the Jupiterapp.
        // Congratulations! UPI PIN set for your Edge CSB Bank RuPay Credit Card is successful. If not done by you, please call us at 1800000000. Thanks for using the Jupiter app.
        Template(
            "card-settings",
            """(?:transaction limit for your Edge\+? CSB Bank (?:RuPay )?Credit Card has been changed|request for linking your Edge CSB Bank RuPay Credit Card ending (?<digits>\d{4}) for UPI|(?:Card|UPI) PIN set for your Edge CSB Bank RuPay Credit Card is successful)""",
        ) { f, _ -> notice(f, NoticeType.CARD_SETTINGS) },

        // The debit card of the old Federal Bank account:
        // Important! We've activated domestic contactless usage on your Jupiter Debit Card. To manage your transaction settings, visit https://app.jupiter.money/debit-card/transaction-settings
        // Update: Your co-branded Federal Bank Debit Card on the Jupiter app has been frozen as per your request. You can unfreeze it anytime on the app ...
        // Your debit card has been blocked. If you have not ordered a new card, click here to get one https://short.example/Ab12Cd . -Jupiter
        // We've upgraded you to a Jupiter physical debit card! That means you can shop at stores and withdraw money from ATMs. ...
        Template(
            "debit-card-settings",
            """(?:activated domestic [A-Za-z]+ usage on your Jupiter Debit Card|Federal Bank Debit Card on the Jupiter app has been frozen|Your debit card has been blocked|upgraded you to a Jupiter physical debit card)""",
        ) { _, _ -> BankMessage.Notice(NoticeType.CARD_SETTINGS) },

        // Your Aadhaar number XXXX XXXX 1234 was used successfully to carry out authentication using OTP on 2026-11-20 at 10:15:30.570214683 for Credit Card by CSB Bank. ...
        // Dear Rohan, Your CKYC ID is 60451239876512 for client ID 10001XX1. For more details please call 1800000000. - CSB Bank
        // The UPI PIN is used for authorization of payment. Money will always be deducted if you input your UPI PIN. Never share your Card number, UPI PIN, CVV, OTP with anyone. ...
        // The last one says "deducted", so the service notice below would not take it.
        Template(
            "account-service",
            """(?:Your Aadhaar number [X\d ]+ was used successfully to carry out authentication|Your CKYC ID is \d+|The UPI PIN is used for authori[sz]ation of payment)""",
        ) { _, _ -> BankMessage.Notice(NoticeType.ACCOUNT_SERVICE) },

        // You have successfully completed your 1st Edge CSB Bank RuPay Credit Card transaction on UPI. If not done by you, please reach out to us at 1800000000. ...
        serviceNotice(),
    )

    /**
     * Jupiter writes card dates month first, as in the US: "11/5/26" is 5 November 2026, not
     * 11 May. [SmsDates] reads numeric dates day first, so the template captures the month,
     * day and year separately, and this reads them in the right order. When they do not make
     * a real date, the transaction keeps the day the SMS arrived, as [transaction] set it.
     */
    private fun withMonthFirstDate(f: Fields, message: BankMessage?): BankMessage? {
        val date = SmsDates.parseDate("${f["day"]}/${f["month"]}/${f["year"]}")
        if (message !is BankMessage.Transaction || date == null) return message
        return BankMessage.Transaction(message.txn.copy(date = date, dateSource = DateSource.SMS_TEXT))
    }
}
