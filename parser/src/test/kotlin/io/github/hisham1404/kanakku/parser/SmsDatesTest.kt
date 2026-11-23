package io.github.hisham1404.kanakku.parser

import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SmsDatesTest {
    private val nov23 = LocalDate.of(2026, 11, 23)

    @Test
    fun `reads day, month name and year in every spelling banks use`() {
        listOf("23-Nov-26", "23Nov26", "23NOV2026", "23-NOV-26", "23 Nov 2026", "23rd Nov 2026").forEach {
            assertEquals(nov23, SmsDates.parseDate(it), it)
        }
    }

    @Test
    fun `reads numeric dates with the day first`() {
        listOf("23/11/26", "23/11/2026", "23-11-26", "23.11.2026").forEach {
            assertEquals(nov23, SmsDates.parseDate(it), it)
        }
        assertEquals(LocalDate.of(2026, 11, 5), SmsDates.parseDate("05/11/26"))
        assertEquals(LocalDate.of(2026, 9, 5), SmsDates.parseDate("5/9/26"))
    }

    @Test
    fun `reads ISO dates and month-first dates`() {
        assertEquals(nov23, SmsDates.parseDate("2026-11-23"))
        assertEquals(LocalDate.of(2026, 6, 23), SmsDates.parseDate("Jun 23, 2026"))
        assertEquals(LocalDate.of(2026, 7, 9), SmsDates.parseDate("9th Jul 2026"))
    }

    @Test
    fun `rejects dates that do not exist`() {
        assertNull(SmsDates.parseDate("31-Feb-26"))
        assertNull(SmsDates.parseDate("32/01/26"))
        assertNull(SmsDates.parseDate("yesterday"))
    }

    @Test
    fun `reads times`() {
        assertEquals(LocalTime.of(14, 5), SmsDates.parseTime("14:05"))
        assertEquals(LocalTime.of(14, 5, 12), SmsDates.parseTime("14:05:12"))
        assertEquals(LocalTime.of(9, 41), SmsDates.parseTime("9:41 AM"))
        assertEquals(LocalTime.of(12, 15), SmsDates.parseTime("12:15 PM"))
        assertEquals(LocalTime.of(0, 0), SmsDates.parseTime("12:00 AM"))
        assertNull(SmsDates.parseTime("25:00"))
    }
}
