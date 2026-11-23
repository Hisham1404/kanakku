package io.github.hisham1404.kanakku.parser.templates

import io.github.hisham1404.kanakku.parser.ASCII_WORD_END
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.NoticeType
import io.github.hisham1404.kanakku.parser.SmsDates
import io.github.hisham1404.kanakku.parser.Template
import io.github.hisham1404.kanakku.parser.TemplateSet

// The example above each template is made up, in the shape of a real Federal Bank message.
// Names, amounts, references, UPI IDs, merchants and phone numbers in them are invented. Real
// messages live only in private/.

/**
 * An old Federal Bank savings account and its debit card. Federal sends their alerts from
 * the header FEDBNK.
 *
 * Kanakku does not track this account: it is not in the ledger, and money paid from it does
 * not count as spending. Its messages are still kept as evidence (CLAUDE.md rule 5: lose
 * nothing), so every template here returns a notice and none returns a transaction:
 *
 * - Money that moved in the account, by UPI, card, IMPS or a mandate, becomes a
 *   [NoticeType.UNTRACKED_ACCOUNT] notice with the amount, and with the masked account or
 *   card digits when the SMS has them.
 * - A mandate being set up becomes a [NoticeType.MANDATE] notice.
 * - A debit card being turned on or off, or made ready for use, becomes a
 *   [NoticeType.CARD_SETTINGS] notice with the card's digits.
 * - KYC, app registration, inactive-account warnings and other service messages become
 *   [NoticeType.ACCOUNT_SERVICE] notices, and [serviceNotice] files any other message with
 *   no money in it.
 *
 * A notice keeps only the amount and the digits, so the patterns do not capture the date,
 * payee or reference. They still spell out enough of each message to tell the shapes apart.
 *
 * Federal's OTPs come from another header, FEDOTP, which is on purpose not a bank header
 * (see SenderIds).
 */
object FederalBankTemplates : TemplateSet(id = "federal-bank", bank = Bank.FEDERAL, version = 2) {

