package io.github.hisham1404.kanakku.parser.categories

import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.LedgerEntry
import io.github.hisham1404.kanakku.parser.ledger.day
import kotlin.math.floor

/** Which layer of the categoriser chose a category. The app stores it on each row, so it can show why. */
enum class CategoryLayer {
    /** Layer 1: one of your rules matched. A rule always decides. */
    USER_RULE,

    /** Layer 2: you labelled this UPI ID or merchant before. */
    CORRECTION,

    /** Layer 3: the payee is in the merchant dictionary. */
    DICTIONARY,

    /** Layer 4: the payee's name is close to a dictionary name or to a merchant you labelled. */
    FUZZY,

    /** Layer 5, the small learned model of a later release. Reserved: nothing returns it yet. */
    MODEL,

    /** A payment to a person you have not labelled yet: filed under People until you review it. */
    PERSON_DEFAULT,

    /**
     * You chose the category on the row yourself. The ledger pipeline sets it from the category you
     * chose (ByHand.categoryKey in the ledger package); the categoriser never returns it.
     */
    MANUAL,

    /** No layer knew the payee, so the row waits in the review inbox with no category. */
    NONE,

    /** The row's kind fixes its category: a fee always goes to Fees and charges, a cash withdrawal to Cash. */
    KIND,
}

/**
 * What the categoriser decided for one payment.
 *
 * @property categoryKey the category, such as "food", or null when no layer knew the payee.
 * @property layer the layer that decided.
 * @property score how sure that layer is, from 0.0 to 1.0: 1.0 for a rule or a fixed kind, 0.98 for
 *   a past label (0.70 when you labelled the payee two different ways), 0.90 for the dictionary, the
 *   similarity for a fuzzy match, 0.50 for the People default and 0.0 with no category.
 * @property reason why, in plain words, such as "Dictionary: Swiggy" or "Similar to Zomato (93%)".
 * @property needsReview true when the row should wait in the review inbox for you to confirm or change.
 * @property merchant the cleaned payee the layers looked at.
 * @property matchedName the known name that matched, for the dictionary and fuzzy layers.
 * @property ruleId the id of the rule that matched, for the rule layer.
 */
data class CategoryDecision(
    val categoryKey: String?,
    val layer: CategoryLayer,
    val score: Double,
    val reason: String,
    val needsReview: Boolean,
    val merchant: CleanMerchant,
    val matchedName: String? = null,
    val ruleId: Long? = null,
)

/**
 * Chooses a category for each payment. It goes down the layers and stops at the first one that is
 * sure (see "Categorisation layers" in CLAUDE.md):
 *
 * 1. Your rules, the highest priority first and then the oldest. A matching rule always decides.
 * 2. Your past labels: the exact UPI ID first, then the exact merchant key. If you labelled the
 *    payee two different ways, your latest label is only a suggestion, for review.
 * 3. The dictionary: the merchant key, ignoring spaces, is a dictionary name or alias, or the start
 *    of one that the bank cut short inside a word ([MerchantDictionary.findCutShort]).
 * 4. Fuzzy match: the most similar dictionary name, alias or merchant key you labelled, ties going
 *    to your labels. At [decideAt] or more it decides; from [suggestAt] up to [decideAt] it is a
 *    suggestion, for review. It is only a suggestion too when the payee holds the name of a
 *    merchant of another category that is not part of the best match, as AIRTEL DTH PREPAID holds
 *    AIRTEL DTH (bills) beside AIRTEL PREPAID (phone). A payee that looks like a person skips this
 *    layer altogether: a person whose name is close to a known name, or holds one inside it ("ROHAN
 *    MEHRA" in "ROHAN VERMA MEHRA", "RATNADEEP" in "RATNADEEP MEHRA"), is usually someone else. For
 *    the same reason a label you gave a person ([MemoryEntry.fromPerson]) is never compared with
 *    other payees here.
 * 5. Layer 5, the small learned model, comes in a later release.
 * 6. A payment to a person (see [cleanMerchant]) goes to People, for review.
 * 7. Otherwise no category, for review.
 *
 * Only spends, refunds, fees and cash withdrawals get a category ([Categories.isCategorised]). A fee
 * always goes to Fees and charges and a cash withdrawal to Cash, before any layer.
 *
 * Everything comes in as plain values and nothing reads a database or a clock: build a categoriser
 * with your current rules and labels, and a new one when they change. Each payee is compared with
 * every dictionary name, which takes a moment, so a batch should categorise each distinct payee once.
 *
 * @param similarity how alike a payee's merchant key (first) and a known name (second) are, from 0.0
 *   to 1.0: [payeeSimilarity] unless a test passes its own.
 * @param decideAt the similarity at which a fuzzy match decides alone.
 * @param suggestAt the similarity from which a fuzzy match is suggested for review. Not above [decideAt].
 * @param merchantHandles UPI handles that only businesses use (see [cleanMerchant]). Empty by default.
 */
