package io.github.hisham1404.kanakku.parser.categories

import io.github.hisham1404.kanakku.parser.Channel

// Merchant cleaning reads names character by character instead of with regular expressions, so
// the phone and the laptop clean every name exactly the same way (see parserRegex for why
// patterns can differ between the two).

/**
 * A payee made comparable: what the categoriser looks up, and what screens show. The raw
 * counterparty and UPI ID stay on the transaction exactly as the SMS wrote them; this holds only
 * keys computed from them.
 *
 * @property key the merchant key: capital letters A to Z and single spaces, such as
 *   "RIVERSIDE CAFE", so the same merchant gets the same key whichever bank wrote it. Null when
 *   nothing usable is left, such as for a reference number alone, or a shop's QR code with no
 *   name beside it.
 * @property displayName the key in title case, such as "Riverside Cafe". Null with no key.
 * @property upiId the payee's UPI ID in lower case, such as "riversidecafe@okexample", from the
 *   parsed UPI ID or from a counterparty that is itself a UPI ID. The correction memory looks it
 *   up first. Null when there is none.
 * @property isPerson true when the payee looks like a person rather than a business (see
 *   [cleanMerchant]).
 */
data class CleanMerchant(
    val key: String?,
    val displayName: String?,
    val upiId: String?,
    val isPerson: Boolean,
)

/**
 * Cleans a parsed payee: step 1, "Normalise", of the categorisation pipeline in
 * docs/research/on-device-ai.md.
 *
 * - A UPI ID is split at the "@". The part after it names the payer's app or bank and is ignored.
 *   The part before it often names the merchant: "riversidecafe@okexample" gives RIVERSIDECAFE and
 *   "rohan.mehra@okexample" gives ROHAN MEHRA. A counterparty that is itself a UPI ID, as ICICI and
 *   SBI sometimes print it, counts as the UPI ID, even when SBI has cut its end off.
 * - A merchant QR code's UPI ID names no one: it starts like "paytmqr" or "bharatpe" (see
 *   [MerchantWords.QR_PREFIXES]), or is a "q" and digits. The name then comes from the
 *   counterparty only.
 * - Otherwise the counterparty gives the name, and the UPI ID gives it only when the counterparty
 *   has none. The name is cleaned by [merchantKey].
 *
 * The payee looks like a person when nothing shows a business and either the UPI ID is a 10-digit
 * mobile number or the name has 2 to 4 words. What shows a business: a merchant QR code, a UPI
 * handle in [merchantHandles], a card, autopay or ATM payment ([channel]), a payment-processor marker
 * such as "PAY*" or a legal suffix such as "LTD" in the name, or a word such as STORES or CAFE
 * ([MerchantWords.BUSINESS_WORDS]). Many well-known businesses have two-word names with none of
 * these, which is why the categoriser checks the dictionary before it calls anyone a person. A
 * bank's own narration, such as "INTEREST ON OD AC", is not a person's name either (see
 * [MerchantWords.NARRATION_WORDS]).
 *
 * On a card or autopay payment, a country code after a merchant's name is dropped even when it
 * leaves one word, as [merchantKey] does: "NIMBUS DE" gives NIMBUS. On any other payment it stays,
 * because the code may be a person's surname: "NIMBUS DE" stays NIMBUS DE.
 *
 * @param channel how the money moved, when known. A card, autopay or ATM payment always goes to a business.
 * @param merchantHandles UPI handles (the part after "@") that only businesses use. Empty unless
 *   the app passes some.
 */
