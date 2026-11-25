package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.Categoriser
import io.github.hisham1404.kanakku.parser.categories.CategoryDecision
import io.github.hisham1404.kanakku.parser.categories.CategoryLayer
import io.github.hisham1404.kanakku.parser.categories.CategoryRule
import io.github.hisham1404.kanakku.parser.categories.CorrectionMemory
import io.github.hisham1404.kanakku.parser.categories.KnownMerchant
import io.github.hisham1404.kanakku.parser.categories.MemoryEntry
import io.github.hisham1404.kanakku.parser.categories.MemoryKey
import io.github.hisham1404.kanakku.parser.categories.MemoryKeyType
import io.github.hisham1404.kanakku.parser.categories.MerchantDictionary
import io.github.hisham1404.kanakku.parser.categories.RuleField
import io.github.hisham1404.kanakku.parser.categories.RuleMatch
import io.github.hisham1404.kanakku.parser.ledger.Kind
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Why a row has its category, read back from what the transactions table stores: the layer, the
 * score and the categoriser's own reason. The last tests run the real categoriser, so a change to
 * its words shows up here. The payees and rules are invented.
 */
class CategoryReasonTest {

    private val labelledOn = LocalDate.of(2026, 10, 17)
    private val noMerchants = MerchantDictionary(emptyList())

    /** What the transactions table stores for [decision], read back. */
    private fun readBack(decision: CategoryDecision?): CategoryReason {
        val stored = requireNotNull(decision) { "A spend always gets a decision" }
        return categoryReason(stored.layer, stored.score, stored.reason)
    }

    @Test
    fun everyLayerHasItsReason() {
        assertEquals(
            CategoryReason.YourRule("contains RIVERSIDE"),
            categoryReason(CategoryLayer.USER_RULE, 1.0, "Your rule: contains RIVERSIDE"),
        )
        assertEquals(
            CategoryReason.YourEarlierChoice(labelledOn),
            categoryReason(CategoryLayer.CORRECTION, 0.98, "You labelled this merchant before, on 17 Oct 2026"),
        )
        assertEquals(CategoryReason.MerchantList, categoryReason(CategoryLayer.DICTIONARY, 0.90, "Dictionary: Riverside Cafe"))
        assertEquals(CategoryReason.SimilarName(86), categoryReason(CategoryLayer.FUZZY, 0.86, "Similar to Hilltop Mart (86%)"))
        assertEquals(CategoryReason.ModelGuess(88), categoryReason(CategoryLayer.MODEL, 0.88, null))
        assertEquals(CategoryReason.PaymentToPerson, categoryReason(CategoryLayer.PERSON_DEFAULT, 0.50, "Payment to a person"))
        assertEquals(CategoryReason.ChosenByYou, categoryReason(CategoryLayer.MANUAL, 1.0, "You chose this category"))
        assertEquals(CategoryReason.NoMatch, categoryReason(CategoryLayer.NONE, 0.0, "The SMS names no payee to go by"))
        assertEquals(CategoryReason.ByKind, categoryReason(CategoryLayer.KIND, 1.0, "Bank fees always go to Fees and charges"))
    }

    @Test
    fun aPastLabelWhoseDayCannotBeReadHasNoDay() {
        val noDay = CategoryReason.YourEarlierChoice(chosenOn = null)
        assertEquals(noDay, categoryReason(CategoryLayer.CORRECTION, 0.98, "You labelled this merchant before"))
        assertEquals(noDay, categoryReason(CategoryLayer.CORRECTION, 0.98, "You labelled this merchant before, on 31 Foo 2026"))
        assertEquals(noDay, categoryReason(CategoryLayer.CORRECTION, 0.98, null))
    }

    @Test
    fun scoresShowAsWholePercentsRoundedDown() {
        // 0.9199 is not sure enough to decide, so it must never read as the 92% that decides.
        assertEquals(CategoryReason.SimilarName(91), categoryReason(CategoryLayer.FUZZY, 0.9199, null))
        assertEquals(CategoryReason.SimilarName(92), categoryReason(CategoryLayer.FUZZY, 0.92, null))
        assertEquals(CategoryReason.ModelGuess(0), categoryReason(CategoryLayer.MODEL, null, null))
    }

    @Test
    fun aRuleReadsBackAsTheRuleInWords() {
        val rule = CategoryRule(1, RuleField.ANY, RuleMatch.CONTAINS, "RIVERSIDE", Categories.FOOD, createdAt = Instant.EPOCH)
        val categoriser = Categoriser(noMerchants, rules = listOf(rule))
        val decision = categoriser.categorise(Kind.SPEND, "RIVERSIDE CAFE", null, Channel.CARD)
        assertEquals(CategoryReason.YourRule("contains RIVERSIDE"), readBack(decision))
    }

    @Test
    fun aPastLabelReadsBackWithItsDay() {
        val byName = MemoryEntry(MemoryKey(MemoryKeyType.MERCHANT_KEY, "RIVERSIDE CAFE"), Categories.FOOD, labelledOn)
        val plain = Categoriser(noMerchants, memory = CorrectionMemory(listOf(byName)))
        assertEquals(
            CategoryReason.YourEarlierChoice(labelledOn),
            readBack(plain.categorise(Kind.SPEND, "RIVERSIDE CAFE", null, Channel.CARD)),
        )

        // Labelled two different ways: the latest label is only a suggestion, and keeps its day.
        val twoWays = Categoriser(noMerchants, memory = CorrectionMemory(listOf(byName.copy(conflicted = true))))
        val conflicted = requireNotNull(twoWays.categorise(Kind.SPEND, "RIVERSIDE CAFE", null, Channel.CARD))
        assertEquals(CategoryLayer.CORRECTION, conflicted.layer)
        assertEquals(CategoryReason.YourEarlierChoice(labelledOn), readBack(conflicted))

        // Labelled by its UPI ID.
        val byUpiId = MemoryEntry(MemoryKey(MemoryKeyType.VPA, "riversidecafe@okexample"), Categories.FOOD, labelledOn)
        val upi = Categoriser(noMerchants, memory = CorrectionMemory(listOf(byUpiId)))
        assertEquals(
            CategoryReason.YourEarlierChoice(labelledOn),
            readBack(upi.categorise(Kind.SPEND, null, "riversidecafe@okexample", Channel.UPI)),
        )
    }

    @Test
    fun aSimilarNameReadsBackAsTheCategoriserRoundsIt() {
        val dictionary = MerchantDictionary(listOf(KnownMerchant("Hilltop Mart", Categories.GROCERIES)))
        val categoriser = Categoriser(dictionary, similarity = { _, _ -> 0.9199 })
        val decision = requireNotNull(categoriser.categorise(Kind.SPEND, "HILLTOP STORES", null, Channel.CARD))
        assertEquals(CategoryLayer.FUZZY, decision.layer)
        assertTrue("(91%)" in decision.reason, decision.reason)
        assertEquals(CategoryReason.SimilarName(91), readBack(decision))
    }

    @Test
    fun aFeeReadsBackAsChosenByItsKind() {
        val decision = Categoriser(noMerchants).categorise(Kind.FEE, "SMS ALERT CHARGES", null)
        assertEquals(CategoryReason.ByKind, readBack(decision))
    }
}
