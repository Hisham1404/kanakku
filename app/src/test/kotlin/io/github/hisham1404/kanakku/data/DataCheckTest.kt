package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.LedgerCounts
import io.github.hisham1404.kanakku.data.db.PairCount
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.SetAsideFlags
import io.github.hisham1404.kanakku.data.db.StatusCount
import io.github.hisham1404.kanakku.parser.ledger.PairStrength
import io.github.hisham1404.kanakku.parser.ledger.PairType
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Every count is made up. */
class DataCheckTest {
    private val emptyLedger = LedgerCounts(transactions = 0, possibleDuplicates = 0, derivedSides = 0, failedSaves = 0)

    /** A sure duplicate the ledger set aside, with nothing you said about counting it. */
    private val sureDuplicate = SetAsideFlags(keptAside = false, handCounted = null, duplicateSure = true)

    @Test
    fun `an empty database lists every status and pair type as zero, and no scan yet`() {
        val check = DataCheck.from(statuses = emptyList(), ledger = emptyLedger, setAside = emptyList(), pairs = emptyList(), lastScanAt = null)

        assertEquals(ParseStatus.entries.toSet(), check.messages.keys)
        assertTrue(check.messages.values.all { it == 0 })
        assertEquals(PairType.entries.toSet(), check.pairs.keys)
        assertTrue(check.pairs.values.all { it == DataCheck.Strengths(strong = 0, weak = 0) })
        assertNull(check.lastScanAt)
    }

    @Test
    fun `each count lands on its status, its pair type and strength, or its ledger line`() {
        val check = DataCheck.from(
            statuses = listOf(StatusCount(ParseStatus.TRANSACTION, 120), StatusCount(ParseStatus.UNKNOWN, 7)),
            ledger = LedgerCounts(transactions = 131, possibleDuplicates = 2, derivedSides = 3, failedSaves = 1),
            setAside = List(4) { sureDuplicate },
            pairs = listOf(
                PairCount(PairType.TRANSFER, PairStrength.STRONG, 9),
                PairCount(PairType.TRANSFER, PairStrength.WEAK, 2),
                PairCount(PairType.CARD_BILL, PairStrength.STRONG, 5),
            ),
            lastScanAt = "1795000000000",
        )

        assertEquals(120, check.messages[ParseStatus.TRANSACTION])
        assertEquals(7, check.messages[ParseStatus.UNKNOWN])
        assertEquals(0, check.messages[ParseStatus.PENDING])
        assertEquals(131, check.transactions)
        assertEquals(4, check.duplicatesSetAside)
        assertEquals(2, check.possibleDuplicates)
        assertEquals(3, check.derivedCardSides)
        assertEquals(1, check.failedSaves)
        assertEquals(DataCheck.Strengths(strong = 9, weak = 2), check.pairs[PairType.TRANSFER])
        assertEquals(DataCheck.Strengths(strong = 5, weak = 0), check.pairs[PairType.CARD_BILL])
        assertEquals(DataCheck.Strengths(strong = 0, weak = 0), check.pairs[PairType.REVERSAL])
        assertEquals(1_795_000_000_000L, check.lastScanAt)
    }

    @Test
    fun `a last scan time that is not a number shows as no scan`() {
        assertNull(DataCheck.from(emptyList(), emptyLedger, emptyList(), emptyList(), lastScanAt = "soon").lastScanAt)
    }

    @Test
    fun `duplicates set aside are the sure duplicates that count nowhere, not one you counted or a row kept set aside`() {
        val check = DataCheck.from(
            statuses = emptyList(),
            ledger = emptyLedger,
            setAside = listOf(
                sureDuplicate,
                // You said it does not count either: still a duplicate set aside.
                sureDuplicate.copy(handCounted = false),
                // You counted it: your word that it is a payment of its own (decision 37).
                sureDuplicate.copy(handCounted = true),
                // Kept set aside for what you set on it (decision 38): no duplicate record.
                SetAsideFlags(keptAside = true, handCounted = null, duplicateSure = null),
            ),
            pairs = emptyList(),
            lastScanAt = null,
        )

        assertEquals(2, check.duplicatesSetAside)
    }
}