    // Kotlin notes:
    // - `object` (above) makes a single shared instance. ": TemplateSet(...)" means it extends
    //   TemplateSet, and `override` fills in the template list that TemplateSet leaves abstract.
    // - """...""" is a raw string: backslashes stay as typed, so a regex needs no doubling.
    //   ${...} inside it pastes in a shared regex piece from P or SmsDates.
    // - { f, _ -> ... } after each Template(...) is its last argument, a lambda (like a
    //   JavaScript arrow function). f holds what the pattern captured; _ is the SMS, unused here.
    override val templates = listOf(
        // Rs 412.50 debited via UPI on 14-05-2024 18:22:41 to VPA rohan.m@okexample.Ref No 413512398765.Small txns?Use UPI Lite!-Federal Bank
        // Rs 1,250.00 debited from your A/c via UPI on 02-09-2023 09:41:07 to VPA mangomart@okexample.Ref No 324512398766.Small txns?Use UPI Lite!-Federal Bank
        // The most common Federal alert. It names no account.
        Template(
            "upi-debit",
            """${P.money()} debited (?:from your A/c )?via UPI on ${SmsDates.DATE} ${SmsDates.TIME} to VPA \S+""",
        ) { f, _ -> notice(f, NoticeType.UNTRACKED_ACCOUNT) },

        // Rs 2500.00 debited from your A/c using UPI on 14-05-2024 18:22:41 and VPA tanvi.n@okexample credited (UPI Ref No 413512398767)-Federal Bank
        // Rs 640 debited from your A/c using UPI on 21-03-2025 13:05:44 to VPA riversidecafe@okexample - (UPI Ref No 508012398768)-Federal Bank
        Template(
            "upi-debit-using",
            """${P.money()} debited from your A/c using UPI on ${SmsDates.DATE} ${SmsDates.TIME} (?:and|to) VPA \S+""",
        ) { f, _ -> notice(f, NoticeType.UNTRACKED_ACCOUNT) },

        // Debited Rs 1200.00 from a/c X3321 on 14Nov24 10:15 via UPI to TANVI NAIDU. Ref 431912398769.Bal Rs 5400. Not you?Call 18000000000 -Federal Bank
        // The one UPI alert that names the account.
        Template(
            "upi-debit-from-account",
            """Debited ${P.money()} from a/c ${P.masked()} on ${SmsDates.DATE} ${SmsDates.TIME} via UPI\b""",
        ) { f, _ -> notice(f, NoticeType.UNTRACKED_ACCOUNT) },

        // Rs 75.00 sent via UPI on 14-05-2024 at 18:22:41 to KAVYA VERMA.Ref:413512398770.Not you? Call 18000000000/SMS BLOCKUPI to 90000 00000 -Federal Bank
        Template(
            "upi-sent",
            """${P.money()} sent via UPI on ${SmsDates.DATE} at ${SmsDates.TIME}""",
        ) { f, _ -> notice(f, NoticeType.UNTRACKED_ACCOUNT) },

        // Rs.1850 debited by ECOM Txn using your card XX4417 at HILLTOPBOOKS on 12OCT2024 11:05:09.BAL-Rs.2.50.Call 9000000000,if not done by you-Federal Bank
        // ECOM is an online card payment. The digits are the debit card's.
        Template(
            "card-online-payment",
            """${P.money()} debited by ECOM Txn using your card ${P.masked()}""",
        ) { f, _ -> notice(f, NoticeType.UNTRACKED_ACCOUNT) },

        // Rs 20.00 credited to your A/c XX3321 via IMPS on 03SEP2025 09:12:44 IMPS Ref no 524612398771 Bal:Rs 22.50 -Federal Bank
        Template(
            "imps-credit",
            """${P.money()} credited to your A/c ${P.masked()} via IMPS\b""",
        ) { f, _ -> notice(f, NoticeType.UNTRACKED_ACCOUNT) },

        // Dear Customer, Your mandate with ref no- 9f8e7d6c5b4a39281706f5e4d3c2b1a0@okexample registered against CloudBox for Rs 130.00 successfully executed on 01-04-2024 10:00:05. TXN Ref No -409212398772- Federal Bank
        // An autopay payment ran, so money left the account: this is not a MANDATE notice.
        Template(
            "mandate-executed",
            """Your mandate with ref no- ?\S+ registered against .+? for ${P.money()} successfully executed""",
        ) { f, _ -> notice(f, NoticeType.UNTRACKED_ACCOUNT) },

        // Dear Customer, You have successfully created a mandate on CloudBox for a ASPRESENTED frequency starting from 01-03-2024 for a maximum amount of Rs 1500.00 Mandate Ref No- 9f8e7d6c5b4a39281706f5e4d3c2b1a0@okexample - Federal Bank
        // The amount is the most each payment may take. No money moved yet.
        Template(
            "mandate-created",
            """You have successfully created a mandate on .+? for a maximum amount of ${P.money()}""",
        ) { f, _ -> notice(f, NoticeType.MANDATE) },

        // Dear Customer, Your Deposit A/c XX7781 for Rs.5000 will mature on 15DEC2024. Use FedMobile/FedNet to open deposits at your convenience-Federal Bank
        // A reminder about a fixed deposit. No money moved, so it is a service notice. The digits
        // are the deposit's own, not the savings account's.
        Template(
            "deposit-maturity",
            """Your Deposit A/c ${P.masked()} for ${P.money()} will mature on""",
        ) { f, _ -> notice(f, NoticeType.ACCOUNT_SERVICE) },

        // Your debit card xx4417 is turned OFF. Enable it anytime using FedMobile/FedNet and enjoy unlimited transactions and reward points -Federal Bank
        // Hi, your debit card xx4417 is now ready for use. Enjoy reward points on every non-ATM transaction -Federal Bank
        // Card status messages, not adverts. They say "enjoy", an advert word, so serviceNotice()
        // below would leave them to be filed as adverts, which are not stored. "on" and "off" end
        // with ASCII_WORD_END, not \b: on the phone a letter such as "à" glued after them would
        // carry the word on (see parserRegex).
        Template(
            "debit-card-settings",
            """your debit card ${P.masked()} is (?:now ready for use|turned (?:on|off)$ASCII_WORD_END)""",
        ) { f, _ -> notice(f, NoticeType.CARD_SETTINGS) },

        // Hi, your account XX6604 has been inactive for a while, please initiate transactions before 20MAR2026 to enjoy seamless banking experience - Federal Bank
        // It also says "enjoy", so it needs its own template too. The digits are those of the
        // account the warning names, which need not be the old savings account.
        Template(
            "account-inactive",
            """your account ${P.masked()} has been inactive""",
        ) { f, _ -> notice(f, NoticeType.ACCOUNT_SERVICE) },

        // Dear Meera Nair, periodic KYC updation in your accounts under the Customer ID 100000001 falls due on 30-06-2025. Kindly submit KYC documents ... -Federal Bank.
        // Dear Rohan Mehra, your customer ID is due for KYC updation. Hence, your online transactions have been temporarily suspended. ... - Federal Bank
        // Dear Kavya Verma, your KYC record bearing no. 10012345678901 is registered with Central KYC Registry by us -Federal Bank
        // Dear Customer, your FedMobile registration has been initiated. If not initiated by you, please call 18000000000. Please do not share your card details/OTP/CVV to anyone -Federal Bank
        // Dear Customer, for unrestricted banking, account transactions must match your reported profile and income. Update your income in case of mismatch - Federal Bank
        Template(
            "account-service",
            """KYC updation|KYC record bearing no\.|FedMobile registration has been initiated|account transactions must match your reported profile""",
        ) { _, _ -> BankMessage.Notice(NoticeType.ACCOUNT_SERVICE) },

        // Dear Customer, your registered email ID has been updated as per your request. If not done by you, please call 18000000000 -Federal Bank
        // No real Federal message has reached this yet. It files a new service message with no money in it.
        serviceNotice(),
    )
}
