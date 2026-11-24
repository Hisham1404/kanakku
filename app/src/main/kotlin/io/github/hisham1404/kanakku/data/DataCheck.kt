package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.LedgerCounts
import io.github.hisham1404.kanakku.data.db.PairCount
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.StatusCount
import io.github.hisham1404.kanakku.parser.ledger.PairStrength
import io.github.hisham1404.kanakku.parser.ledger.PairType

/**
 * What Settings > Data check shows (decision 11): counts from the real database, and the time of
 * the last scan. Numbers only, no message text, no amounts and no names. The first check on the
 * phone reads it against the private ledger report.
 *
 * @property messages stored messages by parse status, every status listed, zeros included.
 * @property failedSaves messages whose last save failed (decision 10).
 * @property transactions every ledger row.
 * @property duplicatesSetAside rows set aside as a repeat of another alert.
 * @property possibleDuplicates rows that may repeat another, kept for review.
 * @property derivedCardSides card sides the ledger made itself, from a bank credit.
 * @property pairs pairs by type, every type listed, each pair counted once.
 * @property lastScanAt when the last finished inbox scan began, in epoch milliseconds, or null
 *   before the first.
 */
data class DataCheck(
    val messages: Map<ParseStatus, Int>,
    val failedSaves: Int,
    val transactions: Int,
    val duplicatesSetAside: Int,
    val possibleDuplicates: Int,
    val derivedCardSides: Int,
    val pairs: Map<PairType, Strengths>,
    val lastScanAt: Long?,
) {
    /** How many pairs of one type are [strong] and how many [weak]. */
    data class Strengths(val strong: Int, val weak: Int)

    companion object {
        /**
         * The data check from the database's counts and the last scan time as settings keep it
         * (text, or null). Every status and pair type is listed, so a zero shows as a zero.
         */
        fun from(statuses: List<StatusCount>, ledger: LedgerCounts, pairs: List<PairCount>, lastScanAt: String?): DataCheck {
            val byStatus = statuses.associate { it.status to it.count }
            fun countOf(type: PairType, strength: PairStrength) =
                pairs.filter { it.type == type && it.strength == strength }.sumOf { it.count }
            return DataCheck(
                messages = ParseStatus.entries.associateWith { byStatus[it] ?: 0 },
                failedSaves = ledger.failedSaves,
                transactions = ledger.transactions,
                duplicatesSetAside = ledger.sureDuplicates,
                possibleDuplicates = ledger.possibleDuplicates,
                derivedCardSides = ledger.derivedSides,
                pairs = PairType.entries.associateWith { Strengths(countOf(it, PairStrength.STRONG), countOf(it, PairStrength.WEAK)) },
                lastScanAt = lastScanAt?.toLongOrNull(),
            )
        }
    }
}
