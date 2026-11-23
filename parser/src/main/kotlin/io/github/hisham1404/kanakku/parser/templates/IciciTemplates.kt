package io.github.hisham1404.kanakku.parser.templates

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Fields
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.NoticeType
import io.github.hisham1404.kanakku.parser.Sms
import io.github.hisham1404.kanakku.parser.Template
import io.github.hisham1404.kanakku.parser.TemplateSet
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.parserRegex

// The example above each template is made up, in the shape of a real ICICI message.
// Names, amounts, references and phone numbers in them are invented. Real messages live
// only in private/.

/**
 * The ICICI Bank credit card. Its messages come from the same sender IDs as the savings
 * account, so this set is tried first and only matches wording that names the card.
 */
object IciciCardTemplates : TemplateSet(id = "icici-card", bank = Bank.ICICI, version = 2) {
    private val UPI_REF = parserRegex("""^UPI-(\d+)$""", ignoreCase = true)

    override val templates = listOf(
        // ICICI Bank Credit Card XX4001 debited for INR 99.00 on 21-Nov-26 for UPI-604512398765-RIVERSIDE CAFE. To dispute call 1800000000/SMS BLOCK 4001 to 9000000000
        Template(
            "upi-on-card",
            """ICICI Bank Credit Card ${P.masked()} debited for ${P.money()} on ${P.date()} for UPI-(?<ref>\d+)-(?<party>.*?)\.?(?: To dispute| If not you|$)""",
        ) { f, sms -> transaction(f, sms, Instrument.CREDIT_CARD, Direction.DEBIT, Channel.UPI) },

        // INR 450.00 spent using ICICI Bank Card XX4001 on 21-Nov-26 on STARLINE CINEMAS. Avl Limit: INR 54,320.00. If not you, call 1800000000
        Template(
            "card-spend-using",
            """${P.money()} spent using ICICI Bank (?:Credit )?Card ${P.masked()} on ${P.date()} on (?<party>.+?)\.? Avl (?:Limit|Lmt):? ${P.money("limit")}""",
        ) { f, sms -> cardSpend(f, sms) },

        // Rs 2,499.00 spent on ICICI Bank Card XX4001 on 14-Aug-26 at UPI-60451239876. Avl Lmt: Rs 51,821.00. To dispute, call 1800000000
        Template(
            "card-spend-at",
            """${P.money()} spent on ICICI Bank (?:Credit )?Card ${P.masked()} on ${P.date()} at (?<party>.+?)\.? Avl (?:Limit|Lmt):? ${P.money("limit")}""",
        ) { f, sms -> cardSpend(f, sms) },

        // USD 20.00 spent using ICICI Bank Card XX4001 on 21-Nov-26 on NIMBUS CLOUD. Avl Limit: INR 52,320.00.
        Template(
            "card-spend-foreign",
            """(?<fcur>(?!INR\b)[A-Z]{3}) (?<famount>\d[\d,]*(?:\.\d{1,2})?) spent (?:using|on) ICICI Bank (?:Credit )?Card ${P.masked()} on ${P.date()} (?:on|at) (?<party>.+?)\.? Avl (?:Limit|Lmt):? ${P.money("limit")}""",
        ) { f, sms -> transaction(f, sms, Instrument.CREDIT_CARD, Direction.DEBIT, Channel.CARD) },

        // Dear Customer, Payment of INR 8,500.00 has been received on your ICICI Bank Credit Card Account 4xxx4001 on 05-NOV-26.Thank you.
        // Payment of Rs 8,500.00 has been received on your ICICI Bank Credit Card XX4001 through Bharat Bill Payment System on 05-NOV-26.
        Template(
            "bill-payment-received",
            """Payment of ${P.money()} has been received (?:on|towards) your ICICI Bank Credit Card(?: Account)? \d?[X*]+(?<digits>\d{4})(?: through .+?)? on ${P.date()}""",
        ) { f, sms ->
            transaction(f, sms, Instrument.CREDIT_CARD, Direction.CREDIT, Channel.OTHER, setOf(TxnHint.CARD_BILL_PAYMENT))
        },

        // Urban Threads refund of Rs 1,200.00 credited to ICICI Bank Credit Card XX4001 on 18-AUG-26. Revised total due Rs 20,110.00, minimum due Rs .99
        Template(
            "refund",
            """^(?<party>.+?) refund of ${P.money()} (?:has been )?credited to (?:your )?ICICI Bank Credit Card ${P.masked()} on ${P.date()}""",
        ) { f, sms -> transaction(f, sms, Instrument.CREDIT_CARD, Direction.CREDIT, Channel.CARD, setOf(TxnHint.REFUND)) },

        // ICICI Bank Credit Card XX4001 Statement is sent to ab**********yz@example.com. Total of Rs 12,345.00 or minimum of Rs 620.00 is due by 02-DEC-26.
        Template(
            "statement",
            """ICICI Bank Credit Card ${P.masked()} Statement is sent to .*?Total of ${P.money("total")} or minimum of ${P.money("min")} is due by ${P.date("due")}""",
        ) { f, _ -> BankMessage.CardBill(f["digits"], f.paise("total"), f.paise("min"), f.date("due")) },

        // Dear Customer, your transaction of Rs 24,000.00 using ICICI Bank Credit Card XX4001 has been converted into EMI on 03-11-26.
        Template(
            "emi-conversion",
            """transaction of ${P.money()} using ICICI Bank Credit Card ${P.masked()} has been converted into EMI""",
        ) { f, _ -> notice(f, NoticeType.EMI_CONVERSION) },

        // We have activated Standing Instruction on ICICI Bank Credit Card 4001. Merchant: NimbusCloud, Maximum Amount: INR 2000.00, Frequency: monthly ...
        // As per your request, Standing Instruction AbCdEfGhIj on ICICI Bank Credit Card 4001 has been cancelled. Merchant: NimbusCloud, Maximum Amount: INR 2000.00 ...
        // The debit card gets the same message, with "Debit Card" in place of "Credit Card".
        Template(
            "standing-instruction",
            """Standing Instruction (?:[A-Z0-9]+ )?on ICICI Bank (?:Credit|Debit) Card (?:[X*]+)?(?<digits>\d{4})\b.*?Maximum Amount:? ${P.money()}""",
        ) { f, _ -> notice(f, NoticeType.MANDATE) },

        // We have applied Usage Settings on ICICI Bank Credit Card XX4001. Log in to iMobile Pay to view them.
        // Your ICICI Bank Credit Card PIN has been successfully generated through iMobile.
        Template(
            "card-service",
            """(?:usage settings|ICICI Bank (?:Credit |Debit )?Card PIN|Debit Card PIN has been|features and charges of your ICICI Bank|ICICI Bank (?:Credit |Debit )?Card (?:[X*]+\d{4} )?(?:has been|is) (?:blocked|activated|hotlisted|unblocked|dispatched|delivered))""",
        ) { _, _ -> BankMessage.Notice(NoticeType.CARD_SETTINGS) },
    )

