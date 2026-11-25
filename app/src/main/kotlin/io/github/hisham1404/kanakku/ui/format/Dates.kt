package io.github.hisham1404.kanakku.ui.format

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

// Plain Kotlin with no Android or Compose imports, so it runs in fast JVM unit tests.
// Dates are written out by hand, in English and the Indian way (the day before the month):
// "Sat, 21 Nov", "8:42 pm". java.time's own formatters can word things differently from one
// Java version to the next, and the phone and the unit tests run different ones.
// Days in another year are not marked: the screens show one month at a time, and a month in
// another year says its year ([monthLabel]).

private val MonthNames = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)

private val DayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

/** The month's full name: "November". */
fun monthName(date: LocalDate): String = MonthNames[date.monthValue - 1]

/**
 * A month as the month picker and the headings name it: "November" in the year [today] falls in,
 * "December 2025" in any other year.
 */
fun monthLabel(month: YearMonth, today: LocalDate): String {
    val name = MonthNames[month.monthValue - 1]
    return if (month.year == today.year) name else "$name ${month.year}"
}

/** The month's short name: "Nov". */
fun monthShortName(date: LocalDate): String = monthName(date).take(3)

/** Day and short month: "21 Nov". */
fun shortDate(date: LocalDate): String = "${date.dayOfMonth} ${monthShortName(date)}"

/** Day and full month, for screen readers: "23 November". */
fun longDate(date: LocalDate): String = "${date.dayOfMonth} ${monthName(date)}"

private val FullDayNames = listOf(
    "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday",
)

/** A date in full, as a transaction screen shows it: "Saturday 21 November". */
fun fullDate(date: LocalDate): String =
    "${FullDayNames[date.dayOfWeek.value - 1]} ${longDate(date)}"

/** A short date and time, as over an SMS: "21 Nov, 8:42 pm". */
fun shortDateTime(dateTime: LocalDateTime): String =
    "${shortDate(dateTime.toLocalDate())}, ${timeOfDay(dateTime.toLocalTime())}"

/** The header over one day's transactions: "Today", "Yesterday" or "Sat, 21 Nov". */
fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> "${DayNames[date.dayOfWeek.value - 1]}, ${shortDate(date)}"
}

/** A time the Indian way, with a small am or pm: "8:42 pm", "12:02 pm", "9:05 am". */
fun timeOfDay(time: LocalTime): String {
    val hour = if (time.hour % 12 == 0) 12 else time.hour % 12
    val minutes = time.minute.toString().padStart(2, '0')
    val half = if (time.hour < 12) "am" else "pm"
    return "$hour:$minutes $half"
}

/**
 * A moment for use inside a sentence such as "As of …": "today, 9:14 am",
 * "yesterday, 8:40 pm" or "19 Nov, 6:02 pm".
 */
fun relativeDateTime(dateTime: LocalDateTime, today: LocalDate): String {
    val date = dateTime.toLocalDate()
    val day = when (date) {
        today -> "today"
        today.minusDays(1) -> "yesterday"
        else -> shortDate(date)
    }
    return "$day, ${timeOfDay(dateTime.toLocalTime())}"
}
