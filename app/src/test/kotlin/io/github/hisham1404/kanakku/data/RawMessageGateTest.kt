package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.parser.Sms
import io.github.hisham1404.kanakku.parser.SmsParser
import org.junit.Test
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Every message and sender is made up, in the shapes of the parser's fixtures. */
class RawMessageGateTest {
    private val iciciAlert =
        "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; ROHAN MEHRA credited. UPI:604512398765. " +
            "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000."

    /** Money moving in an account, from a bank Kanakku has no templates for. */
    private val otherBankAlert = "Rs 250.00 debited from your A/c XX1234 on 21-11-2026 via UPI to MANGO MART. Ref 604512398775."

    /** A payment sent through a UPI app, whose bank names no account, only the UPI reference. */
    private val upiAppAlert = "You have sent Rs.250.00 to KAVYA VERMA using Mango Pay app. UPI Reference: 604512398792"

    @Test
    fun `an alert from one of our banks is stored, whatever the sender's prefix and suffix`() {
        listOf("AX-ICICIT-S", "JX-ICICIT-T", "VMICICIT", "ICICIT").forEach { sender ->
            assertTrue(RawMessageGate.shouldStore(sender, iciciAlert), sender)
        }
    }

    @Test
    fun `an advert from one of our banks is stored too, and the parser marks it later`() {
        assertTrue(RawMessageGate.shouldStore("JM-SBIBNK-S", "Get up to 10% cashback on SBI Card. Apply now!"))
    }

    @Test
    fun `an OTP is never stored, even from a bank`() {
        assertFalse(
            RawMessageGate.shouldStore(
                "JX-ICICIT-S",
                "482913 is One-Time Password for INR 450.00 transaction towards STARLINE CINEMAS using ICICI Bank Credit Card XX4001.",
            ),
        )
    }

    @Test
    fun `an OTP broken across lines is still found, because the check reads the body as the parser does`() {
        assertFalse(RawMessageGate.shouldStore("JX-ICICIT-S", "482913\nis your OTP for login.\r\nDo not share it with anyone."))
    }

    @Test
    fun `an OTP from a header that sends only OTPs is never stored, even one the OTP check misses`() {
        // "to be debited" is a money word, and the parser's OTP check lets a money word cancel the
        // code. These two headers send nothing but OTPs, so the sender alone keeps them out.
        assertFalse(
            RawMessageGate.shouldStore(
                "VM-SBIOTP-S",
                "OTP for e-mandate of Rs 499.00 to be debited from A/c XX1234 is 482913. Do not share it with anyone.",
            ),
        )
        assertFalse(
            RawMessageGate.shouldStore(
                "JX-ICICIO-S",
                "OTP for INR 499.00 to be debited from ICICI Bank Card XX1234 at MANGO MART is 482913. Do not share it with anyone.",
            ),
        )
    }

    @Test
    fun `messages from other senders are not stored`() {
        assertFalse(RawMessageGate.shouldStore("VK-MYSHOP-S", "Your order A1234 has been shipped and will arrive tomorrow."))
        assertFalse(RawMessageGate.shouldStore("+919000000000", "Sent you Rs 500 for dinner"))
    }

    @Test
    fun `money moving in an account, from a business sender Kanakku has no templates for, is stored`() {
        listOf("AX-HILLBK-S", "VM-HILLBK", "HILLBK", "JD-MNGPAY-T").forEach { sender ->
            assertTrue(RawMessageGate.shouldStore(sender, otherBankAlert), sender)
        }
        assertTrue(RawMessageGate.shouldStore("JD-MNGPAY-T", upiAppAlert))
    }

    @Test
    fun `every message the gate keeps from such a sender, the parser sends to the unknown queue`() {
        listOf("AX-HILLBK-S" to otherBankAlert, "JD-MNGPAY-T" to upiAppAlert).forEach { (sender, body) ->
            assertTrue(RawMessageGate.shouldStore(sender, body), sender)
            val outcome = SmsParser().parse(Sms(sender = sender, body = body, receivedAt = Instant.EPOCH))
            assertEquals(ParseStatus.UNKNOWN, ParseStatus.of(outcome), sender)
        }
    }

    @Test
    fun `from other business senders, a message that only mentions money is not stored`() {
        // A money word and an amount, but no account digits and no UPI reference.
        assertFalse(RawMessageGate.shouldStore("AX-HILLBK-S", "Get Rs 500 cashback on bills paid before 30 Nov. T&C apply."))
        assertFalse(RawMessageGate.shouldStore("VK-MYSHOP-S", "Rs 1,299.00 paid for order A1234. It will arrive tomorrow."))
    }

    @Test
    fun `a phone number, a short code or a sender that is not a header is never kept, whatever the message says`() {
        listOf("+919000000000", "9000000000", "1800000000", "56767", "AX-567670", "Mango Pay").forEach { sender ->
            assertFalse(RawMessageGate.mayKeepSender(sender), sender)
            assertFalse(RawMessageGate.shouldStore(sender, otherBankAlert), sender)
        }
    }

    @Test
    fun `a sender with OTP in its header is never kept, even when the message reads like money`() {
        listOf("AX-FEDOTP-S", "JM-HILOTP").forEach { sender ->
            assertFalse(RawMessageGate.mayKeepSender(sender), sender)
            assertFalse(RawMessageGate.shouldStore(sender, otherBankAlert), sender)
        }
    }

    @Test
    fun `an OTP that also mentions money is not stored from another business sender either`() {
        assertFalse(
            RawMessageGate.shouldStore(
                "AX-HILLBK-S",
                "Your OTP is 482913 for Rs 1,500.00 to be debited from A/c XX1234. Do not share it with anyone.",
            ),
        )
    }
}