    /** A card purchase. ICICI writes a UPI payment's reference where the merchant would be ("at UPI-123..."). */
    private fun cardSpend(f: Fields, sms: Sms): BankMessage? {
        val upiRef = f["party"]?.let { UPI_REF.matchEntire(it)?.groupValues?.get(1) }
        return if (upiRef != null) {
            transaction(f, sms, Instrument.CREDIT_CARD, Direction.DEBIT, Channel.UPI, counterparty = null, reference = upiRef)
        } else {
            transaction(f, sms, Instrument.CREDIT_CARD, Direction.DEBIT, Channel.CARD)
        }
    }
}

/** The ICICI Bank savings account and its debit card. */
object IciciBankTemplates : TemplateSet(id = "icici-bank", bank = Bank.ICICI, version = 2) {

    override val templates = listOf(
        // ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; ROHAN MEHRA credited. UPI:604512398765. Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000.
        Template(
            "upi-debit",
            """ICICI Bank Acct ${P.masked()} debited for ${P.money()} on ${P.date()}; (?<party>.+?) credited\.? ?UPI:\s?(?<ref>\d+)""",
        ) { f, sms ->
            val vpa = f["party"]?.takeIf { '@' in it }
            transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.DEBIT, Channel.UPI, vpa = vpa)
        },

