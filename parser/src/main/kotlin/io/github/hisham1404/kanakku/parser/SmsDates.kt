package io.github.hisham1404.kanakku.parser

import java.time.LocalDate
import java.time.LocalTime

/**
 * Reads the dates and times banks write in SMS. Indian banks put the day first, so
 * "05/11/26" is 5 November 2026, never 11 May.
 *
 * Formats seen in real messages: 23-Nov-26, 23Nov26, 23NOV2026, 23-NOV-26, 23/11/26,
 * 23/11/2026, 23-11-26, 23/9/26, 2026-11-23, Jun 23, 2026, 9th Jul 2026.
 */
object SmsDates {
    private val MONTHS = mapOf(
        "JAN" to 1, "FEB" to 2, "MAR" to 3, "APR" to 4, "MAY" to 5, "JUN" to 6,
        "JUL" to 7, "AUG" to 8, "SEP" to 9, "SEPT" to 9, "OCT" to 10, "NOV" to 11, "DEC" to 12,
    )
    private const val MONTH_NAME =
        """(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"""

    /** A regex fragment that matches any date format above. Use it inside a template's pattern. */
    const val DATE =
        """(?:\d{4}-\d{1,2}-\d{1,2}|\d{1,2}(?:st|nd|rd|th)?[- ]?$MONTH_NAME[-, ]*(?:\d{4}|\d{2})|\d{1,2}[-/.]\d{1,2}[-/.](?:\d{4}|\d{2})|$MONTH_NAME \d{1,2},? \d{4})"""

    /** A regex fragment for a time: 14:05, 14:05:12, 9:41 AM. */
    const val TIME = """\d{1,2}:\d{2}(?::\d{2})?(?:\s?[AP]M)?"""

    private val DAY_MONTH_NAME_YEAR =
        parserRegex("""^(\d{1,2})(?:st|nd|rd|th)?[- ]?($MONTH_NAME)[-, ]*(\d{4}|\d{2})$""", ignoreCase = true)
    private val MONTH_NAME_DAY_YEAR =
        parserRegex("""^($MONTH_NAME) (\d{1,2}),? (\d{4})$""", ignoreCase = true)
    private val NUMERIC_DAY_FIRST = parserRegex("""^(\d{1,2})[-/.](\d{1,2})[-/.](\d{4}|\d{2})$""")
    private val ISO = parserRegex("""^(\d{4})-(\d{1,2})-(\d{1,2})$""")
    private val TIME_PARTS = parserRegex("""^(\d{1,2}):(\d{2})(?::(\d{2}))?\s?([AP]M)?$""", ignoreCase = true)

    /** Parses one date written in any of the formats above. Null if it is not a real date. */
    fun parseDate(written: String): LocalDate? {
        val s = written.trim()
        DAY_MONTH_NAME_YEAR.matchEntire(s)?.let { m ->
            return dateOf(year(m.groupValues[3]), month(m.groupValues[2]), m.groupValues[1].toInt())
        }
        MONTH_NAME_DAY_YEAR.matchEntire(s)?.let { m ->
            return dateOf(m.groupValues[3].toInt(), month(m.groupValues[1]), m.groupValues[2].toInt())
        }
        ISO.matchEntire(s)?.let { m ->
            return dateOf(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        NUMERIC_DAY_FIRST.matchEntire(s)?.let { m ->
            return dateOf(year(m.groupValues[3]), m.groupValues[2].toInt(), m.groupValues[1].toInt())
        }
        return null
    }

    /** Parses a time such as "14:05", "14:05:12" or "9:41 AM". Null if it is not a real time. */
    fun parseTime(written: String): LocalTime? {
        val m = TIME_PARTS.matchEntire(written.trim()) ?: return null
        var hour = m.groupValues[1].toInt()
        val minute = m.groupValues[2].toInt()
        val second = m.groupValues[3].ifEmpty { "0" }.toInt()
        when (m.groupValues[4].uppercase()) {
            "AM" -> if (hour == 12) hour = 0
            "PM" -> if (hour < 12) hour += 12
        }
        return runCatching { LocalTime.of(hour, minute, second) }.getOrNull()
    }

    private fun month(name: String): Int = MONTHS[name.uppercase().take(4)] ?: MONTHS.getValue(name.uppercase().take(3))

    private fun year(written: String): Int = written.toInt().let { if (written.length == 2) 2000 + it else it }

    private fun dateOf(year: Int, month: Int, day: Int): LocalDate? =
        runCatching { LocalDate.of(year, month, day) }.getOrNull()
}