fun cleanMerchant(
    counterparty: String?,
    vpa: String?,
    channel: Channel? = null,
    merchantHandles: Set<String> = emptySet(),
): CleanMerchant {
    val counterpartyUpiId = upiIdIn(counterparty)
    val upiId = upiIdIn(vpa) ?: counterpartyUpiId
    val beforeAt = upiId?.substringBefore('@')
    val handle = upiId?.substringAfter('@')
    val qrCode = beforeAt != null && isMerchantQr(beforeAt)
    val businessHandle = handle != null && merchantHandles.any { it.trim().equals(handle, ignoreCase = true) }
    val mobileNumber = beforeAt != null && isMobileNumber(beforeAt)
    val cardStatement = channel == Channel.CARD || channel == Channel.AUTOPAY

    // The counterparty names the payee, unless it is only the UPI ID again.
    val fromCounterparty =
        if (counterparty != null && counterpartyUpiId == null) cleanName(counterparty, keepLoneCountryCode = !cardStatement) else null
    val fromUpiId = if (beforeAt != null && !qrCode && !mobileNumber) cleanName(beforeAt, keepLoneCountryCode = !cardStatement) else null
    val name = fromCounterparty?.takeIf { it.words.isNotEmpty() } ?: fromUpiId?.takeIf { it.words.isNotEmpty() }

    val key = name?.words?.joinToString(" ")
    val business = qrCode || businessHandle || cardStatement || channel == Channel.ATM ||
        fromCounterparty?.businessSign == true || name?.businessSign == true ||
        name?.words?.any { it in MerchantWords.BUSINESS_WORDS } == true
    val personName = name != null && name.words.size in 2..4 && name.words.none { it in MerchantWords.NARRATION_WORDS }
    return CleanMerchant(
        key = key,
        displayName = key?.let(::titleCase),
        upiId = upiId,
        isPerson = !business && (mobileNumber || personName),
    )
}

/**
 * The merchant key of one name, or null when nothing usable is left. The dictionary's names and
 * aliases are cleaned the same way, so they compare with payees directly.
 *
 * - Capitals A to Z only. Anything else splits words, except apostrophes, which are dropped, so
 *   "Kavya's" reads KAVYAS. Letters outside A to Z, such as names in an Indian script, are dropped.
 * - A UPI ID inside the name loses its "@" and everything after it.
 * - A word that is mostly digits, such as a reference, a phone number or a masked account like
 *   XX512, is dropped. Digits inside a word split it: "MANGO2MART" gives MANGO and MART.
 * - A narration split by "/" keeps only one part. In the five-part forms banks write in a fixed
 *   order, it is the name's place: the 4th part of "UPI/DR/<reference>/ROHAN MEHRA/<bank code>" (UPI/CR
 *   for money in) and the 5th of "MMT/IMPS/<reference>/<remark>/ROHAN MEHRA", so a short name such as
 *   OYO is not lost to a longer bank code or remark. When that place is empty or holds only digits,
 *   there is no key: the bank code is not a name. Otherwise it is the part with the most letters
 *   once the rest of these steps have run.
 * - Payment words and titles (UPI, NEFT, IMPS, TO, MR ...) and payment-processor markers (PAY, RAZ,
 *   POS, VSI ...) are dropped from the start.
 * - Legal suffixes (PVT, LTD, LIMITED, LLP, INC, CO ..., also cut short as PRIVA or LIM) are dropped
 *   from the end, and so are places (INDIA, country codes such as US, and large Indian cities) as
 *   long as at least 4 letters are left, so "AIR INDIA" keeps its INDIA, and something other than
 *   business words is left, so "HOTEL SURAT" keeps its SURAT. At least one word is left.
 * - A part made only of words that say what happened to a payment, such as REVERSAL or REFUND
 *   ([MerchantWords.STATUS_WORDS]), names no payee, so "UPI/<reference>/REVERSAL" has no key.
 *
 * "PAY*RIVERSIDE CAFE PVT LTD PUNE IN" gives RIVERSIDE CAFE. See [MerchantWords] for every list.
 */
fun merchantKey(name: String?): String? = name?.let { cleanName(it).words.joinToString(" ").ifEmpty { null } }

/**
 * [text] in the letters a merchant key is made of, without spaces: capitals A to Z, apostrophes
 * dropped and words that are mostly digits left out, as in [merchantKey], but with no word lists
 * applied. "Mango 24x7" gives MANGO, as the key of "MANGO 24X7 MART" holds MANGO and not 24X7. A
 * rule's merchant pattern is compared in this form (see [CategoryRule]).
 */
internal fun keyLetters(text: String): String = wordsOf(text).joinToString("")

/**
 * The word lists that [cleanMerchant] and [merchantKey] use, kept here in one place as data, like
 * [io.github.hisham1404.kanakku.parser.ledger.InvestmentPayees]. Every word is in capitals, except
 * [QR_PREFIXES], which match the lower-case part of a UPI ID before the "@".
 *
 * An `object` is a single shared instance, like a module-level constant in JavaScript.
 */
