package io.github.hisham1404.kanakku.data.db

import io.github.hisham1404.kanakku.parser.TxnHint
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ConvertersTest {
    @Test
    fun `a date is stored as ISO text and read back`() {
        val date = LocalDate.of(2026, 11, 24)
        assertEquals("2026-11-24", Converters.dateToText(date))
        assertEquals(date, Converters.textToDate("2026-11-24"))
    }

    @Test
    fun `dates stored as text sort in date order, so month queries can compare text`() {
        val dates = listOf(
            LocalDate.of(2026, 10, 1),
            LocalDate.of(2026, 9, 30),
            LocalDate.of(2027, 1, 2),
            LocalDate.of(2026, 12, 31),
        )
        assertEquals(dates.sorted(), dates.sortedBy { Converters.dateToText(it) })
    }

    @Test
    fun `no hints is the empty text`() {
        assertEquals("", Converters.hintsToText(emptySet()))
        assertEquals(emptySet<TxnHint>(), Converters.textToHints(""))
    }

    @Test
    fun `hints are stored sorted by name, whatever order they came in`() {
        assertEquals("REFUND,REVERSAL", Converters.hintsToText(setOf(TxnHint.REVERSAL, TxnHint.REFUND)))
        assertEquals("REFUND,REVERSAL", Converters.hintsToText(setOf(TxnHint.REFUND, TxnHint.REVERSAL)))
    }

    @Test
    fun `every hint survives the round trip`() {
        val all = TxnHint.entries.toSet()
        assertEquals(all, Converters.textToHints(Converters.hintsToText(all)))
        TxnHint.entries.forEach { hint ->
            assertEquals(setOf(hint), Converters.textToHints(Converters.hintsToText(setOf(hint))))
        }
    }

    @Test
    fun `an unknown hint name fails loudly instead of vanishing`() {
        assertFailsWith<IllegalArgumentException> { Converters.textToHints("REFUND,NOT_A_HINT") }
    }
}
