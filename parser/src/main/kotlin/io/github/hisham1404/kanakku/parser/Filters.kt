package io.github.hisham1404.kanakku.parser

/**
 * Finds one-time passwords and verification codes. It runs first, for every sender,
 * because an OTP message can carry an amount, a card number and a merchant, and must
 * never become a transaction or be stored (CLAUDE.md rule 5).
 *
 * It looks for a code next to OTP wording, not for the word "OTP" alone, because many
 * real transaction alerts end with "never share your OTP" and those must be kept.
 */
object OtpDetector {
    private const val CODE_WORDS =
        """(?:otp|one[- ]time password|verification code|authori[sz]ation code|security code|passcode)"""

    /**
     * "123456 is your OTP ...", "Dear Customer, 123456 is the OTP ...", "<#> 123456 is your code ...",
     * "123456 is your MyShop login OTP". No real transaction alert starts with a code like this.
     */
    private val CODE_FIRST = Regex(
        """^(?:<#>\s*)?(?:(?:dear|hi|hey)\b[^,]{0,30},\s*)?\d{4,8} is (?:the |your )?(?:[\w&.-]+ ){0,4}?(?:$CODE_WORDS|code\b|pin\b)""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * "123456- Please use this OTP for accessing the portal", "123456: OTP for MyShop login",
     * "Dear Customer, 123456 – your verification code". The code comes first, after a greeting
     * at most, then a dash or colon, then OTP wording within a few words. The dash can be a
     * hyphen (-), an en dash (–) or an em dash (—). No real transaction alert starts like this
     * (checked on the real inbox in November 2026).
     */
    private val CODE_DASH_FIRST = Regex(
        """^(?:<#>\s*)?(?:(?:dear|hi|hey)\b[^,]{0,30},\s*)?\d{4,8}\s?[:–—-]\s?(?:[\w&.-]+ ){0,5}?$CODE_WORDS\b""",
        RegexOption.IGNORE_CASE,
    )

    /** "Your OTP is 123456", "OTP for online purchase of Rs. 99.00 at X thru card 4xxx is 123456" */
    private val CODE_AFTER = Regex(
        """\b$CODE_WORDS\b.{0,160}?\bis\s*:?\s*(?<![\d,.])\d{4,8}(?![\d.,]\d)""",
        RegexOption.IGNORE_CASE,
    )

    /** "OTP: 123456", "Use OTP 123456 to log in", "verification code - 1234" */
    private val CODE_NEXT = Regex(
        """\b$CODE_WORDS\s*[:-]?\s*(?<![\d,.])\d{4,8}(?![\d.,]\d)""",
        RegexOption.IGNORE_CASE,
    )

    /** "Use 123456 as your OTP" */
    private val USE_AS = Regex("""\buse \d{4,8} as (?:your |the )?$CODE_WORDS""", RegexOption.IGNORE_CASE)

    /**
     * "Your One Time PIN for Debit Card ending 1234 is <four digits spelled out as words>".
     * A card PIN is a secret like an OTP, but its digits are written as words, so the
     * code patterns above cannot see it.
     */
    private val ONE_TIME_PIN = Regex("""\bone[- ]time pin\b""", RegexOption.IGNORE_CASE)

    /** Words that mean money already moved. A loose OTP match is ignored when these appear. */
    private val MONEY_MOVED = Regex(
        """\b(?:debited|credited|spent|withdrawn|sent from|received in|has been received)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun isOtp(text: String): Boolean {
        if (CODE_FIRST.containsMatchIn(text) || CODE_DASH_FIRST.containsMatchIn(text) || USE_AS.containsMatchIn(text)) return true
        if (ONE_TIME_PIN.containsMatchIn(text) && !MONEY_MOVED.containsMatchIn(text)) return true
        val looseMatch = CODE_AFTER.containsMatchIn(text) || CODE_NEXT.containsMatchIn(text)
        return looseMatch && !MONEY_MOVED.containsMatchIn(text)
    }
}

/**
 * Finds bank adverts. It runs only after every template has failed, and [SmsParser] still sends
 * a message that names an amount and a word for money moving to the unknown queue, so a real
 * transaction is never thrown away as an advert.
 */
object PromotionDetector {
    private val ADVERT_WORDS = Regex(
        """\b(?:offer|apply now|pre-?approved|click|t&cs? ?apply|get up ?to|enjoy|download|invest now|bonus points|""" +
            """limited period|hurry|exclusive|upgrade now|link now|activate now|register and|eligible for|""" +
            """you can (?:now )?(?:withdraw|get|avail)|avail|explore|discover|introducing|grow your wealth)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun isPromotion(sms: Sms): Boolean = SenderIds.isPromotional(sms.sender) || ADVERT_WORDS.containsMatchIn(sms.text)
}

/**
 * The safety net for senders Kanakku has no templates for, such as a bank you used years
 * ago. A message that clearly reports money moving in an account goes to the unknown
 * queue instead of being dropped.
 *
 * [mentionsMoneyMoved] is the looser check [SmsParser] uses for messages from our own banks.
 * Those are known to come from a bank, and many of their alerts name no account.
 */
object TransactionLikeness {
    private val MOVED = Regex(
        """\b(?:debited|credited|spent|withdrawn|deducted|received|paid|sent)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val AMOUNT = Regex("""${Amounts.CURRENCY}\s?${Amounts.NUMBER}""", RegexOption.IGNORE_CASE)
    private val ACCOUNT = Regex(
        """\b(?:a/c|acct|account|card)\b.{0,25}?(?:[x*]+\d{3,6}\b|ending (?:with )?\d{4}\b)|\b[x*]{2,}\d{3,6}\b""",
        RegexOption.IGNORE_CASE,
    )

    /** An amount, a word for money moving and masked account or card digits: "Rs 250.00 debited from A/c XX1234". */
    fun looksLikeBankTransaction(text: String): Boolean = mentionsMoneyMoved(text) && ACCOUNT.containsMatchIn(text)

    /** An amount and a word for money moving, with or without an account: "Rs 412.50 debited via UPI". */
    fun mentionsMoneyMoved(text: String): Boolean = MOVED.containsMatchIn(text) && AMOUNT.containsMatchIn(text)
}
