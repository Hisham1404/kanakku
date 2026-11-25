package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.ui.format.formatForeign
import io.github.hisham1404.kanakku.ui.format.groupIndian
import io.github.hisham1404.kanakku.ui.format.monthShortName
import java.time.LocalDateTime

// The sample ledger's SMS, invented in the banks' styles. Only the data sheet's values go in:
// each transaction's own amount, date, merchant and masked account digits, its sender IDs, and
// the two placeholder phone numbers. No balances, limits or reference numbers, which the data
// sheet does not give (Riverside Cafe's text is the data sheet's own, word for word). Never put
// a real message here (CLAUDE.md rule 8).

/** The data sheet's SMS for Riverside Cafe, the transaction screen's example. */
private const val RiversideSmsBody = "INR 1,385.50 spent using ICICI Bank Card XX5518 on " +
    "21-Nov-26 on RIVERSIDE CAFE. Avl Limit: INR 1,42,614.50. If not you, call 1800000000 or " +
    "SMS BLOCK 5518 to 9000000000."

/** The two placeholder phone numbers the data sheet allows. */
private const val HelpLine = "1800000000"
private const val BlockLine = "9000000000"

/**
 * The SMS behind a sample transaction, written the way its bank writes them, or null for one
 * with no SMS (a cash spend you added).
 */
internal fun sampleSms(transaction: LedgerTransaction): OriginalSms? {
    if (transaction.id == 7L) {
        return OriginalSms("VM-ICICIT", transaction.dateTime, RiversideSmsBody, "ICICI card", 3)
    }
    val paise = transaction.amountPaise
    val date = smsDate(transaction.dateTime)
    // A UPI ID stays as typed; a name is in capitals, as the banks write it.
    val payee = if ('@' in transaction.title) transaction.title else transaction.title.uppercase()
    val linkedDigits = transaction.linkedAccountLabel?.takeLast(4).orEmpty()

    // `when (x)` works like a switch on x. Its result, an SmsParts, is unpacked into four values.
    val (sender, template, version, body) = when (transaction.accountLabel) {
        IciciSavings -> {
            val amount = smsAmount(paise ?: 0)
            // `when` names every kind, so a new kind must choose its wording here (decision 6).
            val text = when (transaction.kind) {
                Kind.INCOME ->
                    "ICICI Bank Acct XX7302 credited with Rs $amount on $date by NEFT from $payee."
                Kind.SELF_TRANSFER ->
                    "ICICI Bank Acct XX7302 debited for Rs $amount on $date by IMPS to a/c " +
                        "XX$linkedDigits."
                Kind.CARD_PAYMENT ->
                    "ICICI Bank Acct XX7302 debited for Rs $amount on $date towards ICICI Bank " +
                        "Credit Card XX$linkedDigits."
                Kind.SPEND, Kind.FEE, Kind.CASH_WITHDRAWAL, Kind.INVESTMENT, Kind.REFUND ->
                    "ICICI Bank Acct XX7302 debited for Rs $amount on $date; $payee credited. " +
                        "If not you, call $HelpLine or SMS BLOCK 7302 to $BlockLine."
            }
            SmsParts("VM-ICICIT", "ICICI savings", 4, text)
        }
        IciciCard -> SmsParts(
            "VM-ICICIT", "ICICI card", 3,
            "INR ${smsAmount(paise ?: 0)} spent using ICICI Bank Card XX5518 on $date on $payee. " +
                "If not you, call $HelpLine or SMS BLOCK 5518 to $BlockLine.",
        )
        SbiSavings -> {
            val amount = smsAmount(paise ?: 0)
            val text = if (transaction.channel == PaymentChannel.Atm) {
                "Rs $amount withdrawn at SBI ATM from A/c XX2649 on $date. If not you, call $HelpLine."
            } else {
                "Rs $amount debited from A/c XX2649 on $date towards $payee."
            }
            SmsParts("VM-SBIINB", "SBI", 2, text)
        }
        SliceCard -> {
            val amount = smsAmount(paise ?: 0)
            // `when` names every kind, so a new kind must choose its wording here (decision 6).
            val text = when (transaction.kind) {
                Kind.REFUND -> {
                    val shop = transaction.title.removeSuffix(" refund").uppercase()
                    "Rs $amount refunded to your slice card XX6064 by $shop on $date."
                }
                Kind.SPEND, Kind.FEE, Kind.CASH_WITHDRAWAL,
                Kind.INCOME, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT ->
                    "Rs $amount spent on your slice card XX6064 at $payee on $date."
            }
            SmsParts("JD-SLCEIT", "slice card", 2, text)
        }
        EdgeCard -> {
            val foreign = transaction.foreign
            val amount = if (foreign != null) {
                formatForeign(foreign.currencyCode, foreign.minorUnits)
            } else {
                "INR ${smsAmount(paise ?: 0)}"
            }
            SmsParts("VK-CSBBNK", "Edge+ card", 1, "Edge+ card XX9142: $amount spent at $payee on $date.")
        }
        else -> return null
    }
    return OriginalSms(sender, transaction.dateTime, body, template, version)
}

