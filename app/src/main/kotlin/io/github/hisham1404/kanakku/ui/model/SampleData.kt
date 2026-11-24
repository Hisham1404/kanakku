package io.github.hisham1404.kanakku.ui.model

// Invented example values from the design's data sheet, for previews until the database
// supplies real ones. Never put real messages, names or account digits here (CLAUDE.md rule 8).

// vararg takes any number of arguments as one array, like a rest parameter (...values) in JavaScript.
/** Whole rupees to paise, so the sample lists below stay readable. */
private fun rupees(vararg values: Long): List<Long> = values.map { it * 100 }

/** The data sheet's spendline: November 1 to 23 against all of October. */
val SampleSpendline = SpendlineData(
    currentMonthPaise = rupees(
        18649, 19933, 20079, 22079, 23258, 23823, 26169, 28968, 31968, 32810, 32959, 33171,
        33171, 34670, 34670, 35058, 35558, 34259, 34259, 35815, 37518, 41770, 43842,
    ),
    previousMonthPaise = rupees(
        18000, 18640, 18640, 19950, 22150, 22150, 23130, 25580, 28580, 29000, 29000, 30640,
        31400, 31400, 34290, 34820, 36000, 36000, 40120, 40810, 42260, 42260, 44600, 45460,
        48470, 48470, 49740, 50280, 52480, 53460, 54880,
    ),
    daysInMonth = 30,
    monthShortName = "Nov",
    previousMonthName = "October",
)