object MerchantWords {
    /** Payment words and titles, dropped from the start of a name. They say nothing about the payee. */
    val LEADING_NOISE: Set<String> = setOf(
        "UPI", "NEFT", "IMPS", "RTGS", "MMT", "NACH", "ACH", "ECS", "NFS", "INF", "INFT", "TRF", "TRANSFER",
        "TO", "BY", "FROM", "DR", "CR", "DRC", "ONRF", "SI", "WWW",
        "MR", "MRS", "MS", "MISS", "SHRI", "SMT",
    )

    /**
     * Payment-processor and card-network markers, dropped from the start of a name: "PAY*", "RAZ*",
     * "RZP", "PYU*", "POS", "BIL*", "IND*", "VPS", "VSI", "MCI" and similar. A sign of a business.
     */
    val PROCESSOR_MARKERS: Set<String> = setOf(
        "PAY", "RAZ", "RZP", "PYU", "PAYU", "POS", "BIL", "BBPS", "IND", "VPS", "VSI", "MCI", "CCA", "ECOM",
    )

    /**
     * Legal suffixes, dropped from the end of a name, including the cut-off forms card statements
     * print when a name is too long ("PRIVA", "LIMI"). A sign of a business.
     */
    val LEGAL_SUFFIXES: Set<String> = setOf(
        "PVT", "PVTLTD", "PRIVATE", "PRIVAT", "PRIVA", "PRIV", "PRI",
        "LTD", "LT", "LIMITED", "LIMITE", "LIMIT", "LIMI", "LIM",
        "LLP", "INC", "CO", "PLC", "LLC", "AB", "BV", "GMBH", "PTE",
    )

    /** Joining words dropped from the end once what followed them is gone: "LIC OF INDIA" becomes LIC. */
    val TRAILING_JOINERS: Set<String> = setOf("OF")

    /**
     * Places dropped from the end of a name while at least 4 letters are left, and not only business
     * words: India, the country codes card statements print after a foreign merchant (the entries of
     * 2 or 3 letters), and large Indian cities.
     */
    val PLACES: Set<String> = setOf(
        "INDIA", "IN", "IND", "US", "USA", "UK", "GB", "GBR", "IE", "IRL", "NL", "NLD", "SG", "SGP", "LU", "LUX",
        "AE", "ARE", "HK", "HKG", "AU", "AUS", "CA", "CAN", "DE", "DEU", "SE", "SWE", "FR", "FRA", "JP", "JPN",
        "MUMBAI", "BOMBAY", "THANE", "DELHI", "NOIDA", "GURGAON", "GURUGRAM", "GHAZIABAD", "FARIDABAD",
        "BANGALORE", "BENGALURU", "HYDERABAD", "SECUNDERABAD", "CHENNAI", "MADRAS", "KOLKATA", "CALCUTTA",
        "PUNE", "AHMEDABAD", "SURAT", "VADODARA", "JAIPUR", "LUCKNOW", "KANPUR", "NAGPUR", "INDORE", "BHOPAL",
        "PATNA", "CHANDIGARH", "LUDHIANA", "COIMBATORE", "MADURAI", "MYSORE", "MYSURU", "MANGALORE", "MANGALURU",
        "VISAKHAPATNAM", "VIJAYAWADA", "BHUBANESWAR", "KOCHI", "COCHIN", "ERNAKULAM", "TRIVANDRUM",
        "THIRUVANANTHAPURAM", "KOZHIKODE", "CALICUT", "THRISSUR", "KOLLAM", "KANNUR",
    )

    /** Places written as two words, dropped from the end like [PLACES]. */
    val TWO_WORD_PLACES: Set<String> = setOf("NEW DELHI", "NAVI MUMBAI")

    /**
     * Words that say what happened to a payment, not who was paid. A narration part made only of
     * them, such as the REVERSAL in "UPI/<reference>/REVERSAL", names no payee.
     */
    val STATUS_WORDS: Set<String> = setOf(
        "REVERSAL", "REVERSED", "REVERSE", "REFUND", "REFUNDED", "RETURN", "RETURNED", "FAILED",
    )

