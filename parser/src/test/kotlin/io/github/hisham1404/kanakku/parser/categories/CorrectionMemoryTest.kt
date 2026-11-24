package io.github.hisham1404.kanakku.parser.categories

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CorrectionMemoryTest {

    private val cafeKey = MemoryKey(MemoryKeyType.MERCHANT_KEY, "RIVERSIDE CAFE")
    private val rohanUpi = MemoryKey(MemoryKeyType.VPA, "rohan.mehra@okexample")

    @Test
    fun `keys compare in a normal form`() {
        assertEquals("rohan.mehra@okexample", MemoryKey(MemoryKeyType.VPA, " Rohan.Mehra@OKEXAMPLE ").normalised)
        assertEquals("RIVERSIDECAFE", MemoryKey(MemoryKeyType.MERCHANT_KEY, "Riverside  Cafe").normalised)
        assertEquals("", MemoryKey(MemoryKeyType.MERCHANT_KEY, "  ").normalised)
    }

    @Test
    fun `a payee is remembered by its UPI ID first, then its merchant key`() {
        val keys = MemoryKey.forMerchant(cleanMerchant("RIVERSIDE CAFE", "riversidecafe@okexample"))
        assertEquals(
            listOf(MemoryKey(MemoryKeyType.VPA, "riversidecafe@okexample"), MemoryKey(MemoryKeyType.MERCHANT_KEY, "RIVERSIDE CAFE")),
            keys,
        )
        assertTrue(MemoryKey.forMerchant(cleanMerchant(null, null)).isEmpty())
    }

    @Test
    fun `labels are found by exact UPI ID or merchant key, ignoring capitals and spaces`() {
        val memory = CorrectionMemory(listOf(upiLabel("rohan.mehra@okexample", Categories.RENT), merchantLabel("RIVERSIDE CAFE", Categories.FOOD)))
        assertEquals(Categories.RENT, memory.forVpa("ROHAN.MEHRA@okexample")?.categoryKey)
        assertEquals(Categories.FOOD, memory.forMerchantKey("RIVERSIDECAFE")?.categoryKey)
        assertEquals(Categories.FOOD, memory.current(cafeKey)?.categoryKey)
        assertNull(memory.forVpa("rohan.mehra@okex"))
        assertNull(memory.forMerchantKey("RIVERSIDE"))
        assertNull(memory.forVpa(null))
        assertNull(memory.forMerchantKey(null))
        assertNull(memory.forMerchantKey(""))
    }

    @Test
    fun `a UPI ID label and a merchant key label never mix`() {
        val memory = CorrectionMemory(listOf(merchantLabel("rohan.mehra@okexample", Categories.RENT)))
        assertNull(memory.forVpa("rohan.mehra@okexample"))
    }

    @Test
    fun `the latest label wins, and on the same day the one listed later`() {
        val older = merchantLabel("RIVERSIDE CAFE", Categories.FOOD, on = LABEL_DAY.minusDays(3))
        val newer = merchantLabel("Riverside Cafe", Categories.GROCERIES, on = LABEL_DAY)
        assertEquals(Categories.GROCERIES, CorrectionMemory(listOf(newer, older)).forMerchantKey("RIVERSIDE CAFE")?.categoryKey)
        assertEquals(Categories.GROCERIES, CorrectionMemory(listOf(older, newer)).forMerchantKey("RIVERSIDE CAFE")?.categoryKey)

        val sameDay = merchantLabel("RIVERSIDE CAFE", Categories.SHOPPING, on = LABEL_DAY)
        assertEquals(Categories.SHOPPING, CorrectionMemory(listOf(newer, sameDay)).forMerchantKey("RIVERSIDE CAFE")?.categoryKey)
    }

    @Test
    fun `blank keys are ignored`() {
        val memory = CorrectionMemory(listOf(merchantLabel(" ", Categories.FOOD), upiLabel("", Categories.FOOD)))
        assertTrue(memory.merchantEntries.isEmpty())
        assertNull(memory.forMerchantKey(" "))
        assertNull(memory.forVpa(""))
    }

    @Test
    fun `merchant entries hold only merchant keys`() {
        val memory = CorrectionMemory(listOf(upiLabel("rohan.mehra@okexample", Categories.RENT), merchantLabel("MANGO MART", Categories.GROCERIES)))
        assertEquals(listOf("MANGO MART"), memory.merchantEntries.map { it.key.value })
        assertTrue(CorrectionMemory.EMPTY.merchantEntries.isEmpty())
    }

    @Test
    fun `a first label is not conflicted`() {
        val first = rememberLabel(null, cafeKey, Categories.FOOD, LABEL_DAY, applyToAll = false)
        assertEquals(MemoryEntry(cafeKey, Categories.FOOD, LABEL_DAY, conflicted = false), first)
    }

    @Test
    fun `a different label without apply to all marks the key conflicted, and the latest label wins`() {
        val first = rememberLabel(null, cafeKey, Categories.FOOD, LABEL_DAY, applyToAll = false)
        val second = rememberLabel(first, cafeKey, Categories.GROCERIES, LABEL_DAY.plusDays(1), applyToAll = false)
        assertEquals(Categories.GROCERIES, second.categoryKey)
        assertEquals(LABEL_DAY.plusDays(1), second.labelledOn)
        assertTrue(second.conflicted)
    }

    @Test
    fun `the same label again keeps the flag as it was`() {
        val clean = rememberLabel(null, cafeKey, Categories.FOOD, LABEL_DAY, applyToAll = false)
        assertFalse(rememberLabel(clean, cafeKey, Categories.FOOD, LABEL_DAY.plusDays(1), applyToAll = false).conflicted)

        val conflicted = clean.copy(conflicted = true)
        assertTrue(rememberLabel(conflicted, cafeKey, Categories.FOOD, LABEL_DAY.plusDays(1), applyToAll = false).conflicted)
    }

    @Test
    fun `a label is marked as given to a person only when the app says so`() {
        val rohanKey = MemoryKey(MemoryKeyType.MERCHANT_KEY, "ROHAN MEHRA")
        assertTrue(rememberLabel(null, rohanKey, Categories.RENT, LABEL_DAY, applyToAll = false, fromPerson = true).fromPerson)
        assertFalse(rememberLabel(null, cafeKey, Categories.FOOD, LABEL_DAY, applyToAll = false).fromPerson)
    }

    @Test
    fun `apply to all settles a conflict`() {
        val conflicted = MemoryEntry(rohanUpi, Categories.FOOD, LABEL_DAY, conflicted = true)
        val settled = rememberLabel(conflicted, rohanUpi, Categories.RENT, LABEL_DAY.plusDays(2), applyToAll = true)
        assertEquals(MemoryEntry(rohanUpi, Categories.RENT, LABEL_DAY.plusDays(2), conflicted = false), settled)
    }

    @Test
    fun `the current entry must belong to the same key`() {
        val cafe = rememberLabel(null, cafeKey, Categories.FOOD, LABEL_DAY, applyToAll = false)
        assertFailsWith<IllegalArgumentException> { rememberLabel(cafe, rohanUpi, Categories.RENT, LABEL_DAY, applyToAll = false) }
        // The same key written another way is fine.
        val sameKey = MemoryKey(MemoryKeyType.MERCHANT_KEY, "RIVERSIDECAFE")
        assertTrue(rememberLabel(cafe, sameKey, Categories.GROCERIES, LABEL_DAY, applyToAll = false).conflicted)
    }
}
