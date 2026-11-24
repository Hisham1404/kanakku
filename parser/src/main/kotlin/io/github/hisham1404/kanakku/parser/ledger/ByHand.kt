package io.github.hisham1404.kanakku.parser.ledger

/**
 * What you set by hand on one row (decision 4). The app keeps each in a column of its own, and
 * [LedgerPipeline] reads them every time it works the row out again, in a rebuild too, and never
 * changes them: what you set wins over every rule. A null field is one you never set, so the rules
 * decide it. The one exception is a link to a row that goes, or no longer counts: it goes with that
 * row, as the database clears it when the row is deleted. A row whose SMS is no longer a
 * transaction is kept, set aside, while you have set anything on it.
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
 * @property counted true when the row counts although it looks like a duplicate; false when it must
 *   not count, as for a duplicate you confirmed. A row you set aside gives the row it repeats what
 *   only it knew, as a sure duplicate does.
 * @property note your note. The pipeline only keeps it.
 */
data class ByHand(
    val kind: Kind? = null,
    val link: HandLink? = null,
    val categoryKey: String? = null,
    val counted: Boolean? = null,
    val note: String? = null,
) {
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
