package io.github.hisham1404.kanakku.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AmountsTest {
    @Test
    fun `reads Indian digit grouping`() {
        assertEquals(12_500_050L, Amounts.toPaise("1,25,000.50"))
    }

    @Test
    fun `reads one decimal digit as tens of paise`() {
        assertEquals(9_990L, Amounts.toPaise("99.9"))
    }

    @Test
    fun `reads an amount that starts with the decimal point`() {
        // ICICI writes "minimum due Rs .99".
        assertEquals(99L, Amounts.toPaise(".99"))
    }

    @Test
    fun `reads whole rupees`() {
        assertEquals(999_900L, Amounts.toPaise("9,999"))
        assertEquals(0L, Amounts.toPaise("0"))
    }

    @Test
    fun `rejects text that is not an amount`() {
        assertNull(Amounts.toPaise("abc"))
        assertNull(Amounts.toPaise(""))
        assertNull(Amounts.toPaise("."))
        assertNull(Amounts.toPaise("1.234"))
    }

    @Test
    fun `rejects amounts too large to be real`() {
        assertNull(Amounts.toPaise("99999999999"))
    }

    @Test
    fun `the number pattern stops before a full stop that ends a sentence`() {
        val match = parserRegex(Amounts.NUMBER).find("Bal Rs. 9,999.99.To dispute call")
        assertEquals("9,999.99", match?.value)
    }
}
