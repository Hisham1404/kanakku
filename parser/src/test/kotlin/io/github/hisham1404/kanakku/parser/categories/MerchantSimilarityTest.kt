package io.github.hisham1404.kanakku.parser.categories

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MerchantSimilarityTest {

    @Test
    fun `a name with a place after it scores high`() {
        val score = merchantSimilarity("RIVERSIDE CAFE PUNE", "RIVERSIDE CAFE")
        assertTrue(score >= Categoriser.DECIDE_AT, "score $score")
        assertEquals(0.80 + 0.20 * 13 / 17, score, 1e-9)
    }

    @Test
    fun `unrelated names score low`() {
        for ((a, b) in listOf("RIVERSIDE CAFE" to "NIMBUS CLOUD", "MANGO MART" to "ROHAN MEHRA", "KAVYA REDDY" to "NIMBUS CLOUD")) {
            val score = merchantSimilarity(a, b)
            assertTrue(score < 0.5, "$a and $b scored $score")
        }
    }

    @Test
    fun `the same name scores 1`() {
        assertEquals(1.0, merchantSimilarity("MANGO MART", "MANGO MART"))
    }

    @Test
    fun `the same words in another order score 1`() {
        assertEquals(1.0, merchantSimilarity("MART MANGO", "MANGO MART"))
    }

    @Test
    fun `spaces do not matter`() {
        assertEquals(1.0, merchantSimilarity("RIVERSIDECAFE", "RIVERSIDE CAFE"))
    }

    @Test
    fun `a typo scores by the edits it takes`() {
        // One missing letter in 14 characters.
        assertEquals(1.0 - 1.0 / 14, merchantSimilarity("RIVERSDE CAFE", "RIVERSIDE CAFE"), 1e-9)
    }

    @Test
    fun `a short name inside a long one stays a suggestion`() {
        val score = merchantSimilarity("MANGO", "MANGO TREE BAKERY")
        assertEquals(0.80 + 0.20 * 5 / 15, score, 1e-9)
        assertTrue(score < Categoriser.DECIDE_AT)
    }

    @Test
    fun `a name cut short at its last word still contains`() {
        assertEquals(0.80 + 0.20 * 15 / 18, merchantSimilarity("NIMBUS CLOUD SYST", "NIMBUS CLOUD SYSTEMS"), 1e-9)
    }

    @Test
    fun `a payee missing the first or a middle word of a known name is not contained in it`() {
        // As a payee against a known name, the shorter payee's words must be the name's first words.
        assertTrue(payeeSimilarity("CLOUD SYSTEMS", "NIMBUS CLOUD SYSTEMS") < Categoriser.SUGGEST_AT)
        assertTrue(payeeSimilarity("MANGO RETAIL", "MANGO MART RETAIL") < Categoriser.SUGGEST_AT)
        // The score that does not know which key is the payee still counts them.
        assertEquals(0.80 + 0.20 * 12 / 18, merchantSimilarity("CLOUD SYSTEMS", "NIMBUS CLOUD SYSTEMS"), 1e-9)
    }

    @Test
    fun `a payee at the start of a known name, or holding it, scores as before`() {
        assertEquals(0.80 + 0.20 * 15 / 18, payeeSimilarity("NIMBUS CLOUD SYST", "NIMBUS CLOUD SYSTEMS"), 1e-9)
        assertEquals(0.80 + 0.20 * 5 / 15, payeeSimilarity("MANGO", "MANGO TREE BAKERY"), 1e-9)
        assertEquals(0.80 + 0.20 * 13 / 17, payeeSimilarity("RIVERSIDE CAFE PUNE", "RIVERSIDE CAFE"), 1e-9)
        assertEquals(0.80 + 0.20 * 10 / 16, payeeSimilarity("ROHAN MEHRA CLINIC", "ROHAN MEHRA"), 1e-9)
    }

    @Test
    fun `a single word is not taken as the start of a longer one`() {
        // Only the edit score counts here: one letter missing out of 5, and out of 4.
        assertEquals(0.8, merchantSimilarity("MANG", "MANGO"), 1e-9)
        assertEquals(0.75, merchantSimilarity("ROH", "ROHA"), 1e-9)
    }

    @Test
    fun `a lone business word counts for nothing`() {
        val score = merchantSimilarity("CAFE", "RIVERSIDE CAFE")
        assertTrue(score < 0.5, "score $score")
    }

    @Test
    fun `two people whose names differ by a letter or two stay below the deciding score`() {
        val score = merchantSimilarity("ROHAN MEHRA", "ROHIT MEHRA")
        assertEquals(1.0 - 2.0 / 11, score, 1e-9)
        assertTrue(score < Categoriser.DECIDE_AT)
    }

    @Test
    fun `the score is the same both ways`() {
        val pairs = listOf(
            "RIVERSIDE CAFE PUNE" to "RIVERSIDE CAFE",
            "MANGO" to "MANGO TREE BAKERY",
            "NIMBUS CLOUD SYST" to "NIMBUS CLOUD SYSTEMS",
            "ROHAN MEHRA" to "ROHIT MEHRA",
            "RIVERSDE CAFE" to "RIVERSIDE CAFE",
        )
        for ((a, b) in pairs) assertEquals(merchantSimilarity(a, b), merchantSimilarity(b, a), "$a / $b")
    }

    @Test
    fun `every score is between 0 and 1`() {
        val keys = listOf("RIVERSIDE CAFE", "MANGO MART", "NIMBUS CLOUD", "ROHAN MEHRA", "KAVYA REDDY", "A", "MANGO")
        for (a in keys) {
            for (b in keys) {
                val score = merchantSimilarity(a, b)
                assertTrue(score in 0.0..1.0, "$a / $b scored $score")
            }
        }
    }

    @Test
    fun `an empty key scores 0`() {
        assertEquals(0.0, merchantSimilarity("", "MANGO MART"))
        assertEquals(0.0, merchantSimilarity("MANGO MART", "   "))
        assertEquals(0.0, merchantSimilarity("", ""))
    }

    @Test
    fun `the edit distance counts added, removed and changed letters`() {
        assertEquals(3, levenshtein("KITTEN", "SITTING"))
        assertEquals(3, levenshtein("", "ABC"))
        assertEquals(3, levenshtein("ABC", ""))
        assertEquals(0, levenshtein("MANGO", "MANGO"))
        assertEquals(1, levenshtein("MANGO", "MANGOS"))
    }
}