class Categoriser(
    private val dictionary: MerchantDictionary,
    rules: List<CategoryRule> = emptyList(),
    private val memory: CorrectionMemory = CorrectionMemory.EMPTY,
    private val similarity: (String, String) -> Double = ::payeeSimilarity,
    private val decideAt: Double = DECIDE_AT,
    private val suggestAt: Double = SUGGEST_AT,
    private val merchantHandles: Set<String> = emptySet(),
) {
    // An `init` block runs when the object is created, like code in a JavaScript constructor.
    init {
        require(suggestAt <= decideAt) { "suggestAt must not be above decideAt" }
    }

    private val orderedRules: List<CategoryRule> = inRuleOrder(rules)

    /**
     * What the fuzzy layer compares payees with: the merchant keys you labelled first, then every
     * dictionary key. A label you gave a person is left out: a business whose name holds a person's
     * name, such as ROHAN MEHRA CLINIC, is someone else.
     */
    private val fuzzyCandidates: List<FuzzyCandidate> =
        memory.merchantEntries.filter { !it.fromPerson }.mapNotNull { entry ->
            merchantKey(entry.key.value)?.let { key -> FuzzyCandidate(key, key, entry.categoryKey, entry) }
        } + dictionary.keys.map { FuzzyCandidate(it.key, it.merchant.name, it.merchant.category, null) }

    /**
     * The decision for one payment, or null when its [kind] gets no category: income, self-transfers,
     * card bill payments and investments.
     *
     * @param counterparty the payee as the SMS wrote it, if any.
     * @param vpa the payee's UPI ID, if the SMS gave it.
     * @param channel how the money moved, when known. A card or autopay payment never goes to a person.
     */
    fun categorise(kind: Kind, counterparty: String?, vpa: String?, channel: Channel? = null): CategoryDecision? {
        if (!Categories.isCategorised(kind)) return null
        val merchant = cleanMerchant(counterparty, vpa, channel, merchantHandles)
        val fixed = Categories.fixedFor(kind)
        if (fixed != null) return byKind(kind, fixed, merchant)
        // `?:` (the Elvis operator) tries the next layer only when the one before it gave null, like
        // `??` in JavaScript.
        return byRule(merchant, counterparty)
            ?: byMemory(merchant)
            ?: byDictionary(merchant)
            ?: byFuzzy(merchant)
            ?: byPerson(merchant)
            ?: noCategory(merchant)
    }

    /** [categorise] for a ledger row: its kind, counterparty, UPI ID and channel. */
    fun categorise(entry: LedgerEntry): CategoryDecision? =
        categorise(entry.kind, entry.counterparty, entry.vpa, entry.channel)

    private fun byKind(kind: Kind, categoryKey: String, merchant: CleanMerchant): CategoryDecision {
        // `when` names every kind (decision 6), so a kind given a fixed category later needs its own
        // reason here instead of taking another kind's. Kinds with no fixed category never get here.
        val reason = when (kind) {
            Kind.FEE -> "Bank fees always go to Fees and charges"
            Kind.CASH_WITHDRAWAL -> "ATM withdrawals always go to Cash"
            Kind.SPEND, Kind.INCOME, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.REFUND, Kind.INVESTMENT ->
                error("$kind has no fixed category")
        }
        return CategoryDecision(categoryKey, CategoryLayer.KIND, FIXED_SCORE, reason, needsReview = false, merchant = merchant)
    }

    private fun byRule(merchant: CleanMerchant, counterparty: String?): CategoryDecision? {
        val rule = orderedRules.firstOrNull { it.matches(merchant, counterparty) } ?: return null
        return CategoryDecision(
            rule.categoryKey, CategoryLayer.USER_RULE, FIXED_SCORE, "Your rule: ${rule.describe()}",
            needsReview = false, merchant = merchant, ruleId = rule.id,
        )
    }

    private fun byMemory(merchant: CleanMerchant): CategoryDecision? {
        val byUpiId = memory.forVpa(merchant.upiId)
        val entry = byUpiId ?: memory.forMerchantKey(merchant.key) ?: return null
        val what = if (byUpiId != null) "UPI ID" else "merchant"
        val labelled = day(entry.labelledOn)
        return if (entry.conflicted) {
            CategoryDecision(
                entry.categoryKey, CategoryLayer.CORRECTION, CONFLICTED_MEMORY_SCORE,
                "You labelled this $what two different ways. Your latest label, from $labelled, is a suggestion",
                needsReview = true, merchant = merchant,
            )
        } else {
            CategoryDecision(
                entry.categoryKey, CategoryLayer.CORRECTION, MEMORY_SCORE,
                "You labelled this $what before, on $labelled", needsReview = false, merchant = merchant,
            )
        }
    }

    private fun byDictionary(merchant: CleanMerchant): CategoryDecision? {
        // The exact name first, then a name the bank cut short, such as SBI's 16-character UPI payees.
        val exact = dictionary.find(merchant.key)
        val known = exact ?: dictionary.findCutShort(merchant.key) ?: return null
        val reason = if (exact != null) "Dictionary: ${known.name}" else "Dictionary: ${known.name} (name cut short)"
        return CategoryDecision(
            known.category, CategoryLayer.DICTIONARY, DICTIONARY_SCORE, reason,
            needsReview = false, merchant = merchant, matchedName = known.name,
        )
    }

    private fun byFuzzy(merchant: CleanMerchant): CategoryDecision? {
        // A person is matched only exactly, by your past labels (layer 2), never by a similar name.
        if (merchant.isPerson) return null
        val key = merchant.key ?: return null
        var best: FuzzyCandidate? = null
        var bestScore = 0.0
        for (candidate in fuzzyCandidates) {
            val score = similarity(key, candidate.key)
            // Only a higher score replaces the best so far, so on a tie your own label, listed first, wins.
            if (score > bestScore) {
                best = candidate
                bestScore = score
            }
        }
        // `?: return null` leaves the function when nothing scored above 0.
        val match = best ?: return null
        val rival = rivalOf(key, match)
        val decides = bestScore >= decideAt && rival == null
        if (!decides && bestScore < suggestAt) return null
        // floor, not rounding, so 0.9199 shows as 91%, never as the 92% that decides. The tiny extra
        // stops 0.92 showing as 91% because 0.92 × 100 is 91.99999999999999 in floating point.
        val percent = floor(bestScore * 100 + 1e-9).toInt()
        val labelledBefore = if (match.memory != null) ", which you labelled before" else ""
        val alsoNames = if (rival != null) ", but the payee also names ${rival.name}" else ""
        return CategoryDecision(
            match.categoryKey, CategoryLayer.FUZZY, bestScore, "Similar to ${match.name} ($percent%)$labelledBefore$alsoNames",
            needsReview = !decides || match.memory?.conflicted == true, merchant = merchant, matchedName = match.name,
        )
    }

    /**
     * A known name of another category than [best] that the payee [key] holds too (see [holdsName])
     * and that is not part of [best], or null when there is none. The payee could then be either
     * merchant: AIRTEL DTH PREPAID holds AIRTEL PREPAID (phone) and AIRTEL DTH (bills). A name inside
     * the best one is no rival: SWIGGY INSTAMART BLR holds SWIGGY (food), but as part of SWIGGY
     * INSTAMART (groceries).
     */
    private fun rivalOf(key: String, best: FuzzyCandidate): FuzzyCandidate? =
        fuzzyCandidates.firstOrNull { other ->
            other.categoryKey != best.categoryKey && holdsName(key, other.key) && !holdsName(best.key, other.key)
        }

    private fun byPerson(merchant: CleanMerchant): CategoryDecision? {
        if (!merchant.isPerson) return null
        return CategoryDecision(
            Categories.PEOPLE, CategoryLayer.PERSON_DEFAULT, PERSON_SCORE, "Payment to a person",
            needsReview = true, merchant = merchant,
        )
    }

    private fun noCategory(merchant: CleanMerchant): CategoryDecision {
        val reason = if (merchant.key == null && merchant.upiId == null) {
            "The SMS names no payee to go by"
        } else {
            "No rule, past label or known merchant matches this payee"
        }
        return CategoryDecision(null, CategoryLayer.NONE, 0.0, reason, needsReview = true, merchant = merchant)
    }

    /** One name the fuzzy layer compares with: a merchant key, the name to show, its category, and your label if it came from one. */
    private class FuzzyCandidate(val key: String, val name: String, val categoryKey: String, val memory: MemoryEntry?)

    companion object {
        /** The similarity at which the fuzzy layer decides alone (CLAUDE.md: 0.92 or more). */
        const val DECIDE_AT: Double = 0.92

        /** The similarity from which the fuzzy layer suggests a category for review. */
        const val SUGGEST_AT: Double = 0.80

        private const val FIXED_SCORE = 1.0
        private const val MEMORY_SCORE = 0.98
        private const val CONFLICTED_MEMORY_SCORE = 0.70
        private const val DICTIONARY_SCORE = 0.90
        private const val PERSON_SCORE = 0.50
    }
}
