package io.github.hisham1404.kanakku.parser

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** All messages here are made up, in the shapes banks and shops use. */
class OtpDetectorTest {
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
    fun `keeps transaction alerts that only warn about OTPs`() {
        listOf(
            "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; ROHAN MEHRA credited. UPI:604512398765. Never share your OTP with anyone.",
            "Your OTP is never asked for by the bank. Rs 250.00 debited from A/c XX1234.",
            "INR 450.00 spent using ICICI Bank Card XX4001 on 21-Nov-26 on STARLINE CINEMAS. Avl Limit: INR 54,320.00.",
            "Dear Customer, your cooling period limit is Rs 5000, for the first 24 hours. Do not share UPI PIN/Card details/OTP/CVV with anyone-ICICI Bank.",
        ).forEach { assertFalse(OtpDetector.isOtp(it), it) }
    }
}
