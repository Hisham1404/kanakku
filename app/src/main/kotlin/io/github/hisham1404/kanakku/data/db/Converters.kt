package io.github.hisham1404.kanakku.data.db

import androidx.room3.ColumnTypeConverter
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.ledger.ReviewReason
import java.time.LocalDate

/**
 * Tells Room how to store types SQLite has no column type for. Room calls these functions itself,
 * for columns and for query parameters.
 *
 * Enums need nothing here: Room stores every enum as its name in a TEXT column. Renaming a stored
 * enum constant therefore needs a migration that rewrites the old text (see KanakkuDatabase).
 */
object Converters {
    /** A date as ISO text, such as "2026-11-24". ISO dates sort as text in date order, so range queries work. */
    @ColumnTypeConverter
    fun dateToText(date: LocalDate): String = date.toString()

    /** Reads [dateToText]'s text back. */
    @ColumnTypeConverter
    fun textToDate(text: String): LocalDate = LocalDate.parse(text)

    /**
     * The parser's hints as their names, sorted and joined by commas, such as "REFUND,REVERSAL".
     * Sorted, so the same set always gives the same text. No hints is the empty text.
     */
    @ColumnTypeConverter
    fun hintsToText(hints: Set<TxnHint>): String = hints.map { it.name }.sorted().joinToString(",")

    /** Reads [hintsToText]'s text back. An unknown name throws, so a renamed hint cannot vanish quietly. */
    @ColumnTypeConverter
    fun textToHints(text: String): Set<TxnHint> =
        if (text.isEmpty()) emptySet() else text.split(",").mapTo(mutableSetOf()) { enumValueOf<TxnHint>(it) }

    /** Why a row waits for review, stored like the hints: names sorted and joined by commas, empty for none. */
    @ColumnTypeConverter
    fun reviewToText(reasons: Set<ReviewReason>): String = reasons.map { it.name }.sorted().joinToString(",")

    /** Reads [reviewToText]'s text back. An unknown name throws, as for the hints. */
    @ColumnTypeConverter
    fun textToReview(text: String): Set<ReviewReason> =
        if (text.isEmpty()) emptySet() else text.split(",").mapTo(mutableSetOf()) { enumValueOf<ReviewReason>(it) }
}
