package io.github.hisham1404.kanakku.parser.templates

import io.github.hisham1404.kanakku.parser.ASCII_WORD_END
import io.github.hisham1404.kanakku.parser.ASCII_WORD_START
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Fields
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.NoticeType
import io.github.hisham1404.kanakku.parser.SmsDates
import io.github.hisham1404.kanakku.parser.Template
import io.github.hisham1404.kanakku.parser.TemplateSet
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.parserRegex

// The example above each template is made up, in the shape of a real SBI message.
// Names, amounts, references and phone numbers in them are invented. Real messages live
// only in private/.

/**
 * State Bank of India: the savings account and its debit card. SBI sends from several
 * headers (SBIUPI for UPI, CBSSBI for branch and cash entries, ATMSBI for the card and
 * ATMs, SBIINB and SBIPSG for transfers in), and all of them land in this one set.
 */
object SbiTemplates : TemplateSet(id = "sbi", bank = Bank.SBI, version = 2) {
    /** SBI's newest UPI alert cuts the payee name to this many characters. */
    private const val PAYEE_CUT = 16

    private val UPI_ID = parserRegex(P.vpa(), ignoreCase = true)

    /**
     * The UPI reference inside a branch narration: "UPI/DRC/604512398765/..." or "UPI/604512398765/REVERSAL".
     * It ends with [ASCII_WORD_END], not \b: on the phone a letter such as "à" right after the
     * reference would carry the word on (see parserRegex).
     */
    private val NOTE_UPI_REF = parserRegex("""^UPI/(?:[A-Z]+/)?(\d{12})$ASCII_WORD_END""", ignoreCase = true)

    /**
     * The UTR inside an NEFT narration, which reads NEFT*branch code (IFSC)*UTR*payer:
     * "NEFT*EXMP0004512*EXMPN26325123456*ROHAN MEHRA". The "*" after it shows the UTR is whole.
     * The branch code must have the IFSC shape (four letters, a 0, six letters or digits) and the
     * UTR 12 to 22 letters or digits with at least one digit, so a narration with a name where the
     * UTR should be, or with the two swapped, gives no reference. No real SBI NEFT narration has
     * been seen yet, so those lengths are a guess. `(?=...)` is a lookahead: it checks for a digit
     * ahead without taking it into the match.
     */
    private val NOTE_NEFT_UTR =
        parserRegex("""^NEFT\*[A-Z]{4}0[A-Z0-9]{6}\*(?=[A-Z0-9]*\d)([A-Z0-9]{12,22})\*""", ignoreCase = true)

    /**
     * The payment code a narration starts with: NEFT in "NEFT*EXMP0004512*...", NACH in "NACH DR
     * NIMBUS MF SIP". MMT (mobile money transfer) is read as IMPS, as in the ICICI set; no real SBI
     * narration with it has been seen yet. A letter may not follow the code, so a payee such as
     * "ACHARYA TUTORS" has none.
     */
    private val NOTE_CODE = parserRegex("""^(?:NEFT|IMPS|MMT|RTGS|ACH|NACH|ECS)(?![A-Z])""", ignoreCase = true)

    /**
     * Words in a narration that mean a bank charge. AMC is the annual maintenance charge; CHGS and CHRGS mean charges.
     * Each word starts and ends in ASCII, as in [NOTE_UPI_REF].
     */
    private val FEE_WORDS = parserRegex("""$ASCII_WORD_START(?:AMC|CHGS?|CHRGS?|CHARGES?|FEES?|GST)$ASCII_WORD_END""", ignoreCase = true)

    override val templates = listOf(
        // Dear UPI user A/C X4001 debited by 250.0 on date 21Nov26 trf to RIVERSIDE CAFE Refno 604512398765. If not u? call 1800000000. -SBI
        // The amount has no "Rs". The payee is cut to 16 characters, so a UPI ID there may have lost its end.
        // Some payee names end with a stray " ." or " ..", which is left out here and in the two below.
        Template(
            "upi-debit",
            """Dear UPI user A/C ${P.masked()} debited by ${P.bare()} on date ${P.date()} trf to (?<party>.+?)[ .]* Refno (?<ref>\d+)""",
        ) { f, sms ->
            transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.DEBIT, Channel.UPI, vpa = wholeUpiId(f["party"]))
        },

