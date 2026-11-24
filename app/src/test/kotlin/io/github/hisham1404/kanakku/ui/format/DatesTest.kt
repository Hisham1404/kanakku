package io.github.hisham1404.kanakku.ui.format

import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.assertEquals

/** The hand-written date words against the design's examples ("Sat, 21 Nov", "8:42 pm"). */
class DatesTest {

    private val today = LocalDate.of(2026, 11, 23)

    @Test
    fun dayHeadersSayTodayAndYesterdayThenTheDate() {
        assertEquals("Today", dayLabel(today, today))
        assertEquals("Yesterday", dayLabel(LocalDate.of(2026, 11, 22), today))
        assertEquals("Sat, 21 Nov", dayLabel(LocalDate.of(2026, 11, 21), today))
        assertEquals("Wed, 18 Nov", dayLabel(LocalDate.of(2026, 11, 18), today))
        assertEquals("Sun, 1 Nov", dayLabel(LocalDate.of(2026, 11, 1), today))
    }

    @Test
    fun timesUseTwelveHoursWithASmallAmOrPm() {
        assertEquals("8:42 pm", timeOfDay(LocalTime.of(20, 42)))
        assertEquals("9:05 am", timeOfDay(LocalTime.of(9, 5)))
        assertEquals("12:02 pm", timeOfDay(LocalTime.of(12, 2)))
        assertEquals("12:30 am", timeOfDay(LocalTime.of(0, 30)))
    }

    @Test
    fun momentsInsideASentence() {
        assertEquals("today, 9:14 am", relativeDateTime(LocalDateTime.of(2026, 11, 23, 9, 14), today))
        assertEquals("yesterday, 8:40 pm", relativeDateTime(LocalDateTime.of(2026, 11, 22, 20, 40), today))
        assertEquals("19 Nov, 6:02 pm", relativeDateTime(LocalDateTime.of(2026, 11, 19, 18, 2), today))
    }

    @Test
    fun monthAndDateNames() {
        assertEquals("November", monthName(today))
        assertEquals("Nov", monthShortName(today))
        assertEquals("3 Dec", shortDate(LocalDate.of(2026, 12, 3)))
        assertEquals("23 October", longDate(LocalDate.of(2026, 10, 23)))
    }

    @Test
    fun aTransactionScreenSpellsTheDayOut() {
        assertEquals("Saturday 21 November", fullDate(LocalDate.of(2026, 11, 21)))
        assertEquals("Monday 23 November", fullDate(today))
        assertEquals("21 Nov, 8:42 pm", shortDateTime(LocalDateTime.of(2026, 11, 21, 20, 42)))
    }
}
