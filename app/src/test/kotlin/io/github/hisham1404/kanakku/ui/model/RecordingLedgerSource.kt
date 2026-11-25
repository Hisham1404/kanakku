package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.ReviewReason
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDateTime

/** One category answer the screens sent to the ledger. */
internal data class CategoryAnswer(val ids: List<Long>, val categoryKey: String, val always: Boolean)

/**
 * A ledger for ViewModel tests: it shows [rows] and records each category answer and bill mark. While [failSaves]
 * is true, every change throws, as a full disk would; a test can turn it off to try again. Everything else comes
 * from [FakeLedgerSource]: `by` hands each member this class does not write itself to that object.
 */
internal class RecordingLedgerSource(
    rows: List<LedgerTransaction>,
    var failSaves: Boolean = false,
    private val fake: FakeLedgerSource = FakeLedgerSource(),
) : LedgerSource by fake {
    val answers = mutableListOf<CategoryAnswer>()

    override val transactions = MutableStateFlow(rows)

    override suspend fun confirmCategory(ids: List<Long>, categoryKey: String, always: Boolean) {
        check(!failSaves) { "disk full" }
        answers += CategoryAnswer(ids, categoryKey, always)
    }

    override suspend fun setCountedInSpend(transactionId: Long, counted: Boolean) {
        check(!failSaves) { "disk full" }
        fake.setCountedInSpend(transactionId, counted)
    }

    override suspend fun addCashSpend(amountPaise: Long, categoryKey: String, at: LocalDateTime): Long {
        check(!failSaves) { "disk full" }
        return fake.addCashSpend(amountPaise, categoryKey, at)
    }

    override suspend fun markNotMoney(messageId: Long) {
        check(!failSaves) { "disk full" }
        fake.markNotMoney(messageId)
    }

    override suspend fun keepMessage(messageId: Long) {
        check(!failSaves) { "disk full" }
        fake.keepMessage(messageId)
    }

    /** Each "Mark paid" and its Undo, as card id and paid. */
    val billMarks = mutableListOf<Pair<Long, Boolean>>()

    override suspend fun setLastBillPaid(cardId: Long, paid: Boolean) {
        check(!failSaves) { "disk full" }
        billMarks += cardId to paid
        fake.setLastBillPaid(cardId, paid)
    }
}

/**
 * A made-up ₹100 spend, [id] days before 20 November 2026, at [payee], waiting with [review].
 * It has no category yet, so Review shows the newest first.
 */
internal fun waitingSpend(id: Long, payee: String?, review: Set<ReviewReason> = setOf(ReviewReason.CATEGORY)) = LedgerTransaction(
    id = id,
    dateTime = LocalDateTime.of(2026, 11, 20, 10, 0).minusDays(id),
    title = "Quillfeather Stores",
    kind = Kind.SPEND,
    category = null,
    amountPaise = 10_000,
    accountLabel = "ICICI ••512",
    counting = Counting(leftOut = null, showsInLists = true, spendPaise = 10_000, leftOutByYouPaise = 0),
    review = review,
    payeeKey = payee,
)
