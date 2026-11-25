package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.TransactionDao
import io.github.hisham1404.kanakku.data.db.TransactionEntity
import io.github.hisham1404.kanakku.data.db.TransactionWithMessage
import io.github.hisham1404.kanakku.data.db.byHand
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.categories.cleanMerchant
import io.github.hisham1404.kanakku.parser.ledger.HandLink
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.LedgerPipeline
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * The ledger for the screens: transactions by month, by account and for review, and what you set
 * by hand on them. The amount, date, digits and direction are never edited here; they come only
 * from the parser (CLAUDE.md rule 3).
 *
 * What you set by hand is saved in the row's own columns (decision 4), and the ledger rules work
 * the row out again at once ([LedgerWriter.editByHand]), so its review reasons, kind and category
 * follow. A rebuild and a newer parser keep it.
 *
 * @param pipeline builds the ledger pipeline with everything as it is stored now (LedgerInputs).
 * @param now the clock, in epoch milliseconds.
 */
class LedgerRepository(
    private val dao: TransactionDao,
    private val writer: LedgerWriter,
    private val pipeline: suspend () -> LedgerPipeline,
    private val categories: CategoryRepository,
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

    /** Every transaction with its SMS, newest first, as they change: what the screens read. */
    fun allWithMessages(): Flow<List<TransactionWithMessage>> = dao.observeAllWithMessages()

    /** One transaction with its original SMS, for the detail screen. */
    fun withMessage(id: Long): Flow<TransactionWithMessage?> = dao.observeWithMessage(id)

    /**
     * You filed the rows [ids] under [categoryKey], from the review inbox or the detail screen. Each
     * row keeps it as set by hand, which answers its category question, and the categoriser learns
     * it for each of their payees (decision 13). With [always] ("Always put X in Y") the label wins
     * outright and a rule is saved too. Review passes every row of one merchant, so one answer
     * files them all (decision 8).
     *
     * What it learns is saved in the same transaction as the rows, and a rebuild is queued after,
     * so the payees' other rows that you did not set by hand, history rows included, take the new
     * category through the correction layer (decision 18).
     */
    suspend fun setCategory(ids: List<Long>, categoryKey: String, always: Boolean = false) {
        val today = Instant.ofEpochMilli(now()).atZone(IST).toLocalDate()
        writer.editByHand(
            ids,
            pipeline(),
            othersMayChange = true,
            alsoSave = { rows ->
                rows.map { cleanMerchant(it.counterparty, it.vpa, it.channel) }.distinct().forEach { merchant ->
                    categories.learn(merchant, categoryKey, always, today)
                }
            },
        ) { it.byHand().copy(categoryKey = categoryKey) }
    }

    /** You set the row's kind, such as a transfer between your accounts; null hands it back to the rules. */
    suspend fun setKind(id: Long, kind: Kind?) {
        writer.editByHand(listOf(id), pipeline(), othersMayChange = true) { it.byHand().copy(kind = kind) }
    }

    /**
     * You said whether the row counts: true for a row that looks like a duplicate but is a payment
     * of its own, false for one that must not count, such as a duplicate you confirmed. Null hands
     * it back to the rules. It changes only whether this row counts (decision 37). A row kept set
     * aside keeps what it had: whether it counts waits until its SMS makes it again (decision 38).
     */
    suspend fun setCounted(id: Long, counted: Boolean?) {
        writer.editByHand(listOf(id), pipeline(), othersMayChange = true) { row ->
            if (row.keptAside) row.byHand() else row.byHand().copy(counted = counted)
        }
    }

    /**
     * You linked two rows as the two sides of one movement of money (CLAUDE.md rule 6). Set their
     * kinds as well if they changed. Every row either of them was linked to before, by the rules or
     * by hand, is freed in the same edit (decision 39): its link is cleared, to nothing rather than
     * to "no other side", so the rebuild that follows may pair it again, and no row stays linked to
     * a row that is linked elsewhere.
     *
     * A row kept set aside, and a card side Kanakku made, cannot be linked: the first waits until
     * its SMS makes it again (decision 38), and the second always stays with its bank row, so unlink
     * that row instead. The rebuild would undo either link (decision 37).
     */
    suspend fun link(firstId: Long, secondId: Long) {
        require(firstId != secondId) { "A transaction cannot be linked to itself" }
        val rows = listOf(firstId, secondId).map { requireNotNull(dao.get(it)) { "No transaction has this id" } }
        require(rows.none { it.keptAside }) { "A row kept set aside is linked only once its SMS makes it again" }
        require(rows.none { it.derived }) { "A card side Kanakku made stays linked with its bank row" }
        val oldPartners = rows.flatMap { listOfNotNull(it.linkedTxnId, it.handLinkedId) }.distinct()
        writer.editByHand(listOf(firstId, secondId), pipeline(), othersMayChange = true, free = oldPartners) { row ->
            row.byHand().copy(link = HandLink.LinkedTo(if (row.id == firstId) secondId else firstId))
        }
    }

    /**
     * You said the row, and the row it was linked to, have no other side. A card side Kanakku made
     * goes with its link (LedgerWriter.editByHand). A row kept set aside has no link to break.
     */
    suspend fun unlink(id: Long) {
        val other = dao.get(id)?.linkedTxnId
        writer.editByHand(listOfNotNull(id, other), pipeline(), othersMayChange = true) { row ->
            if (row.keptAside) row.byHand() else row.byHand().copy(link = HandLink.Unlinked)
        }
    }

    /**
     * Saves a cash spend you entered with Quick add (decision 20): [amountPaise] as you typed it,
     * spent [at] (a time in India) under [categoryKey]. It is a row of its own with no SMS, which a
     * rebuild keeps (decision 42). Returns its id.
     */
    suspend fun addCashSpend(amountPaise: Long, categoryKey: String, at: LocalDateTime): Long =
        writer.addCashSpend(amountPaise, at.toLocalDate(), at.atZone(IST).toInstant(), categoryKey, pipeline())

    /** Sets your note on a transaction. A blank note clears it. */
    suspend fun setNote(id: Long, note: String?) = dao.setNote(id, note?.takeIf { it.isNotBlank() }, now())
}
