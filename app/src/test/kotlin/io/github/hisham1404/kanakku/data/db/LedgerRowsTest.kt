package io.github.hisham1404.kanakku.data.db

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.categories.CategoryDecision
import io.github.hisham1404.kanakku.parser.categories.CategoryLayer
import io.github.hisham1404.kanakku.parser.categories.CleanMerchant
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.ByHand
import io.github.hisham1404.kanakku.parser.ledger.DuplicateMatch
import io.github.hisham1404.kanakku.parser.ledger.HandLink
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.LedgerEntry
import io.github.hisham1404.kanakku.parser.ledger.LedgerRow
import io.github.hisham1404.kanakku.parser.ledger.PairStrength
import io.github.hisham1404.kanakku.parser.ledger.PairType
import io.github.hisham1404.kanakku.parser.ledger.ReviewReason
import io.github.hisham1404.kanakku.parser.ledger.RowLink
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A ledger row stored and read back is the row the pipeline made, so the ledger rules see on the
 * next SMS exactly what they decided before. Every value is made up.
 */
class LedgerRowsTest {
    /** An entry with every field set, so a field that is not stored shows up as a difference. */
    private val full = LedgerEntry(
        id = 7,
        rawSmsId = 3,
        bank = Bank.ICICI,
        accountId = 2,
        accountType = AccountType.CREDIT_CARD,
        accountDigits = "4001",
        amountPaise = 45_000,
        direction = Direction.DEBIT,
        kind = Kind.SPEND,
        date = LocalDate.of(2026, 11, 21),
        receivedAt = Instant.parse("2026-11-21T15:35:00Z"),
        channel = Channel.CARD,
        reference = "604512398765",
        counterparty = "STARLINE CINEMAS",
        vpa = "starline.cinemas@okexample",
        hints = setOf(TxnHint.REFUND, TxnHint.COUNTERPARTY_IS_ACCOUNT),
        linkedId = 9,
        derived = false,
        excluded = true,
        balancePaise = 1_234_500,
        availableLimitPaise = 5_432_000,
        instrument = Instrument.CREDIT_CARD,
    )

    private fun roundTrip(row: LedgerRow) = row.toEntity(createdAt = 1, updatedAt = 2).toLedgerRow()

    @Test
    fun `every field of the entry survives the round trip`() {
        val row = LedgerRow(full, "A card payment at a shop", kindSure = true)
        assertEquals(row, roundTrip(row))
    }

    @Test
    fun `links, duplicates, review reasons and what you set by hand survive the round trip`() {
        val unlinked = full.copy(linkedId = null, excluded = false)
        val rows = listOf(
            // The card side derived for slice's refund sweep: a link with no pair type.
            LedgerRow(full.copy(derived = true), "The card side of the sweep", true, link = RowLink(null, PairStrength.STRONG, "Derived")),
            // A pair guessed from the amount and the time, which waits for review.
            LedgerRow(
                full,
                "Both sides found",
                true,
                link = RowLink(PairType.TRANSFER, PairStrength.WEAK, "The same amount a few minutes apart"),
                review = setOf(ReviewReason.WEAK_PAIR),
            ),
            // A possible duplicate with an unsure kind, and a sure duplicate set aside.
            LedgerRow(
                unlinked,
                "A card payment",
                false,
                duplicate = DuplicateMatch(5, "The same account, amount and payee", sure = false),
                review = setOf(ReviewReason.POSSIBLE_DUPLICATE, ReviewReason.KIND_UNSURE),
            ),
            LedgerRow(unlinked.copy(excluded = true), "A card payment", true, duplicate = DuplicateMatch(5, "The same reference")),
            // Everything you can set by hand, and then a link you broke.
            LedgerRow(
                full,
                "You set this",
                true,
                byHand = ByHand(Kind.SELF_TRANSFER, HandLink.LinkedTo(9), "entertainment", counted = false, note = "Film with Tanvi"),
            ),
            LedgerRow(unlinked, "A card payment", true, byHand = ByHand(link = HandLink.Unlinked, counted = true)),
        )
        rows.forEach { row -> assertEquals(row, roundTrip(row)) }
    }

    @Test
    fun `the category the pipeline chose is stored with why, and read back it is left for the pipeline to work out`() {
        val merchant = CleanMerchant(key = "STARLINE CINEMAS", displayName = "Starline Cinemas", upiId = null, isPerson = false)
        val category = CategoryDecision(
            "entertainment", CategoryLayer.CORRECTION, 0.6, "You labelled this merchant two ways", needsReview = true, merchant = merchant,
        )
        val row = LedgerRow(full, "A card payment", true, category = category, review = setOf(ReviewReason.CATEGORY))

        val stored = row.toEntity(createdAt = 1, updatedAt = 2)

        assertEquals("STARLINE CINEMAS", stored.merchantKey)
        assertEquals("Starline Cinemas", stored.merchantName)
        assertEquals("entertainment", stored.categoryKey)
        assertEquals(CategoryLayer.CORRECTION, stored.categoryLayer)
        assertEquals(0.6, stored.categoryScore)
        assertEquals("You labelled this merchant two ways", stored.categoryReason)
        assertTrue(stored.needsReview)
        assertEquals(row.copy(category = null), stored.toLedgerRow())
    }
}
