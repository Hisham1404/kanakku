package io.github.hisham1404.kanakku.parser.categories

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MerchantDictionaryTest {

    // The bundled dictionary, parser/src/main/resources/merchants.json

    private val bundled = MerchantDictionary.bundled()

    @Test
    fun `the bundled dictionary parses and holds a few hundred merchants`() {
        assertTrue(bundled.merchants.size in 150..250, "${bundled.merchants.size} merchants")
    }

    @Test
    fun `every bundled merchant's category exists`() {
        val keys = Categories.DEFAULT.map { it.key }.toSet()
        val unknown = bundled.merchants.filter { it.category !in keys }.map { "${it.name}: ${it.category}" }
        assertTrue(unknown.isEmpty(), "Unknown categories:\n" + unknown.joinToString("\n"))
    }

    @Test
    fun `no name or alias in the bundled dictionary belongs to two merchants`() {
        // Keys are matched without spaces, so they are compared that way here too. `distinct()` keeps
        // one of each merchant, so a group with two or more is a key shared by different merchants.
        val shared = bundled.keys.groupBy { it.key.replace(" ", "") }
            .filter { (_, entries) -> entries.map { it.merchant }.distinct().size > 1 }
            .map { (key, entries) -> "$key: " + entries.joinToString { it.merchant.name } }
        assertTrue(shared.isEmpty(), "Keys used by more than one merchant:\n" + shared.joinToString("\n"))
    }

    @Test
    fun `every bundled merchant is found by its own name`() {
        for (merchant in bundled.merchants) {
            val key = assertNotNull(merchantKey(merchant.name), "${merchant.name} cleans to nothing")
            assertSame(merchant, bundled.find(key), merchant.name)
        }
    }

    @Test
    fun `bundled names are unique and no alias is a UPI ID`() {
        val names = bundled.merchants.map { it.name.uppercase() }
        assertEquals(names.size, names.toSet().size, "A name is listed twice")
        val withAt = bundled.merchants.flatMap { it.aliases }.filter { '@' in it }
        assertTrue(withAt.isEmpty(), "Aliases are names, never UPI IDs: $withAt")
    }

    // Any dictionary

    @Test
    fun `a dictionary file is read with unknown fields ignored and aliases optional`() {
        val text = """
            {
              "version": 1,
              "note": "invented merchants",
              "merchants": [
                {"name": "RIVERSIDE CAFE", "category": "food", "aliases": ["RIVERSIDE CAFES PVT LTD"], "since": 2026},
                {"name": "MANGO MART", "category": "groceries"}
              ]
            }
        """.trimIndent()
        val dictionary = MerchantDictionary.parse(text)
        assertEquals(
            listOf(
                KnownMerchant("RIVERSIDE CAFE", Categories.FOOD, listOf("RIVERSIDE CAFES PVT LTD")),
                KnownMerchant("MANGO MART", Categories.GROCERIES),
            ),
            dictionary.merchants,
        )
        assertEquals(listOf("RIVERSIDE CAFE", "RIVERSIDE CAFES", "MANGO MART"), dictionary.keys.map { it.key })
    }

    @Test
    fun `merchants are found by name or alias, ignoring spaces`() {
        assertEquals("RIVERSIDE CAFE", TEST_DICTIONARY.find("RIVERSIDE CAFE")?.name)
        assertEquals("RIVERSIDE CAFE", TEST_DICTIONARY.find("RIVERSIDECAFE")?.name)
        assertEquals("RIVERSIDE CAFE", TEST_DICTIONARY.find("RIVERSIDE CAFES")?.name)
        assertEquals("NIMBUS CLOUD", TEST_DICTIONARY.find("NIMBUS CLOUD SYSTEMS")?.name)
        assertNull(TEST_DICTIONARY.find("RIVERSIDE"))
        assertNull(TEST_DICTIONARY.find(null))
        assertNull(TEST_DICTIONARY.find(""))
    }

    @Test
    fun `a name cut inside its last word is found when only one merchant fits`() {
        assertEquals("NIMBUS CLOUD", TEST_DICTIONARY.findCutShort("NIMBUS CLOUD SYS")?.name)
        assertEquals("MANGO MART", TEST_DICTIONARY.findCutShort("MANGO MART RET")?.name)
        // Whole words are find's job, and a cut needs 2 or more words and 3 or more letters in the last.
        assertNull(TEST_DICTIONARY.findCutShort("NIMBUS CLOUD"))
        assertNull(TEST_DICTIONARY.findCutShort("NIMBUS CL"))
        assertNull(TEST_DICTIONARY.findCutShort("NIMBUS"))
        assertNull(TEST_DICTIONARY.findCutShort("CLOUD SYS"))
        assertNull(TEST_DICTIONARY.findCutShort(null))
    }

    @Test
    fun `when two merchants share a key the one listed first keeps it`() {
        val first = KnownMerchant("MANGO MART", Categories.GROCERIES)
        val second = KnownMerchant("MANGO MART EXPRESS", Categories.FOOD, listOf("MANGO MART"))
        assertSame(first, MerchantDictionary(listOf(first, second)).find("MANGO MART"))
        assertSame(second, MerchantDictionary(listOf(first, second)).find("MANGO MART EXPRESS"))
    }
}