    /**
     * Words of a bank's own narrations, such as "INTEREST ON OD AC", "REVERSE ATM WDL" or slice's
     * "offer-internal". A payee with one is never taken for a person. Unlike [BUSINESS_WORDS], they
     * do not say the payee is a business either.
     */
    val NARRATION_WORDS: Set<String> = setOf(
        "INTEREST", "REVERSE", "REVERSAL", "WDL", "CASHBACK", "OFFER", "CHARGES",
    )

    /** Words that mark a business, so a payee with one is never taken for a person. */
    val BUSINESS_WORDS: Set<String> = setOf(
        // Shops and trade
        "STORE", "STORES", "MART", "SUPERMART", "SUPERMARKET", "HYPERMARKET", "MARKET", "BAZAAR", "BAZAR",
        "SHOP", "SHOPPE", "SHOPPING", "MALL", "EMPORIUM", "DEPOT", "TRADERS", "TRADING", "ENTERPRISES",
        "ENTERPRISE", "AGENCIES", "AGENCY", "DISTRIBUTORS", "SUPPLIERS", "WHOLESALE", "RETAIL", "EXPORTS",
        "INDUSTRIES", "CORPORATION", "COMPANY", "SERVICES", "SERVICE", "SOLUTIONS", "TECHNOLOGIES",
        "TECHNOLOGY", "TECH", "SYSTEMS", "SOFTWARE", "DIGITAL", "NETWORKS", "VENTURES", "HOLDINGS",
        "ASSOCIATES", "CONSULTANCY", "CONSULTANTS", "INTERNATIONAL", "GLOBAL", "INFOTECH",
        // Food
        "HOTEL", "HOTELS", "RESTAURANT", "CAFE", "BAKERY", "BAKERS", "SWEETS", "FOODS", "FOOD", "KITCHEN",
        "BIRYANI", "DHABA", "MESS", "CATERERS", "CATERING", "JUICE", "TEA", "COFFEE", "CHICKEN", "MEAT",
        "MEATS", "FISH", "FRUITS", "VEGETABLES", "DAIRY", "MILK", "GROCERY", "GROCERIES", "PROVISIONS", "KIRANA",
        // Health
        "MEDICAL", "MEDICALS", "PHARMA", "PHARMACY", "CHEMIST", "CHEMISTS", "CLINIC", "HOSPITAL", "HOSPITALS",
        "HEALTHCARE", "DIAGNOSTICS", "LABS", "LAB", "DENTAL", "OPTICALS", "OPTICIANS",
        // Vehicles and travel
        "PETROL", "FUELS", "FUEL", "AUTOMOBILES", "MOTORS", "GARAGE", "TRAVELS", "TRAVEL", "TOURS", "TOURISM",
        "HOLIDAYS", "CABS", "TAXI", "TRANSPORT", "LOGISTICS", "COURIER", "PARKING", "TOLL",
        // Goods
        "TEXTILES", "SILKS", "FASHION", "FASHIONS", "GARMENTS", "BOUTIQUE", "TAILORS", "FOOTWEAR",
        "JEWELLERS", "JEWELLERY", "JEWELERS", "ELECTRONICS", "ELECTRICALS", "MOBILES", "COMPUTERS", "HARDWARE",
        "FURNITURE", "STATIONERY", "BOOKS", "BOOKSTORE", "PRINTERS", "XEROX",
        // Services and places
        "STUDIO", "PHOTO", "SALON", "PARLOUR", "SPA", "LAUNDRY", "CINEMAS", "CINEMA", "THEATRE", "THEATER",
        "MULTIPLEX", "ENTERTAINMENT", "GAMES", "GAMING", "CLUB", "GYM", "FITNESS", "ACADEMY", "INSTITUTE",
        "SCHOOL", "COLLEGE", "UNIVERSITY", "TUTORS", "TUTORIALS", "CLASSES", "COACHING", "EDUCATION",
        "RESORT", "RESORTS", "LODGE", "HOMESTAY", "PLAZA", "CENTRE", "CENTER",
        // Money and utilities
        "BANK", "FINANCE", "FINSERV", "CAPITAL", "INSURANCE", "ASSURANCE", "PAYMENTS", "FINTECH", "POWER",
        "ENERGY", "ELECTRICITY", "GAS", "WATER", "TELECOM", "BROADBAND", "CABLE", "COMMUNICATIONS",
        "BUILDERS", "CONSTRUCTIONS", "REALTY", "PROPERTIES", "ESTATE",
    )

