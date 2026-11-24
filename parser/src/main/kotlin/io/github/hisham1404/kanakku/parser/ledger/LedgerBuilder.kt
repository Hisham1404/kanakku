package io.github.hisham1404.kanakku.parser.ledger

/**
 * A ledger kept in memory and grown one SMS transaction at a time through [LedgerPipeline.add]:
 * what [LedgerPipeline.rebuild] runs on, and what the tests replay messages through. New rows get
 * ids counting up from [firstId], the way the database would hand them out, unless [add] is given
 * the ids to keep.
 *
 * `internal` means only code in the parser module, its tests included, can use it.
 */
internal class LedgerBuilder(private val pipeline: LedgerPipeline, firstId: Long = 1) {
    private val list = mutableListOf<LedgerRow>()

    /** Where each row id sits in [list], so a changed row is saved in its place. */
    private val positions = HashMap<Long, Int>()

    private var nextId = firstId

    /** Every row so far, in the order they were added, each derived row right after the row it came from. */
    val rows: List<LedgerRow> get() = list.toList()

    /** The row with this id. */
    fun row(id: Long): LedgerRow = list[positions.getValue(id)]

    /**
     * Adds one transaction, saves what it changed, and returns the update. [rowId] and [derivedId]
     * are ids to keep from an earlier run; a null one takes the next new id when it is used.
     * [byHand] and [derivedByHand] are what you set on those rows (see [LedgerPipeline.add]).
     */
    fun add(
        sms: SmsTransaction,
        rowId: Long? = null,
        derivedId: Long? = null,
        byHand: ByHand = ByHand.NONE,
        derivedByHand: ByHand = ByHand.NONE,
    ): LedgerUpdate {
        val id = rowId ?: nextId++
        // The next new id is only spent when the pipeline makes a card side with it.
        val cardId = derivedId ?: nextId
        val update = pipeline.add(sms, list, id, cardId, byHand, derivedByHand)
        if (update.derived != null && derivedId == null) nextId++
        save(update)
        return update
    }

    private fun save(update: LedgerUpdate) {
        for (row in update.changed) list[positions.getValue(row.entry.id)] = row
        for (row in update.added) {
            positions[row.entry.id] = list.size
            list += row
        }
    }
}
