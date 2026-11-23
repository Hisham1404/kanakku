package io.github.hisham1404.kanakku.parser

// Every pattern in this file marks where a word starts or ends with ASCII_WORD_START and
// ASCII_WORD_END, never \b. On the phone, \b reads differently next to a non-ASCII letter or an
// invisible character (see parserRegex), and these filters decide which messages are dropped.
// ParserRegexTest checks that none of them uses \b.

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
     * One word between a code and the OTP wording, in any script: letters, accent marks, digits
     * and connector punctuation such as _ (\p{L}, \p{M}, \p{N}, \p{Pc}), the zero-width joiners that
     * Malayalam and other Indian scripts use inside words (\u200C, \u200D), and & . -. Not \w,
     * which takes only ASCII on the laptop but every script on the phone (see parserRegex).
     * Spelled out, both find the same OTPs, and the class still covers what \w took on the phone,
     * apart from rare symbols such as circled letters.
     */
    private const val WORD = """[\p{L}\p{M}\p{N}\p{Pc}\u200C\u200D&.-]+"""

    /**
     * "123456 is your OTP ...", "Dear Customer, 123456 is the OTP ...", "<#> 123456 is your code ...",
     * "123456 is your MyShop login OTP". No real transaction alert starts with a code like this.
     */
    private val CODE_FIRST = parserRegex(
        """^(?:<#>\s*)?(?:(?:dear|hi|hey)$ASCII_WORD_END[^,]{0,30},\s*)?\d{4,8} is (?:the |your )?(?:$WORD ){0,4}?(?:$CODE_WORDS|code$ASCII_WORD_END|pin$ASCII_WORD_END)""",
        ignoreCase = true,
    )

    /**
     * "123456- Please use this OTP for accessing the portal", "123456: OTP for MyShop login",
     * "Dear Customer, 123456 – your verification code". The code comes first, after a greeting
     * at most, then a dash or colon, then OTP wording within a few words. The dash can be a
     * hyphen (-), an en dash (–) or an em dash (—). No real transaction alert starts like this
     * (checked on the real inbox in November 2026).
     */
    private val CODE_DASH_FIRST = parserRegex(
        """^(?:<#>\s*)?(?:(?:dear|hi|hey)$ASCII_WORD_END[^,]{0,30},\s*)?\d{4,8}\s?[:–—-]\s?(?:$WORD ){0,5}?$CODE_WORDS$ASCII_WORD_END""",
        ignoreCase = true,
    )

    /** "Your OTP is 123456", "OTP for online purchase of Rs. 99.00 at X thru card 4xxx is 123456" */
    private val CODE_AFTER = parserRegex(
        """$ASCII_WORD_START$CODE_WORDS$ASCII_WORD_END.{0,160}?${ASCII_WORD_START}is\s*:?\s*(?<![\d,.])\d{4,8}(?![\d.,]\d)""",
        ignoreCase = true,
    )

    /** "OTP: 123456", "Use OTP 123456 to log in", "verification code - 1234" */
    private val CODE_NEXT = parserRegex(
        """$ASCII_WORD_START$CODE_WORDS\s*[:-]?\s*(?<![\d,.])\d{4,8}(?![\d.,]\d)""",
        ignoreCase = true,
    )

    /** "Use 123456 as your OTP" */
    private val USE_AS = parserRegex("""${ASCII_WORD_START}use \d{4,8} as (?:your |the )?$CODE_WORDS""", ignoreCase = true)

    /**
     * "Your One Time PIN for Debit Card ending 1234 is <four digits spelled out as words>".
     * A card PIN is a secret like an OTP, but its digits are written as words, so the
     * code patterns above cannot see it.
     */
    private val ONE_TIME_PIN = parserRegex("""${ASCII_WORD_START}one[- ]time pin$ASCII_WORD_END""", ignoreCase = true)

    /**
     * Words that mean money already moved. A loose OTP match is ignored when these appear.
     * Each must start and end there, in ASCII, so the phone still finds "debited" in SBI's
     * garbled "debitedàSBI UPI".
     */
    private val MONEY_MOVED = parserRegex(
        """$ASCII_WORD_START(?:debited|credited|spent|withdrawn|sent from|received in|has been received)$ASCII_WORD_END""",
        ignoreCase = true,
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
    private val ADVERT_WORDS = parserRegex(
        """$ASCII_WORD_START(?:offer|apply now|pre-?approved|click|t&cs? ?apply|get up ?to|enjoy|download|invest now|bonus points|""" +
            """limited period|hurry|exclusive|upgrade now|link now|activate now|register and|eligible for|""" +
            """you can (?:now )?(?:withdraw|get|avail)|avail|explore|discover|introducing|grow your wealth)$ASCII_WORD_END""",
        ignoreCase = true,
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
    /**
     * Words for money moving. Each must start and end there, in ASCII: on the phone \b would not
     * end "debited" in SBI's garbled "debitedàSBI UPI", and the alert could be filed as an advert.
     */
    private val MOVED = parserRegex(
        """$ASCII_WORD_START(?:debited|credited|spent|withdrawn|deducted|received|paid|sent)$ASCII_WORD_END""",
        ignoreCase = true,
    )
    private val AMOUNT = parserRegex("""${Amounts.CURRENCY}\s?${Amounts.NUMBER}""", ignoreCase = true)

    /**
     * Masked account or card digits: "A/c XX1234", "Acct XX512", "card ending 1234", "XX1234",
     * "**1234", and SBI's "A/cX4001", where the mask is glued to "A/c" so no word ends after it.
     * A mask that starts with "*" may be glued to any word, as in "Savings No**1234" or "AC**1234".
     */
    private val ACCOUNT = parserRegex(
        """$ASCII_WORD_START(?:a/c|acct|account|card)$ASCII_WORD_END.{0,25}?(?:[x*]+\d{3,6}$ASCII_WORD_END|ending (?:with )?\d{4}$ASCII_WORD_END)""" +
            """|$ASCII_WORD_START[x*]{2,}\d{3,6}$ASCII_WORD_END|${ASCII_WORD_START}a/c[x*]+\d{3,6}$ASCII_WORD_END""" +
            """|\*[x*]+\d{3,6}$ASCII_WORD_END""",
        ignoreCase = true,
    )

    /** "UPI" as a word. */
    private val UPI = parserRegex("""${ASCII_WORD_START}UPI$ASCII_WORD_END""", ignoreCase = true)

    /**
     * A 12-digit UPI reference after its label: "UPI Reference: 604512398792", "Ref No 604512398792",
     * "RRN 604512398792", "UTR: 604512398792".
     */
    private val UPI_REFERENCE = parserRegex(
        """$ASCII_WORD_START(?:Ref(?:erence)?|RRN|UTR)$ASCII_WORD_END[^0-9]{0,15}(?<!\d)\d{12}(?!\d)""",
        ignoreCase = true,
    )

    /**
     * An amount, a word for money moving, and either masked account or card digits ("Rs 250.00
     * debited from A/c XX1234") or the word UPI with a 12-digit reference ("You have sent
     * Rs.250.00 to KAVYA VERMA using Mango Pay app. UPI Reference: 604512398792"). The bank
     * behind a UPI app sends the second kind, naming no account, and it may be the only record
     * of the payment. The UPI rule was checked against the developer's real inbox before it was
     * added: it moved only payments sent by such a bank.
     */
    fun looksLikeBankTransaction(text: String): Boolean =
        mentionsMoneyMoved(text) && (ACCOUNT.containsMatchIn(text) || isUpiPayment(text))

    private fun isUpiPayment(text: String): Boolean = UPI.containsMatchIn(text) && UPI_REFERENCE.containsMatchIn(text)

    /** An amount and a word for money moving, with or without an account: "Rs 412.50 debited via UPI". */
    fun mentionsMoneyMoved(text: String): Boolean = MOVED.containsMatchIn(text) && AMOUNT.containsMatchIn(text)
}
