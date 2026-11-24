package io.github.hisham1404.kanakku.parser.categories

import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.TestAccounts
import io.github.hisham1404.kanakku.parser.ledger.entry
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CategoriserTest {

    private val categoriser = Categoriser(TEST_DICTIONARY)

    /** A spend's decision, which is never null. */
    private fun Categoriser.spend(counterparty: String?, vpa: String? = null, channel: Channel? = Channel.UPI): CategoryDecision =
        assertNotNull(categorise(Kind.SPEND, counterparty, vpa, channel))

    /** A similarity that gives [score] to the known name [to] and 0 to every other, so a test sets the exact score. */
    private fun scoreFor(to: String, score: Double): (String, String) -> Double = { _, known -> if (known == to) score else 0.0 }

    private fun memoryOf(vararg entries: MemoryEntry) = CorrectionMemory(entries.toList())

    @Test
    fun `the layer names the app stores`() {
        assertEquals(
            listOf("USER_RULE", "CORRECTION", "DICTIONARY", "FUZZY", "MODEL", "PERSON_DEFAULT", "MANUAL", "NONE", "KIND"),
            CategoryLayer.entries.map { it.name },
        )
    }

    // Kinds

    @Test
    fun `kinds that only move money get no category`() {
        for (kind in listOf(Kind.INCOME, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT)) {
            assertNull(categoriser.categorise(kind, "RIVERSIDE CAFE", null), kind.name)
        }
    }

    @Test
    fun `a fee goes to fees and a cash withdrawal to cash, whatever the payee`() {
        val withRule = Categoriser(TEST_DICTIONARY, rules = listOf(rule("RIVERSIDE", Categories.ENTERTAINMENT)))

        val fee = assertNotNull(withRule.categorise(Kind.FEE, "RIVERSIDE CAFE", null))
        assertEquals(Categories.FEES, fee.categoryKey)
        assertEquals(CategoryLayer.KIND, fee.layer)
        assertEquals(1.0, fee.score)
        assertFalse(fee.needsReview)
        assertEquals("Bank fees always go to Fees and charges", fee.reason)

        val cash = assertNotNull(withRule.categorise(Kind.CASH_WITHDRAWAL, null, null, Channel.ATM))
        assertEquals(Categories.CASH, cash.categoryKey)
        assertEquals(CategoryLayer.KIND, cash.layer)
        assertFalse(cash.needsReview)
    }

    // Layer 1: rules

    @Test
    fun `a rule decides, before the dictionary`() {
        val withRule = Categoriser(TEST_DICTIONARY, rules = listOf(rule("RIVERSIDE", Categories.ENTERTAINMENT, id = 7)))
        val decision = withRule.spend("RIVERSIDE CAFE")
        assertEquals(Categories.ENTERTAINMENT, decision.categoryKey)
        assertEquals(CategoryLayer.USER_RULE, decision.layer)
        assertEquals(1.0, decision.score)
        assertEquals("Your rule: contains RIVERSIDE", decision.reason)
        assertFalse(decision.needsReview)
        assertEquals(7L, decision.ruleId)
    }

    @Test
    fun `the highest priority rule wins, then the oldest`() {
        val rules = listOf(
            rule("MANGO", Categories.GROCERIES, id = 1, priority = 0, createdAt = Instant.parse("2026-11-01T04:30:00Z")),
            rule("MART", Categories.SHOPPING, id = 2, priority = 5, createdAt = Instant.parse("2026-11-03T04:30:00Z")),
            rule("MANGO MART", Categories.FOOD, id = 3, priority = 5, createdAt = Instant.parse("2026-11-02T04:30:00Z")),
        )
        val decision = Categoriser(TEST_DICTIONARY, rules = rules).spend("MANGO MART")
        assertEquals(Categories.FOOD, decision.categoryKey)
        assertEquals(3L, decision.ruleId)
    }

    @Test
    fun `a rule beats your past labels`() {
        val decision = Categoriser(
            TEST_DICTIONARY,
            rules = listOf(rule("RIVERSIDE", Categories.ENTERTAINMENT)),
            memory = memoryOf(merchantLabel("RIVERSIDE CAFE", Categories.GROCERIES)),
        ).spend("RIVERSIDE CAFE")
        assertEquals(CategoryLayer.USER_RULE, decision.layer)
        assertEquals(Categories.ENTERTAINMENT, decision.categoryKey)
    }

    @Test
    fun `a rule can read the UPI ID`() {
        val rules = listOf(rule("rohan.mehra@okexample", Categories.RENT, field = RuleField.VPA, match = RuleMatch.EQUALS))
        val decision = Categoriser(TEST_DICTIONARY, rules = rules).spend("ROHAN MEHRA", "rohan.mehra@okexample")
        assertEquals(Categories.RENT, decision.categoryKey)
        assertEquals("Your rule: UPI ID is rohan.mehra@okexample", decision.reason)
    }

    // Layer 2: your past labels

    @Test
    fun `your label for the UPI ID comes first`() {
        val memory = memoryOf(
            merchantLabel("RIVERSIDE CAFE", Categories.GROCERIES),
            upiLabel("riversidecafe@okexample", Categories.ENTERTAINMENT),
        )
        val decision = Categoriser(TEST_DICTIONARY, memory = memory).spend("RIVERSIDE CAFE", "riversidecafe@okexample")
        assertEquals(Categories.ENTERTAINMENT, decision.categoryKey)
        assertEquals(CategoryLayer.CORRECTION, decision.layer)
        assertEquals(0.98, decision.score)
        assertEquals("You labelled this UPI ID before, on 5 Nov 2026", decision.reason)
        assertFalse(decision.needsReview)
    }

    @Test
    fun `your label for the merchant beats the dictionary`() {
        val labelled = Categoriser(TEST_DICTIONARY, memory = memoryOf(merchantLabel("RIVERSIDE CAFE", Categories.GROCERIES)))
        val decision = labelled.spend("PAY*RIVERSIDE CAFE PVT LTD")
        assertEquals(Categories.GROCERIES, decision.categoryKey)
        assertEquals(CategoryLayer.CORRECTION, decision.layer)
        assertEquals("You labelled this merchant before, on 5 Nov 2026", decision.reason)

        // The key RIVERSIDECAFE that a UPI ID gives is the same merchant, spaces aside.
        assertEquals(Categories.GROCERIES, labelled.spend(null, "riversidecafe@okexample").categoryKey)
    }

    @Test
    fun `a payee you labelled two different ways is only a suggestion`() {
        val memory = memoryOf(merchantLabel("RIVERSIDE CAFE", Categories.GROCERIES, conflicted = true))
        val decision = Categoriser(TEST_DICTIONARY, memory = memory).spend("RIVERSIDE CAFE")
        assertEquals(Categories.GROCERIES, decision.categoryKey)
        assertEquals(CategoryLayer.CORRECTION, decision.layer)
        assertEquals(0.70, decision.score)
        assertTrue(decision.needsReview)
        assertEquals(
            "You labelled this merchant two different ways. Your latest label, from 5 Nov 2026, is a suggestion",
            decision.reason,
        )
    }

    @Test
    fun `your label for a person beats the People default`() {
        val memory = memoryOf(upiLabel("rohan.mehra@okexample", Categories.RENT))
        val decision = Categoriser(TEST_DICTIONARY, memory = memory).spend("ROHAN MEHRA", "rohan.mehra@okexample")
        assertEquals(Categories.RENT, decision.categoryKey)
        assertEquals(CategoryLayer.CORRECTION, decision.layer)
        assertFalse(decision.needsReview)
    }

    // Layer 3: the dictionary

    @Test
    fun `the dictionary knows a merchant by its name`() {
        val decision = categoriser.spend("RIVERSIDE CAFE PVT LTD PUNE")
        assertEquals(Categories.FOOD, decision.categoryKey)
        assertEquals(CategoryLayer.DICTIONARY, decision.layer)
        assertEquals(0.90, decision.score)
        assertEquals("Dictionary: RIVERSIDE CAFE", decision.reason)
        assertEquals("RIVERSIDE CAFE", decision.matchedName)
        assertFalse(decision.needsReview)
        assertEquals("RIVERSIDE CAFE", decision.merchant.key)
    }

    @Test
    fun `the dictionary knows a merchant by an alias or a UPI ID`() {
        val byAlias = categoriser.spend("NIMBUS CLOUD SYSTEMS PRIVATE LIMITED", channel = Channel.CARD)
        assertEquals(Categories.SUBSCRIPTIONS, byAlias.categoryKey)
        assertEquals("Dictionary: NIMBUS CLOUD", byAlias.reason)

        val byUpiId = categoriser.spend(null, "nimbuscloud@okexample")
        assertEquals(Categories.SUBSCRIPTIONS, byUpiId.categoryKey)
        assertEquals(CategoryLayer.DICTIONARY, byUpiId.layer)
    }

    @Test
    fun `a dictionary merchant with a two word name is not taken for a person`() {
        val decision = categoriser.spend("NIMBUS CLOUD")
        assertTrue(decision.merchant.isPerson)
        assertEquals(CategoryLayer.DICTIONARY, decision.layer)
    }

    @Test
    fun `a dictionary name the bank cut short is still found`() {
        // SBI cuts UPI payees to 16 characters, so NIMBUS CLOUD SYSTEMS PVT LTD arrives as NIMBUS
        // CLOUD SYS. No business word is left, so it looks like a person.
        val decision = categoriser.spend("NIMBUS CLOUD SYS", channel = Channel.UPI)
        assertTrue(decision.merchant.isPerson)
        assertEquals(Categories.SUBSCRIPTIONS, decision.categoryKey)
        assertEquals(CategoryLayer.DICTIONARY, decision.layer)
        assertEquals("Dictionary: NIMBUS CLOUD (name cut short)", decision.reason)
        assertEquals("NIMBUS CLOUD", decision.matchedName)
        assertFalse(decision.needsReview)
    }

    @Test
    fun `a cut name that could be two merchants is not found`() {
        val dictionary = MerchantDictionary(
            listOf(KnownMerchant("MANGO MART", Categories.GROCERIES), KnownMerchant("MANGO MARTINI", Categories.FOOD)),
        )
        assertEquals(CategoryLayer.PERSON_DEFAULT, Categoriser(dictionary).spend("MANGO MAR").layer)
    }

    @Test
    fun `a whole name at the start of a longer merchant name is not taken as cut short`() {
        // Only a last word cut inside a word counts, so a person never matches a business named after them.
        val dictionary = MerchantDictionary(listOf(KnownMerchant("ROHAN MEHRA JEWELLERS", Categories.SHOPPING)))
        assertEquals(CategoryLayer.PERSON_DEFAULT, Categoriser(dictionary).spend("ROHAN MEHRA").layer)
    }

    @Test
    fun `an Airtel DTH recharge by card goes to bills`() {
        val decision = Categoriser(MerchantDictionary.bundled()).spend("AIRTEL DTH RECHARGE", channel = Channel.CARD)
        assertEquals(Categories.BILLS, decision.categoryKey)
        assertEquals("Airtel Digital TV", decision.matchedName)
    }

    @Test
    fun `an Airtel DTH prepaid payment by card is only a suggestion, as it holds the names of Airtel and Airtel Digital TV`() {
        // AIRTEL PREPAID (phone) covers more of the name than AIRTEL DTH (bills), but either could be right.
        val decision = Categoriser(MerchantDictionary.bundled()).spend("AIRTEL DTH PREPAID", channel = Channel.CARD)
        assertEquals(CategoryLayer.FUZZY, decision.layer)
        assertTrue(decision.score >= Categoriser.DECIDE_AT)
        assertTrue(decision.needsReview)
        assertEquals("Similar to Airtel (96%), but the payee also names Airtel Digital TV", decision.reason)
    }

    // Layer 4: fuzzy match

    @Test
    fun `a close name decides at 0_92`() {
        val decision = Categoriser(TEST_DICTIONARY, similarity = scoreFor("MANGO MART", 0.92)).spend("MANGO MARKET")
        assertEquals(Categories.GROCERIES, decision.categoryKey)
        assertEquals(CategoryLayer.FUZZY, decision.layer)
        assertEquals(0.92, decision.score)
        assertFalse(decision.needsReview)
        assertEquals("Similar to MANGO MART (92%)", decision.reason)
        assertEquals("MANGO MART", decision.matchedName)
    }

    @Test
    fun `just under 0_92 is a suggestion for review`() {
        val decision = Categoriser(TEST_DICTIONARY, similarity = scoreFor("MANGO MART", 0.9199)).spend("MANGO MARKET")
        assertEquals(Categories.GROCERIES, decision.categoryKey)
        assertEquals(CategoryLayer.FUZZY, decision.layer)
        assertTrue(decision.needsReview)
        assertEquals("Similar to MANGO MART (91%)", decision.reason)
    }

    @Test
    fun `0_80 is still a suggestion`() {
        val decision = Categoriser(TEST_DICTIONARY, similarity = scoreFor("MANGO MART", 0.80)).spend("MANGO MARKET")
        assertEquals(CategoryLayer.FUZZY, decision.layer)
        assertEquals(Categories.GROCERIES, decision.categoryKey)
        assertTrue(decision.needsReview)
        assertEquals("Similar to MANGO MART (80%)", decision.reason)
    }

    @Test
    fun `under 0_80 there is no fuzzy match`() {
        val decision = Categoriser(TEST_DICTIONARY, similarity = scoreFor("MANGO MART", 0.7999)).spend("MANGO MARKET")
        assertEquals(CategoryLayer.NONE, decision.layer)
        assertNull(decision.categoryKey)
        assertTrue(decision.needsReview)
    }

    @Test
    fun `with the real similarity a typo decides and a different word suggests`() {
        val typo = categoriser.spend("RIVERSDE CAFE")
        assertEquals(CategoryLayer.FUZZY, typo.layer)
        assertEquals(Categories.FOOD, typo.categoryKey)
        assertFalse(typo.needsReview)
        assertEquals("Similar to RIVERSIDE CAFE (92%)", typo.reason)

        val market = categoriser.spend("MANGO MARKET")
        assertEquals(CategoryLayer.FUZZY, market.layer)
        assertEquals(Categories.GROCERIES, market.categoryKey)
        assertTrue(market.needsReview)
        assertEquals("Similar to MANGO MART (83%)", market.reason)
    }

    @Test
    fun `a payee missing a word from the start or middle of a known name is not decided as that merchant`() {
        // CLOUD SYSTEMS lies inside the alias NIMBUS CLOUD SYSTEMS and MANGO RETAIL inside MANGO MART
        // RETAIL, but without NIMBUS or MART they could be any company.
        assertEquals(CategoryLayer.NONE, categoriser.spend("CLOUD SYSTEMS PVT LTD", channel = Channel.CARD).layer)
        assertEquals(CategoryLayer.NONE, categoriser.spend("MANGO RETAIL PVT LTD", channel = Channel.CARD).layer)
    }

    @Test
    fun `a payee that holds the names of two merchants of different categories is only a suggestion`() {
        val dictionary = MerchantDictionary(
            listOf(
                KnownMerchant("NIMBUS", Categories.PHONE),
                KnownMerchant("NIMBUS TV", Categories.BILLS),
                KnownMerchant("NIMBUS PREPAID", Categories.PHONE),
            ),
        )
        val nimbus = Categoriser(dictionary)
        // NIMBUS PREPAID scores 0.97 and NIMBUS TV 0.91: the payee could be either.
        val both = nimbus.spend("NIMBUS TV PREPAID", channel = Channel.CARD)
        assertEquals(Categories.PHONE, both.categoryKey)
        assertTrue(both.needsReview)
        assertEquals("Similar to NIMBUS PREPAID (97%), but the payee also names NIMBUS TV", both.reason)
        // NIMBUS TV PLUS holds NIMBUS too, but only as part of NIMBUS TV, so NIMBUS TV decides.
        val nested = nimbus.spend("NIMBUS TV PLUS", channel = Channel.CARD)
        assertEquals(Categories.BILLS, nested.categoryKey)
        assertFalse(nested.needsReview)
        assertEquals("Similar to NIMBUS TV (93%)", nested.reason)
    }

    @Test
    fun `on a tie your own label beats the dictionary`() {
        val decision = Categoriser(
            TEST_DICTIONARY,
            memory = memoryOf(merchantLabel("MANGO MARKETS", Categories.SHOPPING)),
            similarity = { _, _ -> 0.95 },
        ).spend("MANGO MARKET")
        assertEquals(Categories.SHOPPING, decision.categoryKey)
        assertEquals("Similar to MANGO MARKETS (95%), which you labelled before", decision.reason)
        assertFalse(decision.needsReview)
    }

    @Test
    fun `a close match to a payee you labelled two ways needs review`() {
        val memory = memoryOf(merchantLabel("MANGO MARKETS", Categories.SHOPPING, conflicted = true))
        val decision = Categoriser(TEST_DICTIONARY, memory = memory).spend("MANGO MARKET")
        assertEquals(CategoryLayer.FUZZY, decision.layer)
        assertEquals(Categories.SHOPPING, decision.categoryKey)
        assertTrue(decision.score >= Categoriser.DECIDE_AT)
        assertTrue(decision.needsReview)
    }

    @Test
    fun `a person whose name is almost one you labelled goes to People`() {
        val memory = memoryOf(merchantLabel("ROHAN MEHRA", Categories.RENT))
        val decision = Categoriser(TEST_DICTIONARY, memory = memory).spend("ROHIT MEHRA", "rohit.mehra@okexample")
        assertEquals(CategoryLayer.PERSON_DEFAULT, decision.layer)
        assertEquals(Categories.PEOPLE, decision.categoryKey)
    }

    @Test
    fun `a very close name never decides for a person`() {
        // KAVYA REDDY inside KAVYA REDDY K scores 0.98, but a person is known only by an exact label.
        val memory = memoryOf(merchantLabel("KAVYA REDDY K", Categories.RENT))
        val decision = Categoriser(TEST_DICTIONARY, memory = memory).spend("KAVYA REDDY")
        assertEquals(CategoryLayer.PERSON_DEFAULT, decision.layer)
        assertEquals(Categories.PEOPLE, decision.categoryKey)
        assertTrue(decision.needsReview)
    }

    @Test
    fun `a person whose name holds one you labelled goes to People`() {
        // ROHAN MEHRA inside ROHAN VERMA MEHRA scores 0.93, and ROHAN inside ROHAN SEN 0.925, both
        // enough to decide for a business, but each could be someone else.
        val longer = memoryOf(merchantLabel("ROHAN VERMA MEHRA", Categories.RENT))
        assertEquals(CategoryLayer.PERSON_DEFAULT, Categoriser(TEST_DICTIONARY, memory = longer).spend("ROHAN MEHRA").layer)
        val oneWord = memoryOf(merchantLabel("ROHAN", Categories.RENT))
        assertEquals(CategoryLayer.PERSON_DEFAULT, Categoriser(TEST_DICTIONARY, memory = oneWord).spend("ROHAN SEN").layer)
    }

    @Test
    fun `a label you gave a person is never a fuzzy match for a business`() {
        // You labelled your landlord ROHAN MEHRA rent. A clinic with his name in it is someone else,
        // although ROHAN MEHRA inside ROHAN MEHRA CLINIC scores 0.925.
        val memory = memoryOf(
            upiLabel("rohan.mehra@okexample", Categories.RENT),
            MemoryEntry(MemoryKey(MemoryKeyType.MERCHANT_KEY, "ROHAN MEHRA"), Categories.RENT, LABEL_DAY, fromPerson = true),
        )
        val labelled = Categoriser(TEST_DICTIONARY, memory = memory)
        val clinic = labelled.spend("ROHAN MEHRA CLINIC")
        assertEquals(CategoryLayer.NONE, clinic.layer)
        assertTrue(clinic.needsReview)
        // The person is still known by the exact label.
        assertEquals(CategoryLayer.CORRECTION, labelled.spend("ROHAN MEHRA", "rohan.mehra@okexample").layer)
    }

    @Test
    fun `a person named after a bundled merchant goes to People`() {
        // RATNADEEP, a supermarket in the bundled dictionary, is also a given name.
        val bundled = MerchantDictionary.bundled()
        assertNotNull(bundled.find("RATNADEEP"), "The bundled dictionary this test relies on")
        val decision = Categoriser(bundled).spend("RATNADEEP MEHRA")
        assertEquals(CategoryLayer.PERSON_DEFAULT, decision.layer)
        assertEquals(Categories.PEOPLE, decision.categoryKey)
    }

    // People and nothing

    @Test
    fun `a payment to a person goes to People for review`() {
        val decision = categoriser.spend("ROHAN MEHRA", "rohan.mehra@okexample")
        assertEquals(Categories.PEOPLE, decision.categoryKey)
        assertEquals(CategoryLayer.PERSON_DEFAULT, decision.layer)
        assertEquals(0.50, decision.score)
        assertTrue(decision.needsReview)
        assertEquals("Payment to a person", decision.reason)
    }

    @Test
    fun `a mobile number UPI ID goes to People`() {
        val decision = categoriser.spend(null, "9000000000@okexample")
        assertEquals(CategoryLayer.PERSON_DEFAULT, decision.layer)
        assertEquals("9000000000@okexample", decision.merchant.upiId)
    }

    @Test
    fun `a shop's QR code with a person's name beside it is not a person`() {
        val decision = categoriser.spend("ROHAN MEHRA", "paytmqrexample01@okexample")
        assertEquals(CategoryLayer.NONE, decision.layer)
        assertNull(decision.categoryKey)
        assertEquals("No rule, past label or known merchant matches this payee", decision.reason)
    }

    @Test
    fun `a card payment to a two word name is not a person`() {
        assertEquals(CategoryLayer.NONE, categoriser.spend("ROHAN MEHRA", channel = Channel.CARD).layer)
    }

    @Test
    fun `a handle only businesses use is not a person`() {
        val withHandles = Categoriser(TEST_DICTIONARY, merchantHandles = setOf("okex"))
        assertEquals(CategoryLayer.NONE, withHandles.spend("ROHAN MEHRA", "rohan.mehra@okex").layer)
        assertEquals(CategoryLayer.PERSON_DEFAULT, categoriser.spend("ROHAN MEHRA", "rohan.mehra@okex").layer)
    }

    @Test
    fun `bank narrations are not payments to a person`() {
        // Overdraft interest at SBI and ICICI, a failed ATM withdrawal returned, and slice's cashback,
        // as the fixtures parse them.
        val narrations = listOf(
            Triple(Kind.SPEND, "INTEREST ON OD AC", Channel.OTHER),
            Triple(Kind.SPEND, "OD INTEREST 01-07-26 TO 30-09-26", Channel.OTHER),
            Triple(Kind.REFUND, "REVERSE ATM WDL", Channel.ATM),
            Triple(Kind.REFUND, "offer-internal", Channel.OTHER),
        )
        for ((kind, counterparty, channel) in narrations) {
            val decision = assertNotNull(categoriser.categorise(kind, counterparty, null, channel))
            assertEquals(CategoryLayer.NONE, decision.layer, counterparty)
            assertEquals("No rule, past label or known merchant matches this payee", decision.reason, counterparty)
        }
    }

    @Test
    fun `a label on one UPI reversal does not decide the next`() {
        // SBI writes a returned UPI payment as UPI/<reference>/REVERSAL, which names no payee. A label
        // on it must not carry over to the next reversal, which returns some other payment.
        val first = assertNotNull(categoriser.categorise(Kind.REFUND, "UPI/000000000005/REVERSAL", null, Channel.UPI))
        assertEquals("The SMS names no payee to go by", first.reason)
        val memory = CorrectionMemory(MemoryKey.forMerchant(first.merchant).map { MemoryEntry(it, Categories.FOOD, LABEL_DAY) })
        val next = assertNotNull(
            Categoriser(TEST_DICTIONARY, memory = memory).categorise(Kind.REFUND, "UPI/000000000006/REVERSAL", null, Channel.UPI),
        )
        assertEquals(CategoryLayer.NONE, next.layer)
        assertNull(next.categoryKey)
    }

    @Test
    fun `no payee at all gives no category`() {
        val decision = categoriser.spend(null, null, null)
        assertNull(decision.categoryKey)
        assertEquals(CategoryLayer.NONE, decision.layer)
        assertEquals(0.0, decision.score)
        assertTrue(decision.needsReview)
        assertEquals("The SMS names no payee to go by", decision.reason)

        assertEquals("The SMS names no payee to go by", categoriser.spend("", "").reason)
        assertEquals(
            "No rule, past label or known merchant matches this payee",
            categoriser.spend(null, "bharatpe.example01@okexample").reason,
        )
    }

    // Refunds and ledger rows

    @Test
    fun `a refund goes through the same layers`() {
        val shop = assertNotNull(categoriser.categorise(Kind.REFUND, "RIVERSIDE CAFE", null))
        assertEquals(CategoryLayer.DICTIONARY, shop.layer)
        assertEquals(Categories.FOOD, shop.categoryKey)

        val person = assertNotNull(categoriser.categorise(Kind.REFUND, null, "kavya.reddy@okexample"))
        assertEquals(CategoryLayer.PERSON_DEFAULT, person.layer)
    }

    @Test
    fun `a ledger row is categorised from its kind, payee and channel`() {
        val spend = entry(
            1, TestAccounts.ICICI_CARD, Direction.DEBIT, Kind.SPEND,
            channel = Channel.CARD, counterparty = "PAY*NIMBUS CLOUD SYSTEMS SG",
        )
        val decision = assertNotNull(categoriser.categorise(spend))
        assertEquals(Categories.SUBSCRIPTIONS, decision.categoryKey)
        assertEquals(CategoryLayer.DICTIONARY, decision.layer)

        val cardToPerson = entry(2, TestAccounts.ICICI_CARD, Direction.DEBIT, Kind.SPEND, channel = Channel.CARD, counterparty = "ROHAN MEHRA")
        assertEquals(CategoryLayer.NONE, categoriser.categorise(cardToPerson)?.layer)

        val income = entry(3, TestAccounts.ICICI_SAVINGS, Direction.CREDIT, Kind.INCOME, counterparty = "ROHAN MEHRA")
        assertNull(categoriser.categorise(income))
    }

    @Test
    fun `the suggestion score cannot be above the deciding score`() {
        assertFailsWith<IllegalArgumentException> { Categoriser(TEST_DICTIONARY, decideAt = 0.80, suggestAt = 0.90) }
    }
}
