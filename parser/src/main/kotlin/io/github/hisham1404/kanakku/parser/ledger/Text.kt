package io.github.hisham1404.kanakku.parser.ledger

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// Small text helpers shared by the ledger rules. They check characters one by one instead of
// using regular expressions, so the phone and the laptop read them exactly the same way (see
// parserRegex for why patterns can differ between the two).

/**
 * [text] in capitals, with every character that is not an ASCII letter or digit turned into a
 * space, runs of spaces squeezed, and one space at each end: "Zerodha Broking Ltd." becomes
 * " ZERODHA BROKING LTD ". The spaces at the ends let a caller look for a whole word with
 * `contains(" WORD ")`, or for a word start with `contains(" WORD")`.
 */
internal fun wordText(text: String?): String {
    val out = StringBuilder(" ")
    for (ch in text.orEmpty().uppercase()) {
        if (ch in 'A'..'Z' || ch in '0'..'9') {
            out.append(ch)
        } else if (out.last() != ' ') {
            out.append(' ')
        }
    }
    if (out.last() != ' ') out.append(' ')
    return out.toString()
}

/** The words of [text] as [wordText] finds them: "Mr. Rohan  Mehra" gives [MR, ROHAN, MEHRA]. */
internal fun words(text: String?): List<String> = wordText(text).split(' ').filter { it.isNotEmpty() }

/**
 * [text] with the handle cut off every UPI ID in it, so a rule reads only the name part:
 * "hilltopbooks@okexample" gives "hilltopbooks", and "PAID TO kavya@okex" gives "PAID TO kavya".
 * A handle is the bank's part after the @, and its letters (such as SLICE or ICICI) must not
 * count as a word of the payee's name.
 */
internal fun withoutUpiHandles(text: String?): String? =
    text?.split(' ')?.joinToString(" ") { piece -> piece.substringBefore('@') }

/** Every run of ASCII digits in [text]: "XX4001 on 12" gives [4001, 12]. */
internal fun digitRuns(text: String?): List<String> {
    val runs = mutableListOf<String>()
    val current = StringBuilder()
    for (ch in text.orEmpty()) {
        if (ch in '0'..'9') {
            current.append(ch)
        } else if (current.isNotEmpty()) {
            runs += current.toString()
            current.clear()
        }
    }
    if (current.isNotEmpty()) runs += current.toString()
    return runs
}

/**
 * The runs of 3 to 6 digits in [text], the lengths banks print for account and card endings:
 * "XXX778" gives [778]. A longer run, such as a 12-digit reference, is left out.
 */
internal fun accountDigitsIn(text: String?): List<String> = digitRuns(text).filter { it.length in 3..6 }

/** True for 3 to 6 ASCII digits, the way account and card endings are written. */
internal fun isLastDigits(text: String): Boolean = text.length in 3..6 && text.all { it in '0'..'9' }

/** [text] in capitals without its spaces, or null when nothing is left. "Riverside  Cafe" gives "RIVERSIDECAFE". */
internal fun squashed(text: String?): String? = text?.uppercase()?.filter { it != ' ' }?.takeIf { it.isNotEmpty() }

/** The shortest whole description of an account for a sentence: "card ending 4001", or its name when no digits are on file. */
internal fun describe(account: Account): String {
    val what = when (account.type) {
        AccountType.CREDIT_CARD -> "card"
        AccountType.BANK_ACCOUNT -> "account"
        AccountType.CASH -> "cash"
    }
    return if (account.digits != null) "$what ending ${account.digits}" else "$what ${account.name}"
}

/** Dates in reasons, such as "5 Nov 2026". */
internal val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/** [date] as reasons write it, such as "5 Nov 2026". */
internal fun day(date: LocalDate): String = date.format(DAY_FORMAT)

/**
 * Paise as rupees, grouped the Indian way, for reasons shown to you: a little over twelve
 * lakh rupees prints as "₹12,34,567.89", and 1250 paise as "₹12.50". The sign is dropped; the
 * sentence around it says which way the money went.
 */
fun formatRupees(paise: Long): String {
    val whole = kotlin.math.abs(paise)
    val rupees = (whole / 100).toString()
    val fraction = (whole % 100).toString().padStart(2, '0')
    // Indian grouping: the last three digits, then groups of two ("12,34,567").
    val grouped = if (rupees.length <= 3) {
        rupees
    } else {
        rupees.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + rupees.takeLast(3)
    }
    return "₹$grouped.$fraction"
}

/** Like [formatRupees], but with a minus sign below zero, for a total that refunds can push under nothing: "-₹1,200.00". */
internal fun signedRupees(paise: Long): String = (if (paise < 0) "-" else "") + formatRupees(paise)
