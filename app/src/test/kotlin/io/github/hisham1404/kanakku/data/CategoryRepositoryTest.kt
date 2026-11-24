package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.CategoryDecision
import io.github.hisham1404.kanakku.parser.categories.CategoryLayer
import io.github.hisham1404.kanakku.parser.categories.MemoryKeyType
import io.github.hisham1404.kanakku.parser.categories.RuleField
import io.github.hisham1404.kanakku.parser.categories.RuleMatch
import io.github.hisham1404.kanakku.parser.categories.cleanMerchant
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.LedgerEntry
import io.github.hisham1404.kanakku.parser.ledger.LedgerRow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * What a review answer teaches the categoriser (decision 13), and that the next ledger pipeline
 * files the payee by it. Every payee is made up.
 */
class CategoryRepositoryTest {
    private val ledger = FakeLedger { 5_000L }
    private val categories = ledger.categories
    private val today = LocalDate.of(2026, 11, 21)

    private val kavya = cleanMerchant("KAVYA VERMA", "kavya.verma@okexample", Channel.UPI)
    private val cinema = cleanMerchant("STARLINE CINEMAS", null, Channel.CARD)

    /** How a pipeline built now files a payment to [counterparty]. */
    private suspend fun categoryOf(counterparty: String, vpa: String?, channel: Channel): CategoryDecision {
        val entry = LedgerEntry(
            id = 1,
            rawSmsId = 1,
            bank = Bank.ICICI,
            accountId = null,
            accountType = null,
            accountDigits = "512",
            amountPaise = 45_000,
            direction = Direction.DEBIT,
            kind = Kind.SPEND,
            date = today,
            receivedAt = Instant.parse("2026-11-21T04:45:00Z"),
            channel = channel,
            counterparty = counterparty,
            vpa = vpa,
        )
        return assertNotNull(ledger.inputs.pipeline().refresh(LedgerRow(entry, "A payment", kindSure = true)).category)
    }

    @Test
    fun `a label is remembered under the payee's UPI ID and merchant key, and the next payment is filed by it`() = runTest {
        assertTrue(kavya.isPerson)

        categories.learn(kavya, Categories.GIFTS, always = false, today)

        val remembered = ledger.memory.all()
        assertEquals(setOf(MemoryKeyType.VPA, MemoryKeyType.MERCHANT_KEY), remembered.map { it.keyType }.toSet())
        assertTrue(remembered.all { it.categoryKey == Categories.GIFTS && !it.conflicted && it.fromPerson && it.labelledOn == today })
        assertTrue(ledger.rules.rules.isEmpty(), "Only Always saves a rule")
        val decision = categoryOf("KAVYA VERMA", "kavya.verma@okexample", Channel.UPI)
        assertEquals(Categories.GIFTS, decision.categoryKey)
        assertEquals(CategoryLayer.CORRECTION, decision.layer)
        assertFalse(decision.needsReview)
    }

    @Test
    fun `a different label for the same payee, without Always, marks it as labelled two ways`() = runTest {
        categories.learn(kavya, Categories.GIFTS, always = false, today)
        categories.learn(kavya, Categories.FOOD, always = false, today.plusDays(1))

        assertTrue(ledger.memory.all().all { it.categoryKey == Categories.FOOD && it.conflicted })
        val decision = categoryOf("KAVYA VERMA", "kavya.verma@okexample", Channel.UPI)
        assertEquals(Categories.FOOD, decision.categoryKey)
        assertTrue(decision.needsReview)
    }

    @Test
    fun `Always saves one rule for a person's UPI ID, and a second Always updates it`() = runTest {
        categories.learn(kavya, Categories.GIFTS, always = true, today)
        categories.learn(kavya, Categories.FOOD, always = true, today.plusDays(1))

        val rule = ledger.rules.rules.single()
        assertEquals(RuleField.VPA, rule.field)
        assertEquals(RuleMatch.EQUALS, rule.match)
        assertEquals("kavya.verma@okexample", rule.pattern)
        assertEquals(Categories.FOOD, rule.categoryKey)
        assertTrue(ledger.memory.all().none { it.conflicted })
        val decision = categoryOf("KAVYA VERMA", "kavya.verma@okexample", Channel.UPI)
        assertEquals(Categories.FOOD, decision.categoryKey)
        assertEquals(CategoryLayer.USER_RULE, decision.layer)
    }

    @Test
    fun `Always for a shop saves a rule for its merchant key`() = runTest {
        assertFalse(cinema.isPerson)

        categories.learn(cinema, Categories.ENTERTAINMENT, always = true, today)

        val rule = ledger.rules.rules.single()
        assertEquals(RuleField.MERCHANT_KEY, rule.field)
        assertEquals(cinema.key, rule.pattern)
        val decision = categoryOf("STARLINE CINEMAS", vpa = null, Channel.CARD)
        assertEquals(Categories.ENTERTAINMENT, decision.categoryKey)
        assertEquals(CategoryLayer.USER_RULE, decision.layer)
    }
}
