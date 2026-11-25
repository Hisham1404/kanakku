package io.github.hisham1404.kanakku.parser.ledger

/**
 * What you set by hand on one row (decision 4). The app keeps each in a column of its own, and
 * [LedgerPipeline] reads them every time it works the row out again, in a rebuild too, and never
 * changes them: what you set wins over every rule. A null field is one you never set, so the rules
 * decide it. The one exception is a link to a row that goes, or is set aside: it goes with that
 * row, as the database clears it when the row is deleted. A row whose SMS is no longer a
 * transaction, or a card side the pipeline no longer makes, is kept, set aside, while you have set
 * anything on it besides a link ([setsMoreThanLink], decision 38).
 *
 * Schema version 1 of the app's database has never shipped, so these columns may still change in
 * place. From the first install on, every change ships with a migration (CLAUDE.md rule 10).
 *
 * @property kind the kind you chose. The row takes it, sure, with the reason "You set this", and no
 *   pair may change it.
 * @property link the other side you linked by hand, or your word that the row has none. Either way
 *   the rules stop looking for the row's other side and make no card side for it, and no other row
 *   pairs with it. Set it on both rows. A link sets no kind: when you confirm that two rows are a
 *   transfer between your accounts, set the kind on both as well.
 * @property categoryKey the category you chose. It wins over every layer of the categoriser.
 * @property counted true when the row counts although the pipeline left it out, as a duplicate you
 *   say is a payment of its own; false when it must not count, as a duplicate you confirmed. It
 *   changes only whether this row counts ([counts]): the row keeps its kind, its link, its card
 *   side and its duplicate record, so a rebuild keeps everything as it was (decision 37). A row
 *   kept set aside ([LedgerRow.keptAside]) counts nowhere, whatever this says.
 * @property note your note. The pipeline only keeps it.
 */
data class ByHand(
    val kind: Kind? = null,
    val link: HandLink? = null,
    val categoryKey: String? = null,
    val counted: Boolean? = null,
    val note: String? = null,
) {
    /**
     * True when you set something here besides a link or an unlink: a row like this is kept, set
     * aside, rather than deleted when the pipeline no longer makes it (decision 38). A link alone
     * goes with the row, as the database clears it.
     */
    val setsMoreThanLink: Boolean get() = copy(link = null) != NONE

    companion object {
        /** Nothing set by hand, as on every new row. */
        val NONE = ByHand()
    }
}

/**
 * A link you made or broke by hand.
 *
 * A sealed interface is a closed set of cases: a `when` over it must handle both.
 */
sealed interface HandLink {
    /** You linked the row with the row [id]. */
    data class LinkedTo(val id: Long) : HandLink

    /** You said the row has no other side. */
    data object Unlinked : HandLink
}
