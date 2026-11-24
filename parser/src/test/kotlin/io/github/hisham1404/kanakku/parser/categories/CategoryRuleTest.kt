package io.github.hisham1404.kanakku.parser.categories

import io.github.hisham1404.kanakku.parser.Channel
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CategoryRuleTest {

    private val narration = "UPI/DR/000000000001/RIVERSIDE CAFE/XYZB"
    private val cafe = cleanMerchant(narration, "riversidecafe@okexample")

    @Test
    fun `contains, is and starts with ignore capitals`() {
        assertTrue(rule("riverside", Categories.FOOD, match = RuleMatch.CONTAINS).matches(cafe, narration))
        assertTrue(rule("riverside cafe", Categories.FOOD, RuleField.MERCHANT_KEY, RuleMatch.EQUALS).matches(cafe, narration))
        assertTrue(rule("River", Categories.FOOD, RuleField.MERCHANT_KEY, RuleMatch.STARTS_WITH).matches(cafe, narration))
        assertFalse(rule("CAFE", Categories.FOOD, RuleField.MERCHANT_KEY, RuleMatch.STARTS_WITH).matches(cafe, narration))
        assertFalse(rule("RIVERSIDE", Categories.FOOD, RuleField.MERCHANT_KEY, RuleMatch.EQUALS).matches(cafe, narration))
    }

    @Test
    fun `the merchant key is compared without spaces or punctuation`() {
        val fromUpiId = cleanMerchant(null, "riversidecafe@okexample")
        assertEquals("RIVERSIDECAFE", fromUpiId.key)
        assertTrue(rule("Riverside Cafe", Categories.FOOD, RuleField.MERCHANT_KEY, RuleMatch.EQUALS).matches(fromUpiId, null))
        assertTrue(rule("riverside-cafe", Categories.FOOD, RuleField.MERCHANT_KEY, RuleMatch.EQUALS).matches(cafe, narration))
    }

    @Test
    fun `a merchant pattern is read by the key's own word rules`() {
        // The key of MANGO 24X7 MART is MANGO MART, because a word that is mostly digits is left out.
        // The pattern loses it the same way, so "Mango 24x7" looks for MANGO.
        val shop = cleanMerchant("MANGO 24X7 MART", null, Channel.CARD)
        assertEquals("MANGO MART", shop.key)
        assertTrue(rule("Mango 24x7", Categories.FOOD, RuleField.MERCHANT_KEY).matches(shop, "MANGO 24X7 MART"))
    }

    @Test
    fun `the payee field reads the counterparty as the SMS wrote it`() {
        assertTrue(rule("/DR/", Categories.FOOD, RuleField.COUNTERPARTY).matches(cafe, narration))
        assertTrue(rule("upi/dr", Categories.FOOD, RuleField.COUNTERPARTY, RuleMatch.STARTS_WITH).matches(cafe, narration))
        assertFalse(rule("/DR/", Categories.FOOD, RuleField.MERCHANT_KEY).matches(cafe, narration))
        assertFalse(rule("RIVERSIDE", Categories.FOOD, RuleField.COUNTERPARTY).matches(cafe, null))
    }

    @Test
    fun `the UPI ID field reads the UPI ID`() {
        assertTrue(rule("riversidecafe@okexample", Categories.FOOD, RuleField.VPA, RuleMatch.EQUALS).matches(cafe, narration))
        assertTrue(rule("RIVERSIDECAFE@", Categories.FOOD, RuleField.VPA, RuleMatch.STARTS_WITH).matches(cafe, narration))
        assertFalse(rule("riverside", Categories.FOOD, RuleField.VPA).matches(cleanMerchant("RIVERSIDE CAFE", null), "RIVERSIDE CAFE"))
    }

    @Test
    fun `any field matches when one of the three does`() {
        assertTrue(rule("/DR/", Categories.FOOD).matches(cafe, narration))
        assertTrue(rule("@okexample", Categories.FOOD).matches(cafe, narration))
        assertTrue(rule("RIVERSIDECAFE", Categories.FOOD).matches(cafe, narration))
        assertFalse(rule("MANGO", Categories.FOOD).matches(cafe, narration))
    }

    @Test
    fun `a blank pattern never matches`() {
        assertFalse(rule("", Categories.FOOD).matches(cafe, narration))
        assertFalse(rule("   ", Categories.FOOD).matches(cafe, narration))
        assertFalse(rule(" - ", Categories.FOOD, RuleField.MERCHANT_KEY).matches(cafe, narration))
    }

    @Test
    fun `a payee with nothing to read matches no rule`() {
        val nobody = cleanMerchant(null, null)
        for (field in RuleField.entries) assertFalse(rule("RIVERSIDE", Categories.FOOD, field).matches(nobody, null), field.name)
    }

    @Test
    fun `a rule describes itself in plain words`() {
        assertEquals("contains RIVERSIDE", rule(" RIVERSIDE ", Categories.FOOD).describe())
        assertEquals("merchant is RIVERSIDE CAFE", rule("RIVERSIDE CAFE", Categories.FOOD, RuleField.MERCHANT_KEY, RuleMatch.EQUALS).describe())
        assertEquals("payee contains MANGO", rule("MANGO", Categories.FOOD, RuleField.COUNTERPARTY).describe())
        assertEquals("UPI ID starts with rohan", rule("rohan", Categories.FOOD, RuleField.VPA, RuleMatch.STARTS_WITH).describe())
    }

    @Test
    fun `rules are tried by priority, then age, then id`() {
        val early = Instant.parse("2026-11-01T04:30:00Z")
        val late = Instant.parse("2026-11-08T04:30:00Z")
        val rules = listOf(
            rule("A", Categories.FOOD, id = 1, priority = 0, createdAt = early),
            rule("B", Categories.FOOD, id = 2, priority = 2, createdAt = late),
            rule("C", Categories.FOOD, id = 4, priority = 2, createdAt = early),
            rule("D", Categories.FOOD, id = 3, priority = 2, createdAt = early),
            rule("E", Categories.FOOD, id = 5, priority = -1, createdAt = early),
        )
        assertEquals(listOf(3L, 4L, 2L, 1L, 5L), inRuleOrder(rules).map { it.id })
    }
}
