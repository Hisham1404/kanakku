package io.github.hisham1404.kanakku.parser

import io.github.hisham1404.kanakku.parser.templates.TemplateSets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** All messages here are made up, in the shapes banks and shops use. */
class OtpDetectorTest {
    @Test
    fun `the parser lists the detector's version, so a new one has stored messages read again`() {
        assertEquals(OtpDetector.VERSION, SmsParser().versions()[OtpDetector.VERSION_KEY])
        assertTrue(TemplateSets.all.none { it.id == OtpDetector.VERSION_KEY }, "No template set may share the detector's key")
    }

    @Test
    fun `finds codes in the usual OTP shapes`() {
        listOf(
            "123456 is your OTP for login. Do not share it with anyone.",
            "123456 is your MyShop login OTP. Do not share it with anyone.",
            "Dear Customer, 482910 is the OTP to complete your iMobile Pay transaction.",
            "<#> 4821 is your code for login",
            "Your OTP is 123456. Valid for 5 minutes.",
            "Your OTP: 123456. Valid for 5 minutes.",
            "Use OTP 482913 to log in to MyShop.",
            "OTP for online purchase of Rs. 99.00 at HILLTOP BOOKS thru card XX4001 is 482913. Valid for 10 mins.",
            "Use 9876 as your one time password.",
            "482913 is One-Time Password for INR 450.00 transaction towards STARLINE CINEMAS using ICICI Bank Credit Card XX4001.",
            "482913 is the OTP for txn of INR 9.99 on your Edge CSB Bank RuPay Credit Card ending 4001 done on NIMBUS CLOUD",
            "999999 is Verification Code for ICICI Bank Credit Card application.",
            "Dear Customer, OTP to reset your Internet Banking Login Password is 48291035. Do not share with anyone.",
            "Your One Time PIN for Debit Card ending 4001 is seven one five three. Do not share it with anyone.",
        ).forEach { assertTrue(OtpDetector.isOtp(it), it) }
    }

    @Test
    fun `finds a code stated right after its OTP wording, even when the message also talks about money`() {
        listOf(
            "Your OTP is 482913 for Rs 1,500.00 to be debited from ICICI Bank Credit Card XX4001. Do not share it with anyone.",
            "Verification code 4821 to confirm Rs 2,000.00 to be credited to A/c XX1234.",
            // "withdrawn" and "spent" still count as money that moved, so only the code's place finds these.
            "OTP: 482913 for cardless cash of Rs 2,000.00. The cash will be withdrawn from A/c XX1234.",
            "Your one time password is 48291035 to approve Rs 450.00 to be spent at STARLINE CINEMAS on card XX4417.",
        ).forEach { assertTrue(OtpDetector.isOtp(it), it) }
    }

    @Test
    fun `finds a code given later when the money is still to be debited`() {
        listOf(
            "OTP for Rs 1,500.00 to be debited from ICICI Bank Credit Card XX4001 is 482913. Do not share it with anyone.",
            "Your one time password for the payment of Rs 99.00 that will be debited from card XX4417 is 48291035.",
        ).forEach { assertTrue(OtpDetector.isOtp(it), it) }
    }

    @Test
    fun `finds codes written first, then a dash or colon, then OTP wording`() {
        listOf(
            "482913- Please use this OTP for accessing Fed-e-Point portal. Never share this OTP with anyone - Federal Bank",
            "482913 - Please use this OTP to log in to MyShop.",
            "4821: OTP for your MyShop login. Do not share it with anyone.",
            "48291035:Your one time password for the payment of Rs 99.00 at HILLTOP BOOKS. It will be debited from your card XX4001.",
            "<#> 482913- your verification code for MyShop",
            // An en dash, an em dash, and a greeting before the code.
            "482913 – Please use this OTP to log in to MyShop.",
            "482913—your one time password for MyShop is valid for 5 minutes.",
            "Dear Customer, 482913- Please use this OTP to log in to MyShop.",
        ).forEach { assertTrue(OtpDetector.isOtp(it), it) }
    }

    @Test
    fun `finds a code before a word that ends in a zero-width joiner`() {
        // "ലോഗിന്" + joiner is "login" in Malayalam, written the older way with a zero-width
        // joiner (\u200D) at the end. The phone's \w took the joiner as part of the word.
        val message = "123456 is your MyShop ലോഗിന്\u200D OTP. Do not share it with anyone."
        assertTrue(OtpDetector.isOtp(message), message)
    }