    /**
     * How merchant QR codes' UPI IDs begin, before the "@". Such an ID names a payment provider's
     * terminal, not the shop, so the name comes from the counterparty instead. A "q" followed by
     * digits, such as q900000009, is a merchant QR code too.
     */
    val QR_PREFIXES: List<String> = listOf(
        "paytmqr", "paytm.", "paytm-", "bharatpe", "gpay-", "razorpay", "rzp", "ezetap", "pinelabs",
        "payu", "cashfree", "billdesk", "mswipe",
    )
}

/** Apostrophes, dropped inside words so "DOMINO'S" and "DOMINOS" give the same key. */
private val APOSTROPHES = setOf('\'', '‘', '’', '`')

/** A place at the end of a name is dropped only when at least this many letters are left. */
private const val MIN_LETTERS_LEFT = 4

/** A cleaned name: its words, and whether cleaning met a sign of a business, such as "PAY*" or "LTD". */
private class CleanedName(val words: List<String>, val businessSign: Boolean)

/**
 * The steps of [merchantKey], keeping the business sign for [cleanMerchant]. With
 * [keepLoneCountryCode], a country code after a single word stays (see [cleanMerchant]).
 */
private fun cleanName(text: String, keepLoneCountryCode: Boolean = false): CleanedName {
    // A UPI ID inside a longer text loses its handle, so a handle never becomes part of a name.
    val withoutHandles = text.split(' ').joinToString(" ") { piece -> piece.substringBefore('@') }
    // A narration such as "UPI/DR/<reference>/ROHAN MEHRA/<bank code>" holds the name in one of its
    // parts: the one at the name's place when the form has one (see namePlace), even when that part
    // is empty, otherwise the one with the most letters once the noise is gone. maxBy keeps the
    // first on a tie.
    val pieces = withoutHandles.split('/')
    val parts = pieces.map { cleanPart(it, keepLoneCountryCode) }
    val place = namePlace(pieces)
    val best = if (place != null) parts[place] else parts.maxBy { letterCount(it.words) }
    return CleanedName(best.words, parts.any { it.businessSign })
}

/**
 * The index of the payee's name in a narration that banks write in a fixed order, or null for any
 * other text: the 4th part of the five in "UPI/DR/<reference>/<name>/<bank code>" (or UPI/CR), and
 * the 5th of "MMT/IMPS/<reference>/<remark>/<name>". The reference must be all digits once any
 * character outside ASCII is dropped, such as the "à" some phones show right after it.
 */
private fun namePlace(pieces: List<String>): Int? {
    if (pieces.size != 5) return null
    val reference = pieces[2].filter { it.code < 128 }.trim()
    if (reference.isEmpty() || reference.any { it !in '0'..'9' }) return null
    return when (pieces[0].trim().uppercase() + "/" + pieces[1].trim().uppercase()) {
        "UPI/DR", "UPI/CR" -> 3
        "MMT/IMPS" -> 4
        else -> null
    }
}

/**
 * One part of a name: its words without the noise at the start and the suffixes and places at the
 * end. With [keepLoneCountryCode], a country code that would leave a single word stays.
 */
