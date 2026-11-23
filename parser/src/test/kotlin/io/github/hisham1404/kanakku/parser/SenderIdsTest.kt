package io.github.hisham1404.kanakku.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SenderIdsTest {
    @Test
    fun `reads the six-letter header whatever the prefix and suffix`() {
        assertEquals("ICICIT", SenderIds.header("JX-ICICIT-S"))
        assertEquals("ICICIT", SenderIds.header("AD-ICICIT"))
        assertEquals("SBIUPI", SenderIds.header("VMSBIUPI"))
        assertEquals("ICICIT", SenderIds.header("ICICIT"))
        assertEquals("ICICIT", SenderIds.header("jx-icicit-s"))
    }

    @Test
    fun `finds the bank from the header, not the whole sender`() {
        assertEquals(Bank.ICICI, SenderIds.bankOf("JX-ICICIT-S"))
        assertEquals(Bank.ICICI, SenderIds.bankOf("JD-ICICIO-S"))
        assertEquals(Bank.SBI, SenderIds.bankOf("VMSBIUPI"))
        assertEquals(Bank.SBI, SenderIds.bankOf("AX-CBSSBI-T"))
        assertEquals(Bank.SLICE, SenderIds.bankOf("JM-SLCBNK-S"))
        assertEquals(Bank.JUPITER_EDGE, SenderIds.bankOf("VM-JTEDGE-S"))
        assertEquals(Bank.FEDERAL, SenderIds.bankOf("AX-FEDBNK-S"))
        assertNull(SenderIds.bankOf("VK-MYSHOP-S"))
    }

    @Test
    fun `Federal's OTP header is not a bank header`() {
        // An OTP the detector missed would be stored if it came from a bank header (see SenderIds).
        assertNull(SenderIds.bankOf("VM-FEDOTP-S"))
        assertNull(SenderIds.bankOf("FEDOTP"))
    }

    @Test
    fun `reads the suffix and spots promotional senders`() {
        assertEquals('S', SenderIds.suffix("JX-ICICIT-S"))
        assertNull(SenderIds.suffix("AD-ICICIT"))
        assertTrue(SenderIds.isPromotional("VM-ICICIB-P"))
        assertFalse(SenderIds.isPromotional("VM-ICICIB-S"))
    }

    @Test
    fun `treats phone numbers as people, not businesses`() {
        assertTrue(SenderIds.isPhoneNumber("+919000000000"))
        assertTrue(SenderIds.isPhoneNumber("9000000000"))
        assertNull(SenderIds.header("+919000000000"))
        assertFalse(SenderIds.isPhoneNumber("JX-ICICIT-S"))
    }
}