/** The pieces of one sample SMS. */
private data class SmsParts(val sender: String, val template: String, val version: Int, val body: String)

/** An amount as the banks write it: "1,385.50", always with two decimals. */
private fun smsAmount(paise: Long): String =
    "${groupIndian((paise / 100).toString())}.${(paise % 100).toString().padStart(2, '0')}"

/** A date as the banks write it: "21-Nov-26". */
private fun smsDate(dateTime: LocalDateTime): String {
    val day = dateTime.dayOfMonth.toString().padStart(2, '0')
    val year = (dateTime.year % 100).toString().padStart(2, '0')
    return "$day-${monthShortName(dateTime.toLocalDate())}-$year"
}

/**
 * The data sheet's six unknown messages, newest first. The sheet gives a time only for today's;
 * the others' times are invented, and the screens show only their day.
 */
internal val SampleUnknownMessages: List<UnknownMessage> = listOf(
    UnknownMessage(
        id = 1,
        sender = "AX-ICICIT",
        receivedAt = LocalDateTime.of(2026, 11, 23, 7, 58),
        body = "Your a/c XX7302 is linked to mandate ref XXXXXX4410 for Rs 499.00 to be " +
            "presented on 25-11-26. To revoke, visit the app.",
    ),
    UnknownMessage(
        id = 2,
        sender = "VM-SBIINB",
        receivedAt = LocalDateTime.of(2026, 11, 21, 11, 20),
        body = "Dear Customer, cheque no 0000XX for INR 12,000.00 has been sent for clearing on " +
            "21/11/26. Status will be updated.",
    ),
    UnknownMessage(
        id = 3,
        sender = "JD-SLCEIT",
        receivedAt = LocalDateTime.of(2026, 11, 19, 16, 5),
        body = "Your slice card XX6064 limit has been updated. New available limit Rs 48,250.00. " +
            "Spend wisely!",
    ),
    UnknownMessage(
        id = 4,
        sender = "BZ-ICICIT",
        receivedAt = LocalDateTime.of(2026, 11, 17, 13, 40),
        body = "Rs 2,000.00 has been placed on hold on your a/c XX7302 for pending authorisation. " +
            "Amount will be released if not claimed.",
    ),
    UnknownMessage(
        id = 5,
        sender = "VK-CSBBNK",
        receivedAt = LocalDateTime.of(2026, 11, 15, 19, 30),
        body = "Edge+ card XX9142: international usage turned ON. If not done by you, call " +
            "1800000000.",
    ),
    UnknownMessage(
        id = 6,
        sender = "AD-SBIPSG",
        receivedAt = LocalDateTime.of(2026, 11, 11, 10, 15),
        body = "Your SBI a/c XX2649 KYC is due for update. Please visit your branch or update online.",
    ),
)
