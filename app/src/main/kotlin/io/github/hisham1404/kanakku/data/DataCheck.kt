package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.LedgerCounts
import io.github.hisham1404.kanakku.data.db.PairCount
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.SetAsideFlags
import io.github.hisham1404.kanakku.data.db.StatusCount
import io.github.hisham1404.kanakku.parser.ledger.LeftOut
import io.github.hisham1404.kanakku.parser.ledger.PairStrength
import io.github.hisham1404.kanakku.parser.ledger.PairType
import io.github.hisham1404.kanakku.parser.ledger.leftOut

/**
 * What Settings > Data check shows (decision 11): counts from the real database, and the time of
 * the last scan. Numbers only, no message text, no amounts and no names. The first check on the
 * phone reads it against the private ledger report.
 *
 * @property messages stored messages by parse status, every status listed, zeros included.
 * @property failedSaves messages whose last save failed (decision 10).
 * @property transactions every ledger row.
 * @property duplicatesSetAside rows set aside as a repeat of another alert: excluded, with a sure
 *   duplicate record, and left out by the parser's counting rule. A duplicate you counted is your
 *   word that it is a payment of its own, so it is not one of them (decision 37).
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
         * The data check from the database's counts, the flags of the rows the ledger set aside and
         * the last scan time as settings keep it (text, or null). Every status and pair type is
         * listed, so a zero shows as a zero.
         */
        fun from(
            statuses: List<StatusCount>,
            ledger: LedgerCounts,
            setAside: List<SetAsideFlags>,
            pairs: List<PairCount>,
            lastScanAt: String?,
        ): DataCheck {
            val byStatus = statuses.associate { it.status to it.count }
            fun countOf(type: PairType, strength: PairStrength) =
                pairs.filter { it.type == type && it.strength == strength }.sumOf { it.count }
            return DataCheck(
                messages = ParseStatus.entries.associateWith { byStatus[it] ?: 0 },
                failedSaves = ledger.failedSaves,
                transactions = ledger.transactions,
                duplicatesSetAside = setAside.count { it.duplicateSure == true && leftOutAsDuplicate(it) },
                possibleDuplicates = ledger.possibleDuplicates,
                derivedCardSides = ledger.derivedSides,
                pairs = PairType.entries.associateWith { Strengths(countOf(it, PairStrength.STRONG), countOf(it, PairStrength.WEAK)) },
                lastScanAt = lastScanAt?.toLongOrNull(),
            )
        }

        /** Whether the counting rule leaves this set-aside row out as a duplicate. */
        private fun leftOutAsDuplicate(row: SetAsideFlags): Boolean =
            leftOut(keptAside = row.keptAside, countedByHand = row.handCounted, excluded = true, notAdded = false) == LeftOut.DUPLICATE
    }
}