        // Rs120.5 debited@SBI UPI frm A/cX4001 on 21Nov26 RefNo 604512398766. If not done by u, fwd this SMS to 9000000000/Call 1800000000 or 1800000000 to block UPI
        // Phones show the "@" in different ways: "debited!SBI UPI", "debited¡SBI UPI", "debitedàSBI UPI".
        // [^A-Za-z0-9] takes all of them. \W would not: on the phone "à" counts as a letter (see parserRegex).
        Template(
            "upi-debit-short",
            """${P.money()} debited[^A-Za-z0-9]{0,2}SBI UPI frm A/c ?${P.masked()} on ${P.date()} RefNo (?<ref>\d+)""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.DEBIT, Channel.UPI) },

        // Dear SBI User, your A/c X4001-debited by Rs450.0 on 14Apr26 transfer to MANGO MART Ref No 604512398767. If not done by u, fwd this SMS to 9000000000/Call 1800000000 or 1800000000 to block UPI -SBI
        Template(
            "upi-transfer-out",
            """your A/c ${P.masked()}-debited by ${P.money()} on ${P.date()} transfer to (?<party>.+?)[ .]* Ref No (?<ref>\d+)""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.DEBIT, Channel.UPI) },

        // Dear SBI User, your A/c X4001-credited by Rs.500 on 18Aug26 transfer from KAVYA REDDY Ref No 604512398768 -SBI
        Template(
            "upi-transfer-in",
            """your A/c ${P.masked()}-credited by ${P.money()} on ${P.date()} transfer from (?<party>.+?)[ .]* Ref No (?<ref>\d+)""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.UPI) },

        // Dear SBI UPI User, ur A/cX4001 credited by Rs750 on 21Nov26 by (Ref no 604512398769)
        // This alert never names the sender.
        Template(
            "upi-credit",
            """ur A/c ?${P.masked()} credited by ${P.money()} on ${P.date()} by \(Ref no (?<ref>\d+)\)""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.UPI) },

        // Dear SBI UPI User, ur A/c X4001 credited with Rs49.50 on 21Sep26 against reversal of txn (Ref no 604512398770)
        Template(
            "upi-reversal",
            """ur A/c ?${P.masked()} credited with ${P.money()} on ${P.date()} against reversal of txn \(Ref no (?<ref>\d+)\)""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.UPI, setOf(TxnHint.REVERSAL)) },

        // Dear SBI UPI User, ur Collect Req of Rs300 to kavya.reddy@okexample (Ref No 604512398771) has been approved by Payer on 21Oct26
        // You asked someone for money and they paid, so money came in. The SMS names no account, and
        // the "credited by" alert for the same payment may arrive too; the ledger's duplicate check
        // compares the reference.
        Template(
            "upi-collect-approved",
            """ur Collect Req of ${P.money()} to ${P.vpa()} \(Ref No (?<ref>\d+)\) has been approved by Payer on ${P.date()}""",
        ) { f, sms ->
            transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.UPI, counterparty = f["vpa"])
        },

        // ROHAN MEHRA has requested Rs500 frm u on Mango Pay app. Once approved, money will be debited frm ur a/c -SBI
        Template(
            "collect-request",
            """has requested ${P.money()} frm u on .+? app\. Once approved""",
        ) { f, _ -> notice(f, NoticeType.COLLECT_REQUEST) },

        // UPI-Mandate successfully created towards NIMBUS CLOUD for Rs199.00 -SBI
        // Your UPI-Mandate is successfully cancelled towards NIMBUS CLOUD for 199.00 from A/c No.XXXXXX4001. UMN:0a1b2c3d4e5f60718293a4b5c6d7e8f9@okexample -SBI
        // UPI-Mandate successfully Revoked by NIMBUS CLOUD for Rs199.00 -SBI
        // Dear Customer, You have received a UPI-Mandate collect request from NIMBUS CLOUD for Rs.1999.00. Login into Mango Pay application to authorize. -SBI
        // Anchored on the status words, so a future mandate debit that mentions "UPI-Mandate" is not filed as a notice.
        // The amount must end its clause, before " from A/c", "-SBI", ". " or the end of the SMS, so a
        // payee named like "TEA FOR 2 CAFE" cannot lend its number to the amount. (?=...) is a lookahead:
        // it checks what comes next without taking it into the match.
        Template(
            "upi-mandate",
            """UPI-Mandate (?:(?:is )?successfully (?:created|cancelled|revoked) (?:towards|by)|collect request from) .+? for (?:Rs\.? ?)?${P.bare()}(?= from A/c|\.? ?-SBI|\. |$)(?: from A/c No[.:]? ?${P.masked()})?""",
        ) { f, _ -> notice(f, NoticeType.MANDATE) },

        // Your UPI-Mandate for Rs.199.00 is successfully created towards NIMBUS CLOUD from A/c No: XXXXXX4001. UMN:0a1b2c3d4e5f60718293a4b5c6d7e8f9@okexample. If not you, kindly report on 1800000000. -SBI
        Template(
            "upi-mandate-created",
            """UPI-Mandate for ${P.money()} is successfully created towards .+? from A/c No[.:]? ?${P.masked()}""",
        ) { f, _ -> notice(f, NoticeType.MANDATE) },

        // Dear Customer, INR 12,500.00 credited to your A/c No XX4001 on 21/11/2026 through NEFT with UTR N326260451239876 by HILLTOP BOOKS PVT LTD, INFO: /ATTN/ROHAN-SBI
        // Dear Customer, INR 52,000.00 credited to your A/c No XX4001 on 31/10/2026 through NEFT with UTR N304260451239877 by NIMBUS CLOUD SYSTEMS PVT LTD, INFO: BATCHID:0042 SALARYFOROCT26-SBI
        // The INFO text often holds the account holder's own name, so it is never kept. The
        // pattern only looks in it for the word SALARY, which marks a salary credit.
        Template(
            "neft-credit",
            """${P.money()} credited to your A/c No ${P.masked()} on ${P.date()} through NEFT with UTR (?<ref>[A-Za-z0-9]+) by (?<party>.+?), INFO:(?:.*?(?<salary>SALARY))?""",
        ) { f, sms ->
            val hints = if (f["salary"] != null) setOf(TxnHint.SALARY) else emptySet<TxnHint>()
            transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.NEFT, hints)
        },

        // Dear Customer, Your a/c no. XXXXXXXX4001 is credited by Rs.2000.00 on 21-11-26 by a/c linked to mobile 9XXXXXX000-ROHAN MEHRA (IMPS Ref no 604512398776). -SBI
        // The sender's masked mobile number is skipped; the name after it is the counterparty.
        Template(
            "imps-credit",
            """Your a/c no\. ${P.masked()} is credited by ${P.money()} on ${P.date()} by a/c linked to mobile [\dX*]+-(?<party>.+?) \(IMPS Ref no (?<ref>\d+)\)""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.IMPS) },

        // Dear Customer, transaction number 604512398778 for Rs.640.00 by SBI Debit Card X7788 done at 40011234 on 21Nov26 at 19:42:10. Your updated available balance is Rs.15230.50. If not done by you, forward this SMS to 9000000000/ call 1800000000/1800000000 to block card.
        // Dear customer, transaction number 604512398779 for Rs1150.00 by SBI Debit Card X7788 at HB123456 on 02Nov26 at 18:05:33. If not done forward this SMS to 9000000000 or call 1800000000/1800000000 to block card
        // Dear Customer, transaction number 604512398790 for USD 20.00 by SBI Debit Card X7788 done at NIMBUSCLOUD on 21Nov26 at 19:42:10. If not done by you, ...
        // SBI writes the merchant as its card terminal ID, which is kept as written. A payment in a
        // foreign currency (any three-letter code but INR) gives no rupee amount, so the transaction
        // waits in review until the statement shows what was charged. INR glued to the amount after
        // a stray "Rs.", as in "Rs.INR640.00", is neither, so that message goes to the unknown queue.
        Template(
            "card-spend",
            """transaction number (?<ref>\d+) for (?:${P.money()}|(?:Rs\.? ?)?(?<fcur>(?!INR)[A-Z]{3}) ?${P.bare("famount")}) by SBI Debit Card ${P.masked()} (?:done )?at (?<party>.+?) on ${P.date()} at ${P.time()}(?:\. Your updated available balance is ${P.money("balance")})?""",
        ) { f, sms -> transaction(f, sms, Instrument.DEBIT_CARD, Direction.DEBIT, Channel.CARD) },

        // Dear SBI Customer, Rs.2000 withdrawn at SBI ATM S1BW000123456 from A/cX4001 on 21Nov26 Transaction Number 1234. Available Balance Rs.8120.55. If not withdrawn by you, forward this SMS to 9000000000 / call 1800000000 or 1800000000 to block your card. Call 1800000000 if cash not received.
        // Dear SBI Customer, Rs.3000 withdrawn at ATM CRM04512 from A/cX4001 on 15Nov26 Transaction Number 4567. Available Balance Rs.12120.55. ...
        // Another bank's ATM shows that bank's short code before "ATM", or no code at all. The ATM ID is skipped.
        // Some end with "Download YONO SBI", an advert word, so this template must run before the advert check.
        Template(
            "atm-withdrawal",
            """${P.money()} withdrawn at (?:\S+ )?ATM \S+ from A/c ?${P.masked()} on ${P.date()} Transaction Number (?<ref>\d+)(?:\. Available Balance ${P.money("balance")})?""",
        ) { f, sms ->
            transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.DEBIT, Channel.ATM, setOf(TxnHint.ATM_WITHDRAWAL))
        },

        // Dear SBI Customer, Rs.500 debited from A/c.x4001 at SBI ATM S1BW000123457 on 21Nov26 Transaction Number 2345 failed due to technical reasons, reversal initiated. Inconvenience is regretted.
        // The money did leave the account, and comes back later as a "REVERSE ATM WDL" credit
        // (account-entry), so this is a debit, not a declined payment. No cash came out.
        Template(
            "atm-failed",
            """${P.money()} debited from A/c\.? ?${P.masked()} at (?:\S+ )?ATM \S+ on ${P.date()} Transaction Number (?<ref>\d+) failed""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.DEBIT, Channel.ATM) },

        // Dear SBI Customer, transaction dated 21-Nov-26 14:05:12 through card ending 7788 has been declined due to INSUFFICIENT FUNDS. RS.20+GST SHALL BE DEDUCTED FROM YOUR A/C
        // The SMS gives no amount for the payment; the RS.20 is the fee for the decline.
        Template(
            "card-declined",
            """transaction dated ${SmsDates.DATE} ${SmsDates.TIME} through card ending (?<digits>\d{4}) has been declined due to (?<reason>[^.]+)""",
        ) { f, _ -> BankMessage.Declined(Instrument.DEBIT_CARD, f["digits"], null, f["reason"]) },

        // Your A/C XXXXX123456 Credited INR 5,000.00 on 21/11/26 -Deposit of Cash at S1NE000123456 CDM. Avl Bal INR 25,120.55-SBI
        // CDM is a cash deposit machine. Its ID is not a counterparty.
        Template(
            "cdm-deposit",
            """Your A/?C ${P.masked()} Credited ${P.money()} on ${P.date()} ?-Deposit of Cash at \S+ CDM\.? Avl Bal ${P.money("balance")}""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.CASH_DEPOSIT) },

        // Your A/C XXXXX123456 Credited INR 2,000.00 on 21/11/26 -Deposited by Cash by SELF. Avl Bal INR 27,120.55-SBI
        // Your A/C XXXXX123456 Credited INR 3,000.00 on 22/11/26 -Deposited by Cash by ROHAN at RIVERSIDE. Avl Bal INR 30,120.55-SBI
        // Your A/C XXXXX123456 Credited INR 1,500.00 on 23/11/26 -Deposited by Cash by SELF at M.G. ROAD. Avl Bal INR 31,620.55-SBI
        // The depositor is the counterparty; a place after "at" is left out, even one with dots in it.
        Template(
            "cash-deposit",
            """Your A/?C ${P.masked()} Credited ${P.money()} on ${P.date()} ?-Deposited by Cash by (?<party>.+?)(?: at .+?)?\.? Avl Bal ${P.money("balance")}""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.CASH_DEPOSIT) },

        // Dear Customer, Cash Rs. 25,000.00 deposit in your A/c XXXXX123456 by SELF on 21/11/26 at RIVERSIDE TOWN. Avl Bal Rs 50,120.55 - SBI.
        Template(
            "branch-cash-deposit",
            """Cash ${P.money()} deposit in your A/c ${P.masked()} by (?<party>.+?) on ${P.date()}(?: at .+?)?\.? Avl Bal ${P.money("balance")}""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.CASH_DEPOSIT) },

        // Your A/C XXXXX123456 Credited INR 4,500.00 on 21/11/26 -Deposit by transfer from CITY UNIVERSITY. Avl Bal INR 9,620.55-SBI
        Template(
            "transfer-credit",
            """Your A/?C ${P.masked()} Credited ${P.money()} on ${P.date()} ?-Deposit by transfer from (?<party>.+?)\.? Avl Bal ${P.money("balance")}""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.OTHER) },

        // Your AC XXXXX123456 Credited INR 500.00 on 22/11/26 -REVERSE ATM WDL. Avl Bal INR 1,120.55.-SBI
        // Your AC XXXXX123456 Debited INR 236.00 on 21/11/26 -ATM PENDING AMC. Avl Bal INR 620.55.-SBI
        // Your AC XXXXX123456 Debited INR 5,000.00 on 05/11/26 -NACH DR NIMBUS MF SIP. Avl Bal INR 3,620.55.-SBI
        // Any other branch entry with a narration after "-". The narration is kept as the
        // counterparty, the way ICICI's Info code is, and decides the channel, hints and reference.
        Template(
            "account-entry",
            """Your A/?C ${P.masked()} (?<dir>Credited|Debited) ${P.money()} on ${P.date()} ?-(?<party>.+?)\.? Avl Bal ${P.money("balance")}""",
        ) { f, sms ->
            val note = f["party"]
            val dir = direction(f)
            transaction(
                f, sms, Instrument.BANK_ACCOUNT, dir, channelFromNote(note), hintsFromNote(note, dir),
                reference = referenceFromNote(note),
            )
        },

        // Your A/C XXXXX123456 has credit for UPI/DRC/604512398781/40011234/ of Rs 49.00 on 21/11/26. Avl Bal Rs 620.55.-SBI
        // Your A/C XXXXX123456 has credit for BY SALARY of Rs 85,000.00 on 30/09/26. Avl Bal Rs 85,620.55.-SBI
        // Your A/C XXXXX123456 has credit for NEFT*EXMP0004512*EXMPN26325123456*ROHAN MEHRA of Rs 2,500.00 on 21/11/26. Avl Bal Rs 3,130.55.-SBI
        // The narration is kept as the counterparty, without a trailing "/". A UPI narration carries
        // the UPI reference, and an NEFT one the UTR. DRC is UPI's "debit reversal confirmation": a
        // failed payment coming back. ONRF is UPI's online refund: a merchant giving money back.
        Template(
            "credit-for",
            """Your A/?C ${P.masked()} has credit for (?<party>.+?)/? of ${P.money()} on ${P.date()}\.? Avl Bal ${P.money("balance")}""",
        ) { f, sms ->
            val note = f["party"]
            transaction(
                f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, channelFromNote(note), hintsFromNote(note, Direction.CREDIT),
                reference = referenceFromNote(note),
            )
        },

        // Dear Customer, Your A/C XXXXX123456 has a debit by transfer of Rs 500.00 on 21/11/26. Avl Bal Rs 4,620.55.-SBI
        // Dear Customer, Your A/C XXXXX123456 has a credit by Cheque of Rs 25,000.00 on 21/11/26. Avl Bal Rs 29,620.55.-SBI
        // Dear Customer, Your A/C XXXXX123456 has a credit by Transfer of Rs 1,500.00 on 21/11/26 by Bank. Avl Bal Rs 6,120.55.-SBI
        Template(
            "debit-or-credit-by",
            """Your A/?C ${P.masked()} has a (?<dir>debit|credit) by (?<how>[A-Za-z]+) of ${P.money()} on ${P.date()}(?: by (?<party>.+?))?\.? Avl Bal ${P.money("balance")}""",
        ) { f, sms ->
            val channel = if (f["how"].equals("cheque", ignoreCase = true)) Channel.CHEQUE else Channel.OTHER
            transaction(f, sms, Instrument.BANK_ACCOUNT, direction(f), channel)
        },

        // Dear Customer, DBT/Govt. payment of Rs. 12,000.00 credited to your Acc No. XXXXX123456 on 21/11/26-SBI
        // The payer named before "payment" ("DBT/Govt", a government benefit) is the counterparty.
        Template(
            "payment-credit",
            """Dear Customer, (?<party>.+?)\.? payment of ${P.money()} credited to your Acc No\.? ${P.masked()} on ${P.date()}""",
        ) { f, sms -> transaction(f, sms, Instrument.BANK_ACCOUNT, Direction.CREDIT, Channel.OTHER) },

        // Dear Customer, PNR 1234567890;PA Insurance Certificate/s mailed; Premium Rs.0.45.To update nominee & policy wording visit https://www.example.in/travel
        // Travel insurance bought with a train ticket. The premium was part of the ticket price, paid
        // elsewhere, so this is a notice, not a transaction.
        Template(
            "insurance-certificate",
            """Insurance Certificate/s mailed; Premium ${P.money()}""",
        ) { f, _ -> notice(f, NoticeType.OTHER) },

        // Dear Customer, PMSBY policy is due for renewal. Please maintain sufficient balance in your A/c. To Opt-out, visit Branch OR call 1800000000 before 25th Apr-SBI
        // The yearly premium is taken from the account automatically, like a mandate about to run.
        Template(
            "insurance-renewal",
            """policy is due for renewal\. Please maintain sufficient balance""",
        ) { _, _ -> BankMessage.Notice(NoticeType.MANDATE) },

        // Dear Customer, Balance Enquiry from A/cX4001 at SBI ATM S1NB000123456 on 21Nov26. Transaction Number 3456. If not done by you, forward this SMS to 9000000000/ call 1800000000 to block your card. DOWNLOAD YONO SBI
        // Dear Customer, Avail FREE Balance Enquiry at SBI ATMs or call 1800000000. Balance Enquiry done by you for A/c.X4001 at SBI ATM S1NE000123456 on 20Nov26. Transaction Number 3457. ...
        // Their advert words ("Download", "Avail") would otherwise file them as adverts.
        Template(
            "balance-enquiry",
            """Balance Enquiry (?:from|done by you for) A/c\.? ?${P.masked()} at (?:\S+ )?ATM \S+ on ${SmsDates.DATE}""",
        ) { f, _ -> notice(f, NoticeType.BALANCE) },

        // Dear Customer, Your SBI Debit Card ending 7788 is deactivated for Domestic ECOM transactions. To activate SMS SWON ECOM 7788 to 9000000000.
        // Your SBI Debit Card ending 7788 has been blocked on 21/11/26 at 14:05 Hrs after activation of replacement EMV card ending 3321. Ticket No. L123456789012345
        // Dear Customer,Your request for Switching On ECOM service for card No:XXXX7788 is processed successfully! Reference No.:SM12345678 -SBI
        Template(
            "card-service",
            """SBI Debit Card ending (?<digits>\d{4}) (?:is (?:deactivated|not active|due for renewal)|has been blocked)\b|request for Switching (?:On|Off) .+? service for card No:? ?${P.masked("card")}""",
        ) { f, _ -> BankMessage.Notice(NoticeType.CARD_SETTINGS, f["digits"] ?: f["card"]) },

        // Dear Customer, You have successfully changed your SBI Netbanking Login password on 21/11/2026 at 10:15 AM IST. Do not share with anyone. -SBI
        // Alert!!-Dear Customer, you have permitted Nimbus Finserv to collect your SBI account details. If not, please visit Nimbus Finserv Website / App and revoke the consent. -SBI
        // Dear Customer, YONO SBI app successfully enabled for mobile banking. If not done by you please call us on 1800000000. Never share your ID or Password to anyone and never click on any link shared with you.
        // The last one says "click", an advert word, which would otherwise file it as an advert.
        Template(
            "account-service",
            """Username for login|changed your SBI Netbanking Login password|invalid login attempts|login password change after|to collect your SBI account details|SBI Rewardz UserID|YONO app is not seen active|app successfully enabled for mobile banking""",
        ) { _, _ -> BankMessage.Notice(NoticeType.ACCOUNT_SERVICE) },

        // Dear Customer, Thank you for the transaction done today at SBI 12345 branch. Please click on the given link to share your experience. https://example.in/feedback?id=1234
        // Some say "click", an advert word, which would otherwise file them as adverts. "SBI" ends
        // with ASCII_WORD_END, not \b: on the phone a letter such as "à" glued after it would carry
        // the word on (see parserRegex).
        Template(
            "feedback-request",
            """Thank you for (?:the )?(?:transaction|txn) done today at SBI$ASCII_WORD_END.*?share your experience""",
        ) { _, _ -> BankMessage.Notice(NoticeType.OTHER) },

        // Dear Customer, You never need your UPI PIN to receive money. Money is deducted from your account only when you enter your UPI PIN - Team UPI SBI
        // Safety tips and announcements that use a money word ("deducted", "sent") in passing, which
        // keeps them out of service-notice. Only the sign-off marks them, so a message with an amount
        // (NO_AMOUNT) is left to go on: it may report money that moved.
        Template(
            "bank-notice",
            """$NO_AMOUNT.*?(?:(?:- ?Team UPI SBI|- SBI Infosec Team)$|YONO Net Banking is upgrading)""",
        ) { _, _ -> BankMessage.Notice(NoticeType.OTHER) },

        // Dear Customer,you have done 3 out of 5/3 free transactions at Non-SBI ATMs in Metro/Non-Metro centers this month.Charges applicable beyond free transactions.
        serviceNotice(),
    )

    /** A payee that is a whole UPI ID, shorter than SBI's cut, so nothing is missing from its end. */
    private fun wholeUpiId(party: String?): String? =
        party?.takeIf { it.length < PAYEE_CUT && UPI_ID.matches(it) }

    /** "Debited" or "debit" in the SMS means money left the account. */
    private fun direction(f: Fields): Direction =
        if (f["dir"]?.startsWith("debit", ignoreCase = true) == true) Direction.DEBIT else Direction.CREDIT

    /** A branch narration without SBI's "BY " in front, so "BY RTGS NIMBUS CLOUD" reads like "RTGS NIMBUS CLOUD". */
    private fun narration(note: String?): String? =
        if (note != null && note.startsWith("BY ", ignoreCase = true)) note.substring(3) else note

    /**
     * How the money moved, from a branch narration such as "UPI/DRC/...", "NEFT*...", "MMT/IMPS/...",
     * "BY RTGS ...", "NACH DR ..." or "REVERSE ATM WDL". ACH, NACH and ECS are the systems that
     * mandates use, so they give AUTOPAY whichever way the money went. Money can arrive through
     * them too, such as a dividend; [hintsFromNote] tells the two apart.
     */
    private fun channelFromNote(note: String?): Channel {
        val text = narration(note)?.uppercase() ?: return Channel.OTHER
        val code = NOTE_CODE.find(text)?.value
        return when {
            text.startsWith("UPI/") -> Channel.UPI
            code == "NEFT" -> Channel.NEFT
            code == "IMPS" || code == "MMT" -> Channel.IMPS
            code == "RTGS" -> Channel.RTGS
            code == "ACH" || code == "NACH" || code == "ECS" -> Channel.AUTOPAY
            "ATM WDL" in text -> Channel.ATM
            else -> Channel.OTHER
        }
    }

    /**
     * Facts a branch narration states: a reversal, a refund, a salary, interest earned, a mandate
     * debit or a bank charge. Interest counts only on a credit and a mandate only on a debit: a
     * debit that says INTEREST, such as overdraft interest, is not interest earned, and money that
     * arrives by NACH, such as a dividend, is not a mandate debit.
     */
    private fun hintsFromNote(note: String?, direction: Direction): Set<TxnHint> {
        val text = narration(note)?.uppercase() ?: return emptySet()
        val code = NOTE_CODE.find(text)?.value
        return buildSet {
            if ("REVERS" in text || text.startsWith("UPI/DRC/")) add(TxnHint.REVERSAL)
            if (text.startsWith("UPI/ONRF/")) add(TxnHint.REFUND)
            if ("SALARY" in text) add(TxnHint.SALARY)
            if (direction == Direction.CREDIT && ("INTEREST" in text || "INT.PD" in text)) add(TxnHint.INTEREST)
            if (direction == Direction.DEBIT && (code == "ACH" || code == "NACH" || code == "ECS")) add(TxnHint.AUTOPAY)
            if (FEE_WORDS.containsMatchIn(text)) add(TxnHint.FEE)
        }
    }

    /** The reference a branch narration carries: the UPI reference, or the UTR of an NEFT transfer. Null when it has neither. */
    private fun referenceFromNote(note: String?): String? {
        val text = narration(note) ?: return null
        val match = NOTE_UPI_REF.find(text) ?: NOTE_NEFT_UTR.find(text)
        return match?.groupValues?.get(1)
    }
}
