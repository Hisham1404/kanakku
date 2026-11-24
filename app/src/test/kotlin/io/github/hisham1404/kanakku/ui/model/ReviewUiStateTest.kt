package io.github.hisham1404.kanakku.ui.model

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The review inbox against the Review board and the data sheet's three waiting transactions. */
class ReviewUiStateTest {

    private val today = LocalDate.of(2026, 11, 23)

    // The ledger after a transaction was confirmed: out of the inbox, in its new category.
    private fun List<LedgerTransaction>.confirmed(id: Long, category: Category) =
        map { if (it.id == id) it.copy(category = category, needsReview = false) else it }

    @Test
    fun reviewOpensOnHilltopStoresAsOneOfThree() {
        val state = buildReviewUiState(SampleTransactions, ReviewSession(), today)

        // assertIs checks the type and lets the lines after it use Reviewing's fields.
        assertIs<ReviewUiState.Reviewing>(state)
        assertEquals("Hilltop Stores", state.item.transaction.title)
        assertEquals("Today, 9:14 am, ICICI ••7302, UPI", state.item.details)
        assertEquals(1, state.position)
        assertEquals(3, state.total)
        assertEquals(Category.Groceries, state.item.suggestion)
        assertEquals(Category.Groceries, state.selected)
        assertTrue(state.remember)
        assertTrue(state.canConfirm)
        assertEquals("23 Nov, 9:14 am", state.item.smsTimeText)
    }

    @Test
    fun theChipsReadAsOnTheBoard() {
        val state = buildReviewUiState(SampleTransactions, ReviewSession(), today)

        assertIs<ReviewUiState.Reviewing>(state)
        assertEquals(
            listOf(
                Category.Groceries,
                Category.FoodAndDrinks,
                Category.Shopping,
                Category.Health,
                Category.PersonalCare,
            ),
            state.chips,
        )
    }

    @Test
    fun suggestionsComeFirstNewestFirstThenNoGuess() {
        val order = reviewOrder(SampleTransactions.filter { it.needsReview }).map { it.title }
        assertEquals(listOf("Hilltop Stores", "Tanvi Naidu", "nimbus.pay@okexample"), order)
    }

    @Test
    fun confirmingMovesToTheNextWithoutTheCaptionJumping() {
        val session = ReviewSession(confirmedIds = setOf(3L))

        // The moment after Confirm, before the ledger reports Hilltop Stores confirmed...
        val before = buildReviewUiState(SampleTransactions, session, today)
        // ...and once it has.
        val after = buildReviewUiState(
            SampleTransactions.confirmed(3, Category.Groceries),
            session,
            today,
        )

        for (state in listOf(before, after)) {
            assertIs<ReviewUiState.Reviewing>(state)
            assertEquals("Tanvi Naidu", state.item.transaction.title)
            assertEquals(2, state.position)
            assertEquals(3, state.total)
            assertEquals(Category.People, state.selected)
            assertEquals("Fri, 20 Nov, 9:10 pm, ICICI ••7302, UPI", state.item.details)
        }
    }

    @Test
    fun noGuessMeansNothingSelectedAndConfirmWaits() {
        val session = ReviewSession(confirmedIds = setOf(3L), skippedIds = setOf(9L))
        val state = buildReviewUiState(
            SampleTransactions.confirmed(3, Category.Groceries),
            session,
            today,
        )

        assertIs<ReviewUiState.Reviewing>(state)
        assertEquals("nimbus.pay@okexample", state.item.transaction.title)
        assertEquals(3, state.position)
        assertEquals(3, state.total)
        assertNull(state.item.suggestion)
        assertNull(state.selected)
        assertFalse(state.canConfirm)
        assertEquals(
            listOf(
                Category.FoodAndDrinks,
                Category.Shopping,
                Category.Health,
                Category.PersonalCare,
                Category.Groceries,
            ),
            state.chips,
        )
    }

    @Test
    fun aPickBelongsToItsOwnTransaction() {
        val pickOnHilltop = ReviewChoice(transactionId = 3, category = Category.Shopping, remember = false)
        val onHilltop = buildReviewUiState(SampleTransactions, ReviewSession(choice = pickOnHilltop), today)
        assertIs<ReviewUiState.Reviewing>(onHilltop)
        assertEquals(Category.Shopping, onHilltop.selected)
        assertFalse(onHilltop.remember)

        // Once Hilltop Stores is confirmed, Tanvi Naidu starts from its own defaults.
        val onTanvi = buildReviewUiState(
            SampleTransactions.confirmed(3, Category.Shopping),
            ReviewSession(confirmedIds = setOf(3L), choice = pickOnHilltop),
            today,
        )
        assertIs<ReviewUiState.Reviewing>(onTanvi)
        assertEquals(Category.People, onTanvi.selected)
        assertTrue(onTanvi.remember)
    }

    @Test
    fun aPickFromMoreTakesTheFirstChip() {
        assertEquals(
            listOf(
                Category.Rent,
                Category.Groceries,
                Category.FoodAndDrinks,
                Category.Shopping,
                Category.Health,
            ),
            reviewChips(suggestion = Category.Groceries, selected = Category.Rent),
        )
        // A pick already among the chips leaves them where they are.
        assertEquals(
            reviewChips(Category.Groceries, null),
            reviewChips(Category.Groceries, Category.Health),
        )
    }

    @Test
    fun thePassEndsCaughtUpOrWithSomeLeftForLater() {
        val allDone = SampleTransactions
            .confirmed(3, Category.Groceries)
            .confirmed(9, Category.People)
            .confirmed(1, Category.Shopping)
        assertEquals(
            ReviewUiState.AllCaughtUp,
            buildReviewUiState(allDone, ReviewSession(confirmedIds = setOf(3L, 9L, 1L)), today),
        )

        val oneSkipped = SampleTransactions
            .confirmed(3, Category.Groceries)
            .confirmed(1, Category.Shopping)
        assertEquals(
            ReviewUiState.LeftForLater(skipped = 1),
            buildReviewUiState(
                oneSkipped,
                ReviewSession(confirmedIds = setOf(3L, 1L), skippedIds = setOf(9L)),
                today,
            ),
        )
    }
}