    @Test
    fun `finds codes next to an invisible character such as a zero-width space`() {
        // On the phone, \b is never a word boundary just before an invisible format character
        // (\u200B here), and it looks back past one. The patterns use ASCII_WORD_START and
        // ASCII_WORD_END instead, so the phone finds these OTPs too. The laptop reads \b next to
        // these characters the same way with or without that fix, so these cases document the
        // shapes; the check in ParserRegexTest that the filters use no \b is what guards them.
        listOf(
            "482913 - your OTP\u200B for login to MyShop. Do not share it with anyone.",
            "482913 is your login code\u200B for MyShop. Do not share it with anyone.",
            "482913 is your PIN\u200B for card activation. Do not share it with anyone.",
            "Dear\u200B Customer, 482913 is your OTP for login. Do not share it with anyone.",
            "Your one time PIN\u200B is 482913. Do not share it with anyone.",
            "OTP\u200B for login is 482913. Do not share it with anyone.",
            "Your login\u200BOTP: 482913. Do not share it with anyone.",
            "Login\u200Buse 482913 as your OTP. Do not share it with anyone.",
            // Other invisible characters: a left-to-right mark, a soft hyphen, a word joiner and a
            // zero-width no-break space.
            "OTP\u200E for login is 482913. Do not share it with anyone.",
            "OTP\u00AD for login is 482913. Do not share it with anyone.",
            "OTP\u2060 for login is 482913. Do not share it with anyone.",
            "OTP\uFEFF for login is 482913. Do not share it with anyone.",
        ).forEach { assertTrue(OtpDetector.isOtp(it), it) }
    }

    @Test
    fun `keeps alerts that start with a number and a dash but carry no code`() {
        listOf(
            // A date first, with the OTP warning only at the end.
            "2026-11-21: Rs 250.00 debited from A/c XX1234 to MANGO MART. Never share your OTP with anyone.",
            // A number and a dash first, money moved, and OTP wording too far from the start.
            "604512- Rs 1,240.00 debited from your A/c XX1234 via UPI. Never share your OTP with anyone.",
            "Rs 412.50 debited via UPI on 14-05-2024 18:22:41 to VPA rohan.m@okexample.Ref No 413512398765.Small txns?Use UPI Lite!-Federal Bank",
            "Dear Customer, your FedMobile registration has been initiated. Please do not share your card details/OTP/CVV to anyone -Federal Bank",
            // A greeting, then a date or masked account digits and a dash.
            "Dear Customer, 2026-11-21: Rs 250.00 debited from A/c XX1234 to MANGO MART. Never share your OTP with anyone.",
            "Dear SBI User, your A/c X1234-debited by Rs250.0 on 21Nov26 transfer to MANGO MART Ref No 604512398765. Never share your OTP with anyone -SBI",
        ).forEach { assertFalse(OtpDetector.isOtp(it), it) }
    }

    @Test
    fun `keeps transaction alerts that only warn about OTPs`() {
        listOf(
            "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; ROHAN MEHRA credited. UPI:604512398765. Never share your OTP with anyone.",
            "Your OTP is never asked for by the bank. Rs 250.00 debited from A/c XX1234.",
            "INR 450.00 spent using ICICI Bank Card XX4001 on 21-Nov-26 on STARLINE CINEMAS. Avl Limit: INR 54,320.00.",
            "Dear Customer, your cooling period limit is Rs 5000, for the first 24 hours. Do not share UPI PIN/Card details/OTP/CVV with anyone-ICICI Bank.",
        ).forEach { assertFalse(OtpDetector.isOtp(it), it) }
    }

    @Test
    fun `keeps alerts where money moved and a number comes later than the OTP wording, or after another code word`() {
        listOf(
            // "is <number>" far from the OTP wording: the words for money that moved keep the alert.
            "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; MANGO MART credited. Never share your OTP with anyone. Your request number is 48291035.",
            // Money still to move does not hide money that moved.
            "Rs 499.00 debited from A/c XX1234 for NIMBUS CLOUD. The next Rs 499.00 will be debited on 21-Dec-26. Never share your OTP. Your mandate number is 48291035.",
            // A card payment's authorisation code is no OTP.
            "INR 450.00 spent using ICICI Bank Card XX4001 on 21-Nov-26 on STARLINE CINEMAS. Authorisation code: 482913.",
        ).forEach { assertFalse(OtpDetector.isOtp(it), it) }
    }
}