        // ICICI Bank Acct XXX512 debited with INR 25,000.00 on 20-Oct-26. Acct XXX778 credited.UPI:604512398767.Call 1800000000 for dispute ...
        Template(
            "upi-to-account",
            """ICICI Bank Acct ${P.masked()} debited with ${P.money()} on ${P.date()}\.? ?Acct (?<party>[X*]+\d{3,6}) credited\.? ?UPI:\s?(?<ref>\d+)""",
        ) { f, sms ->
            transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.DEBIT, Channel.UPI, setOf(TxnHint.COUNTERPARTY_IS_ACCOUNT))
        },

        // Dear Customer, Acct XX512 is credited with Rs 3,000.00 on 21-Nov-26 from KAVYA REDDY. UPI:604512398768-ICICI Bank.
        Template(
            "upi-credit",
            """Acct ${P.masked()} is credited with ${P.money()} on ${P.date()} from (?<party>.+?)\.? ?UPI:\s?(?<ref>\d+)""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.UPI) },

        // Dear Customer, your ICICI Bank Account XXX512 has been credited with Rs 49.00 on 21-Nov-26 as reversal of transaction with UPI: 604512398769.
        Template(
            "upi-reversal",
            """ICICI Bank Acc(?:t|ount)? ${P.masked()} has been credited with ${P.money()} on ${P.date()} as reversal of transaction with UPI:?\s?(?<ref>\d+)""",
        ) { f, sms ->
            transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.UPI, setOf(TxnHint.REVERSAL), counterparty = null)
        },

        // ICICI Bank Acc XX512 is credited with salary of Rs. 85,000.00 on 30-Sep-26. Info: INF*INFT*123456. The Avl Bal Rs. 1,02,000.00.
        Template(
            "salary-credit",
            """ICICI Bank Acc(?:t|ount)? ${P.masked()} is credited with salary of ${P.money()} on ${P.date()}\.?(?: ?Info:? ?(?<party>\S+?)\.)?(?: The)? Avl Bal:? ${P.money("balance")}""",
        ) { f, sms ->
            transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, channelFromInfo(f["party"]), setOf(TxnHint.SALARY))
        },

        // ICICI Bank Acc XX512 debited Rs. 2,150.00 on 18-Nov-26 InfoBIL*INFT*AB12.Avl Bal Rs. 40,120.55.To dispute call 1800000000 ...
        // ICICI Bank Acc XX512 debited Rs. 2,000.00 on 09-Sep-26 NFS*CASH WDL*. Avb Bal Rs. 6,120.55. To dispute Call 1800000000 ...
        Template(
            "debit-with-info",
            """ICICI Bank Acc(?:t|ount)? ${P.masked()} debited ${P.money()} on ${P.date()} ?(?:Info:? ?)?(?<party>.+?)\.? ?Av[lb] Bal:? ${P.money("balance")}""",
        ) { f, sms ->
            transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.DEBIT, channelFromInfo(f["party"]), hintsFromInfo(f["party"], Direction.DEBIT))
        },

        // ICICI Bank Account XX512 credited:Rs. 12,000.00 on 19-Nov-26. Info INF*INFT*123456789012*Rent*. Available Balance is Rs. 52,120.55.
        Template(
            "credit-with-info",
            """ICICI Bank Acc(?:t|ount)? ${P.masked()} (?:is )?credited:? ?${P.money()} on ${P.date()}\.? ?Info:? ?(?<party>.+?)\.? ?(?:The )?(?:Avl|Avb|Available) Bal(?:ance)?(?: is)?:? ${P.money("balance")}""",
        ) { f, sms ->
            transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, channelFromInfo(f["party"]), hintsFromInfo(f["party"], Direction.CREDIT))
        },

        // Rs 199.00 debited from ICICI Bank Savings Account XX512 on 14-Sep-26 towards NimbusCloud for UPI Mandate AutoPay Retrieval Ref No.604512398772
        // Rs 199.00 successfully debited from ICICI Bank XX512 on 14-Nov-26 towards NimbusCloud via UPI AutoPay mandate . RRN: 604512398773
        Template(
            "autopay-debit",
            """${P.money()} (?:successfully )?debited from ICICI Bank (?:Savings )?(?:Acc(?:t|ount)? )?${P.masked()} on ${P.date()} towards (?<party>.+?) (?:for|via) UPI (?:Mandate )?AutoPay\b.*?(?:Ref No|RRN)[.:]?\s?(?<ref>\d+)""",
        ) { f, sms ->
            transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.DEBIT, Channel.UPI, setOf(TxnHint.AUTOPAY))
        },

        // Rs. 149.00 debited from ICICI Bank Acc XX512 on 14-Oct-26 VSI*HILLTOPBOOKS. Bal Rs. 8,120.00. If not you call 1800000000 ...
        Template(
            "debit-from-account",
            """${P.money()} debited from ICICI Bank (?:Savings )?Acc(?:t|ount)? ${P.masked()} on ${P.date()} (?<party>.+?)\.? ?(?:Avl )?Bal:? ${P.money("balance")}""",
        ) { f, sms ->
            transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.DEBIT, channelFromInfo(f["party"]), hintsFromInfo(f["party"], Direction.DEBIT))
        },

        // Transaction of INR 1,500.00 on your ICICI Bank Debit Card XX7788 was declined due to incorrect PIN. Visit the iMobile app to set a new PIN.
        Template(
            "declined",
            """Transaction of ${P.money()} on your ICICI Bank (?<instr>Debit|Credit) Card ${P.masked()} (?:was|has been) declined(?: due to (?<reason>[^.]+))?""",
        ) { f, _ ->
            BankMessage.Declined(cardType(f), f["digits"], f.paise("amount"), f["reason"])
        },

        // Rs 1,250.00 transaction is declined, as domestic online transaction for ICICI Bank Credit Card XX4001 is disabled. Enable it in the iMobile app.
        // Txn of INR 1,250.00 was declined as domestic/international transactions are disabled on your ICICI Bank Debit Card XX7788. Enable them in the iMobile app.
        Template(
            "declined-disabled",
            """(?:(?:Transaction|Txn) of )?${P.money()}(?: transaction)? (?:was|is|has been) declined,? as (?<reason>.+?) (?:for|on) (?:your )?ICICI Bank (?<instr>Debit|Credit) Card ${P.masked()}""",
        ) { f, _ ->
            BankMessage.Declined(cardType(f), f["digits"], f.paise("amount"), f["reason"])
        },

        // A One-time payment of Rs 4,500.00 has been successfully scheduled to on 10-May-2026-ICICI Bank.
        Template(
            "payment-scheduled",
            """One-time payment of ${P.money()} has been (?:successfully )?scheduled""",
        ) { f, _ -> notice(f, NoticeType.MANDATE) },

        // Your AutoPay mandate with ASPRESENTED is successfully created towards NimbusCloud from 20-Nov-26 to 20-Nov-31 for Rs 2000.00, RRN 604512398770-ICICI Bank.
        // Dear Customer, your AutoPay mandate is successfully revoked towards NimbusCloud for Rs 2000.00, RRN 604512398771-ICICI Bank.
        Template(
            "autopay-mandate",
            """AutoPay mandate\b.*?\b(?:created|revoked|modified|paused|resumed|cancelled|updated)\b.*?for ${P.money()}""",
        ) { f, _ -> notice(f, NoticeType.MANDATE) },

        // Dear Customer, your cooling period limit is Rs 5000, for the first 24 hours. Do not share UPI PIN with anyone-ICICI Bank.
        // Congratulations on activating ICICI Bank iMobile! As a security measure, txn limit for first 24 hours is Rs 10,000.
        // Dispatched: Cheque Book for ICICI Bank Account XX512 sent by Speed Post, AWB EK246813579IN on 12-OCT-26.
        Template(
            "account-service",
            """(?:Google Pay registration|registration for (?:Google Pay|ICICI Bank iMobile)|cooling period|You have nominated|for opening ICICI Bank|biometric authentication|Lite services|activating ICICI Bank iMobile|ICICI Bank Savings Acc(?:ount)? (?:opening|Application)|^Dispatched:)""",
        ) { _, _ -> BankMessage.Notice(NoticeType.ACCOUNT_SERVICE) },

        // PAN updated for ICICI Bank Acc. Check details on iMobile Pay, Net Banking or visit any Branch.
        serviceNotice(),
    )

    /** "Debit" or "Credit" in "ICICI Bank Debit Card", as an instrument. */
    private fun cardType(f: Fields): Instrument =
        if (f["instr"].equals("credit", ignoreCase = true)) Instrument.CREDIT_CARD else Instrument.DEBIT_CARD

    /** ICICI's "Info" field starts with a code that says how the money moved, such as UPI/, NEFT-, BIL*, VSI*. */
    private fun channelFromInfo(info: String?): Channel {
        val code = info?.uppercase()?.trimStart() ?: return Channel.OTHER
        return when {
            code.startsWith("UPI") -> Channel.UPI
            code.startsWith("NEFT") -> Channel.NEFT
            code.startsWith("IMPS") || code.startsWith("MMT") -> Channel.IMPS
            code.startsWith("RTGS") -> Channel.RTGS
            code.startsWith("ATM") || code.startsWith("NWD") || code.startsWith("NFS") -> Channel.ATM
            code.startsWith("ACH") || code.startsWith("NACH") || code.startsWith("ECS") || code.startsWith("SI") -> Channel.AUTOPAY
            code.startsWith("VSI") || code.startsWith("VIN") || code.startsWith("MCI") || code.startsWith("MCD") ||
                code.startsWith("RPY") || code.startsWith("POS") || code.startsWith("PCD") -> Channel.CARD
            code.startsWith("BIL") || code.startsWith("INF") || code.startsWith("NET") -> Channel.NETBANKING
            code.startsWith("CASH") || code.startsWith("CDM") -> Channel.CASH_DEPOSIT
            else -> Channel.OTHER
        }
    }

    /**
     * Facts an Info code states. Interest counts only on a credit and a mandate only on a debit:
     * money that arrives by ACH, such as a dividend, is not a mandate debit, though its channel
     * ([channelFromInfo]) is still AUTOPAY.
     */
    private fun hintsFromInfo(info: String?, direction: Direction): Set<TxnHint> {
        val code = info?.uppercase() ?: return emptySet()
        return buildSet {
            if (code.startsWith("ATM") || code.startsWith("NWD") || code.startsWith("NFS")) add(TxnHint.ATM_WITHDRAWAL)
            if (direction == Direction.DEBIT && (code.startsWith("ACH") || code.startsWith("NACH") || code.startsWith("ECS"))) {
                add(TxnHint.AUTOPAY)
            }
            if (direction == Direction.CREDIT && ("INT.PD" in code || "INTEREST" in code)) add(TxnHint.INTEREST)
            if ("CHRG" in code || "CHARGE" in code || " FEE" in code || "GST" in code) add(TxnHint.FEE)
        }
    }
}
