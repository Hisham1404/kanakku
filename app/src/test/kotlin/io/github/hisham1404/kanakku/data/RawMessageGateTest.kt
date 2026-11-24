package io.github.hisham1404.kanakku.data

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Every message is made up, in the shapes of the parser's fixtures. */
class RawMessageGateTest {
    private val iciciAlert =
        "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; ROHAN MEHRA credited. UPI:604512398765. " +
            "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000."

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
    fun `an alert from a bank Kanakku has no templates for is not stored either`() {
        // Decided: only our bank and card senders are stored (the PRD's filter step). The parser
        // alone would send this to the unknown queue as Unknown(bank = null); see RawMessageGate.
        assertFalse(
            RawMessageGate.shouldStore(
                "AX-HILLBK-S",
                "Rs 250.00 debited from your A/c XX1234 on 21-11-2026 via UPI to MANGO MART. Ref 604512398775.",
            ),
        )
    }
}
