package io.github.hisham1404.kanakku.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Query
import io.github.hisham1404.kanakku.parser.ledger.PairStrength
import io.github.hisham1404.kanakku.parser.ledger.PairType
import kotlinx.coroutines.flow.Flow

// Room entities, DAOs, Flow and suspend functions are explained at the top of Accounts.kt.

/** How many stored messages have one parse status. */
data class StatusCount(
    @ColumnInfo(name = "parse_status") val status: ParseStatus,
    val count: Int,
)

/**
 * Counts over the ledger and the messages, for the data check.
 *
 * @property transactions every ledger row, typed ones included.
 * @property sureDuplicates rows set aside as a repeat of another alert (excluded).
 * @property possibleDuplicates rows that may repeat another, kept for review.
 * @property derivedSides card sides the ledger made itself, from a bank credit (decision 5).
 * @property failedSaves messages whose last save failed; at the third failure, one waiting for its
 *   first parse moves to the unknown queue (decision 10).
 */
data class LedgerCounts(
    val transactions: Int,
    @ColumnInfo(name = "sure_duplicates") val sureDuplicates: Int,
    @ColumnInfo(name = "possible_duplicates") val possibleDuplicates: Int,
    @ColumnInfo(name = "derived_sides") val derivedSides: Int,
    @ColumnInfo(name = "failed_saves") val failedSaves: Int,
)

/** How many pairs the ledger made of one type and strength, each pair counted once. */
data class PairCount(
    @ColumnInfo(name = "link_type") val type: PairType,
    @ColumnInfo(name = "link_strength") val strength: PairStrength,
    val count: Int,
)

/**
 * Counts for Settings > Data check (decision 11). They read numbers only: never a message's
 * sender or text, an amount or a name. Each is a Flow, so the screen updates as the ledger fills.
 */
@Dao
interface DataCheckDao {
    /** Stored messages by parse status. A status no message has is missing. */
    @Query("SELECT parse_status, COUNT(*) AS count FROM raw_messages GROUP BY parse_status")
    fun messagesByStatus(): Flow<List<StatusCount>>

    /** The ledger's counts, in one row. A duplicate is counted as the private ledger report counts it. */
    @Query(
        "SELECT " +
            "(SELECT COUNT(*) FROM transactions) AS transactions, " +
            "(SELECT COUNT(*) FROM transactions WHERE duplicate_sure = 1) AS sure_duplicates, " +
            "(SELECT COUNT(*) FROM transactions WHERE duplicate_sure = 0) AS possible_duplicates, " +
            "(SELECT COUNT(*) FROM transactions WHERE derived = 1) AS derived_sides, " +
            "(SELECT COUNT(*) FROM raw_messages WHERE failure_reason IS NOT NULL) AS failed_saves",
    )
    fun ledgerCounts(): Flow<LedgerCounts>

    /**
     * Pairs by type and strength. A pair links two rows to each other, both with its type, so it is
     * counted from the side with the lower id only. A derived card side and a link you made have no
     * type, so they are not pairs.
     */
    @Query(
        "SELECT link_type, link_strength, COUNT(*) AS count FROM transactions " +
            "WHERE link_type IS NOT NULL AND link_strength IS NOT NULL AND id < linked_txn_id " +
            "GROUP BY link_type, link_strength",
    )
    fun pairCounts(): Flow<List<PairCount>>
}