private fun cleanPart(text: String, keepLoneCountryCode: Boolean): CleanedName {
    val words = wordsOf(text)
    var start = 0
    var end = words.size
    var business = false
    while (start < end && (words[start] in MerchantWords.LEADING_NOISE || words[start] in MerchantWords.PROCESSOR_MARKERS)) {
        if (words[start] in MerchantWords.PROCESSOR_MARKERS) business = true
        start++
    }
    while (end - start > 1) {
        val last = words[end - 1]
        val lastTwo = if (end - start > 2) "${words[end - 2]} $last" else null
        // A country code (2 or 3 letters) that would leave one word may be a person's surname.
        val loneCountryCode = keepLoneCountryCode && last.length <= 3 && end - start == 2
        when {
            last in MerchantWords.LEGAL_SUFFIXES -> {
                business = true
                end--
            }
            last in MerchantWords.TRAILING_JOINERS -> end--
            lastTwo in MerchantWords.TWO_WORD_PLACES && canDropPlace(words.subList(start, end - 2)) -> end -= 2
            last in MerchantWords.PLACES && !loneCountryCode && canDropPlace(words.subList(start, end - 1)) -> end--
            else -> break
        }
    }
    val kept = words.subList(start, end).toList()
    // A part that only says what happened to a payment, such as REVERSAL, names no payee.
    if (kept.all { it in MerchantWords.STATUS_WORDS }) return CleanedName(emptyList(), business)
    return CleanedName(kept, business)
}

/**
 * True when a place may be dropped from the end of a name that would leave [left]: at least 4
 * letters must be left, so "AIR INDIA" keeps its INDIA, and something other than business words,
 * legal suffixes and joiners, so "HOTEL SURAT" keeps its SURAT. HOTEL alone would be every hotel's key.
 */
private fun canDropPlace(left: List<String>): Boolean =
    letterCount(left) >= MIN_LETTERS_LEFT && left.any {
        it !in MerchantWords.BUSINESS_WORDS && it !in MerchantWords.LEGAL_SUFFIXES && it !in MerchantWords.TRAILING_JOINERS
    }

/** The words of [text] in capitals: runs of A to Z and digits, apostrophes dropped, digits handled by [lettersOf]. */
private fun wordsOf(text: String): List<String> {
    val words = mutableListOf<String>()
    val token = StringBuilder()
    // A function inside a function: it can use `words` and `token` from around it.
    fun endToken() {
        if (token.isNotEmpty()) {
            words += lettersOf(token.toString())
            token.clear()
        }
    }
    for (ch in text.uppercase()) {
        when {
            ch in 'A'..'Z' || ch in '0'..'9' -> token.append(ch)
            ch in APOSTROPHES -> {}
            else -> endToken()
        }
    }
    endToken()
    return words
}

/**
 * The letter runs of one token. A token that is mostly digits, such as a reference or a phone
 * number, or a masked account like XX512, gives nothing. Otherwise the digits are dropped and split
 * it: "MANGO2MART" gives MANGO and MART.
 */
private fun lettersOf(token: String): List<String> {
    val digits = token.count { it in '0'..'9' }
    if (digits > 0 && (digits >= token.length - digits || token.all { it == 'X' || it in '0'..'9' })) return emptyList()
    return token.split('0', '1', '2', '3', '4', '5', '6', '7', '8', '9').filter { it.isNotEmpty() }
}

/** How many letters [words] hold together. */
private fun letterCount(words: List<String>): Int = words.sumOf { it.length }

/** "RIVERSIDE CAFE" as "Riverside Cafe". */
private fun titleCase(key: String): String = key.split(' ').joinToString(" ") { it.take(1) + it.drop(1).lowercase() }

/**
 * [text] in lower case when it is a UPI ID: one "@" with something on both sides, and no spaces.
 * Null otherwise. SBI cuts long payees to 16 characters, so the part after the "@" may be cut
 * short; the ID is kept anyway, since that part never goes into the name.
 */
private fun upiIdIn(text: String?): String? {
    val id = text?.trim()?.lowercase() ?: return null
    val at = id.indexOf('@')
    val valid = at > 0 && at < id.length - 1 && id.indexOf('@', at + 1) < 0 && id.none { it.isWhitespace() }
    return if (valid) id else null
}

/** True when the part of a UPI ID before the "@" belongs to a merchant QR code (see [MerchantWords.QR_PREFIXES]). */
private fun isMerchantQr(beforeAt: String): Boolean =
    MerchantWords.QR_PREFIXES.any { beforeAt.startsWith(it) } ||
        (beforeAt.length >= 6 && beforeAt[0] == 'q' && beforeAt.drop(1).all { it in '0'..'9' })

/** True for a 10-digit Indian mobile number, which starts with 6, 7, 8 or 9. */
private fun isMobileNumber(text: String): Boolean =
    text.length == 10 && text.all { it in '0'..'9' } && text[0] in '6'..'9'
