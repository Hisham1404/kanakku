package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.Category
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.ReviewReason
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
    private val categories = Categories.DEFAULT

    private val groceries = category(Categories.GROCERIES)
    private val food = category(Categories.FOOD)
    private val shopping = category(Categories.SHOPPING)
    private val health = category(Categories.HEALTH)
    private val personalCare = category(Categories.PERSONAL_CARE)
    private val people = category(Categories.PEOPLE)
    private val rent = category(Categories.RENT)

    // The ledger after a transaction was confirmed: out of the inbox, in its new category.
    private fun List<LedgerTransaction>.confirmed(id: Long, category: Category) =
        map { if (it.id == id) it.copy(category = category, review = emptySet()) else it }

    @Test
    fun reviewOpensOnHilltopStoresAsOneOfThree() {
        val state = buildReviewUiState(SampleTransactions, categories, ReviewSession(), today)

        // assertIs checks the type and lets the lines after it use Reviewing's fields.
        assertIs<ReviewUiState.Reviewing>(state)
        assertEquals("Hilltop Stores", state.item.transaction.title)
        assertEquals("Today, 9:14 am, ICICI ••7302, UPI", state.item.details)
        assertEquals(1, state.position)
        assertEquals(3, state.total)
        assertEquals(groceries, state.item.suggestion)
        assertEquals(groceries, state.selected)
        assertTrue(state.remember)
        assertTrue(state.canConfirm)
        assertEquals("23 Nov, 9:14 am", state.item.smsTimeText)
    }

    @Test
    fun theChipsReadAsOnTheBoard() {
        val state = buildReviewUiState(SampleTransactions, categories, ReviewSession(), today)

        assertIs<ReviewUiState.Reviewing>(state)
        assertEquals(listOf(groceries, food, shopping, health, personalCare), state.chips)
    }

    @Test
    fun moreOffersEveryCategoryButCashInTheListsOrder() {
        val state = buildReviewUiState(SampleTransactions, categories, ReviewSession(), today)

        assertIs<ReviewUiState.Reviewing>(state)
        assertEquals(categories.filter { it.key != Categories.CASH }, state.allCategories)
    }

    @Test
    fun suggestionsComeFirstNewestFirstThenNoGuess() {
        val order = reviewOrder(SampleTransactions.filter { it.needsReview }).map { it.title }
        assertEquals(listOf("Hilltop Stores", "Tanvi Naidu", "nimbus.pay@okexample"), order)
    }

    @Test
    fun confirmingMovesToTheNextWithoutTheCaptionJumping() {
        val session = ReviewSession(confirmed = listOf(setOf(3L)))

        // The moment after Confirm, before the ledger reports Hilltop Stores confirmed...
        val before = buildReviewUiState(SampleTransactions, categories, session, today)
        // ...and once it has.
        val after = buildReviewUiState(
            SampleTransactions.confirmed(3, groceries),
            categories,
            session,
            today,
        )

        for (state in listOf(before, after)) {
            assertIs<ReviewUiState.Reviewing>(state)
            assertEquals("Tanvi Naidu", state.item.transaction.title)
            assertEquals(2, state.position)
            assertEquals(3, state.total)
            assertEquals(people, state.selected)
            assertEquals("Fri, 20 Nov, 9:10 pm, ICICI ••7302, UPI", state.item.details)
        }
    }

    @Test
    fun noGuessMeansNothingSelectedAndConfirmWaits() {
        val session = ReviewSession(confirmed = listOf(setOf(3L)), skipped = listOf(setOf(9L)))
        val state = buildReviewUiState(
            SampleTransactions.confirmed(3, groceries),
            categories,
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
        assertEquals(listOf(food, shopping, health, personalCare, groceries), state.chips)
    }

    @Test
    fun aPickBelongsToItsOwnTransaction() {
        val pickOnHilltop = ReviewChoice(transactionId = 3, category = shopping, remember = false)
        val onHilltop = buildReviewUiState(SampleTransactions, categories, ReviewSession(choice = pickOnHilltop), today)
        assertIs<ReviewUiState.Reviewing>(onHilltop)
        assertEquals(shopping, onHilltop.selected)
        assertFalse(onHilltop.remember)

        // Once Hilltop Stores is confirmed, Tanvi Naidu starts from its own defaults.
        val onTanvi = buildReviewUiState(
            SampleTransactions.confirmed(3, shopping),
            categories,
            ReviewSession(confirmed = listOf(setOf(3L)), choice = pickOnHilltop),
            today,
        )
        assertIs<ReviewUiState.Reviewing>(onTanvi)
        assertEquals(people, onTanvi.selected)
        assertTrue(onTanvi.remember)
    }

    @Test
    fun aPickFromMoreTakesTheFirstChip() {
        assertEquals(
            listOf(rent, groceries, food, shopping, health),
            reviewChips(suggestion = groceries, selected = rent, categories = categories),
        )
        // A pick already among the chips leaves them where they are.
        assertEquals(
            reviewChips(groceries, null, categories),
            reviewChips(groceries, health, categories),
        )
    }

    @Test
    fun onePayeeIsOneQuestionThatOneAnswerFiles() {
        val rows = listOf(waitingSpend(1, "quillfeather"), waitingSpend(2, "quillfeather"), waitingSpend(3, "blue-lotus"))

        val state = buildReviewUiState(rows, categories, ReviewSession(), today)

        assertIs<ReviewUiState.Reviewing>(state)
        assertEquals(1L, state.item.transaction.id)
        assertEquals(listOf(1L, 2L), state.ids)
        // Two questions, not three rows (decision 18).
        assertEquals(1, state.position)
        assertEquals(2, state.total)
        assertTrue(state.canRemember)
    }

    @Test
    fun skippingLeavesTheWholeQuestionForLater() {
        val rows = listOf(waitingSpend(1, "quillfeather"), waitingSpend(2, "quillfeather"), waitingSpend(3, "blue-lotus"))
        val skipped = ReviewSession(skipped = listOf(setOf(1L, 2L)))

        val next = buildReviewUiState(rows, categories, skipped, today)
        assertIs<ReviewUiState.Reviewing>(next)
        assertEquals(listOf(3L), next.ids)
        assertEquals(2, next.position)
        assertEquals(2, next.total)

        val end = buildReviewUiState(rows, categories, skipped.copy(confirmed = listOf(setOf(3L))), today)
        assertEquals(ReviewUiState.LeftForLater(skipped = 1), end)
    }

    @Test
    fun noAlwaysWithoutAPayeeToRemember() {
        val state = buildReviewUiState(listOf(waitingSpend(6, null)), categories, ReviewSession(), today)

        assertIs<ReviewUiState.Reviewing>(state)
        assertFalse(state.canRemember)
        assertFalse(state.remember)
    }

    @Test
    fun homeCountsQuestionsNotRows() {
        val rows = listOf(waitingSpend(1, "quillfeather"), waitingSpend(2, "quillfeather"), waitingSpend(3, "blue-lotus"))

        val review = buildHomeUiState(rows, emptyList(), 0, emptyList(), today).review

        assertEquals(2, review?.count)
    }

    @Test
    fun thePassEndsCaughtUpOrWithSomeLeftForLater() {
        val allDone = SampleTransactions
            .confirmed(3, groceries)
            .confirmed(9, people)
            .confirmed(1, shopping)
        assertEquals(
            ReviewUiState.AllCaughtUp,
            buildReviewUiState(allDone, categories, ReviewSession(confirmed = listOf(setOf(3L), setOf(9L), setOf(1L))), today),
        )

        val oneSkipped = SampleTransactions
            .confirmed(3, groceries)
            .confirmed(1, shopping)
        assertEquals(
            ReviewUiState.LeftForLater(skipped = 1),
            buildReviewUiState(
                oneSkipped,
                categories,
                ReviewSession(confirmed = listOf(setOf(3L), setOf(1L)), skipped = listOf(setOf(9L))),
                today,
            ),
        )
    }

    @Test
    fun reviewAsksOnlyWhatACategoryAnswers() {
        // An unsure kind, a weak pair and a possible duplicate wait for the questions decision 30
        // brings. A category cannot clear them, so asking them here would ask again after every answer.
        val unsureRefund = waitingSpend(1, "quillfeather", review = setOf(ReviewReason.KIND_UNSURE)).copy(kind = Kind.REFUND)
        val unsureTransfer = waitingSpend(2, "blue-lotus", review = setOf(ReviewReason.KIND_UNSURE)).copy(kind = Kind.SELF_TRANSFER)
        val weakPair = waitingSpend(3, null, review = setOf(ReviewReason.WEAK_PAIR))
        val maybeTwice = waitingSpend(4, "blue-lotus", review = setOf(ReviewReason.POSSIBLE_DUPLICATE))
        val noCategory = waitingSpend(5, "quillfeather", review = setOf(ReviewReason.CATEGORY, ReviewReason.KIND_UNSURE))
        val rows = listOf(unsureRefund, unsureTransfer, weakPair, maybeTwice, noCategory)

        assertEquals(listOf(listOf(5L)), reviewQuestions(rows).map { it.ids })
        assertEquals(1, buildHomeUiState(rows, emptyList(), 0, emptyList(), today).review?.count)

        val noCategoryQuestion = rows - noCategory
        assertEquals(ReviewUiState.AllCaughtUp, buildReviewUiState(noCategoryQuestion, categories, ReviewSession(), today))
        assertNull(buildHomeUiState(noCategoryQuestion, emptyList(), 0, emptyList(), today).review)
    }
}
