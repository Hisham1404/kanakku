package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.CategoryLayer
import io.github.hisham1404.kanakku.data.db.TransactionDao
import io.github.hisham1404.kanakku.data.db.TransactionEntity
import io.github.hisham1404.kanakku.data.db.TransactionWithMessage
import kotlinx.coroutines.flow.Flow
import java.time.YearMonth

/**
 * The ledger for the screens: transactions by month, by account and for review, and the small
 * edits you make to them. The amount, date, digits and direction are never edited here; they come
 * only from the parser (CLAUDE.md rule 3).
 */
class LedgerRepository(
    private val dao: TransactionDao,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** The transactions dated in [month], newest first. */
    fun month(month: YearMonth): Flow<List<TransactionEntity>> =
        dao.observeBetween(from = month.atDay(1), until = month.plusMonths(1).atDay(1))

    /** One account's transactions, newest first. */
    fun forAccount(accountId: Long): Flow<List<TransactionEntity>> = dao.observeForAccount(accountId)

    /** The review inbox, newest first. */
    fun needingReview(): Flow<List<TransactionEntity>> = dao.observeNeedingReview()

    /** How many transactions wait in the review inbox, as it changes. */
    fun needingReviewCount(): Flow<Int> = dao.observeNeedingReviewCount()

    /** One transaction with its original SMS, for the detail screen. */
    fun withMessage(id: Long): Flow<TransactionWithMessage?> = dao.observeWithMessage(id)

    /** You chose this category for this one transaction. It also leaves the review inbox. */
    suspend fun setCategory(id: Long, categoryKey: String) {
        dao.setCategory(id, categoryKey, CategoryLayer.MANUAL, score = null, needsReview = false, now = now())
    }

    /** Sets your note on a transaction. A blank note clears it. */
    suspend fun setNote(id: Long, note: String?) = dao.setNote(id, note?.takeIf { it.isNotBlank() }, now())

    /** Leaves a transaction out of totals and the spendline, or puts it back. */
    suspend fun setExcluded(id: Long, excluded: Boolean) = dao.setExcluded(id, excluded, now())

    /** Takes a transaction out of the review inbox as it is. */
    suspend fun markReviewed(id: Long) = dao.setNeedsReview(id, needsReview = false, now = now())

    /** Joins the two sides of a self-transfer or card bill payment (CLAUDE.md rule 6). */
    suspend fun link(firstId: Long, secondId: Long) = dao.link(firstId, secondId, now())

    /** Clears the link on a transaction and on its other side. */
    suspend fun unlink(id: Long) = dao.unlink(id, now())
}
