package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.ledger.LeftOut
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The month picker (decision 17) and the rows the lists show muted (decision 40). Every value here
 * is invented.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PastMonthTest {

    private val today = LocalDate.of(2026, 11, 23)
    private val october = YearMonth.of(2026, 10)

    /** A made-up ₹100 spend on [date], at 10 am. */
    private fun spend(id: Long, date: LocalDate, paise: Long = 10_000) = waitingSpend(id, payee = null, review = emptySet()).copy(
        dateTime = date.atTime(10, 0),
        amountPaise = paise,
        counting = Counting(leftOut = null, showsInLists = true, spendPaise = paise, leftOutByYouPaise = 0),
    )

    @Test
    fun `the picker offers this month even with no rows yet, then each earlier month with rows, newest first`() {
        val months = listOf(YearMonth.of(2026, 12), october, YearMonth.of(2025, 12))
        assertEquals(
            listOf(YearMonth.of(2026, 11), october, YearMonth.of(2025, 12)),
            monthOptions(months, today),
        )
        assertEquals("October", monthLabelOf(october))
        assertEquals("December 2025", monthLabelOf(YearMonth.of(2025, 12)))
    }

    private fun monthLabelOf(month: YearMonth) = monthOption(month, today).label

    /**
     * A clock that moves on with the test's virtual time from [start], as the phone's clock moves
     * on with its timers. [slept] moves it on alone, as the phone's clock moves on while it sleeps
     * and its timers stand still.
     */
    private class TestTimeClock(private val start: Instant, private val scheduler: TestCoroutineScheduler) : Clock() {
        var slept: Duration = Duration.ZERO

        override fun getZone(): ZoneId = IST

        override fun withZone(zone: ZoneId?): Clock = this

        override fun instant(): Instant = start.plusMillis(scheduler.currentTime).plus(slept)
    }

    @Test
    fun `today's date moves on at midnight, and within a minute of the phone waking`() = runTest {
        // 30 seconds before midnight: a plain once-a-minute check, or a midnight worked out in the
        // wrong time zone, would first look again at 00:00:30 and so fail this test.
        val clock = TestTimeClock(LocalDateTime.of(2026, 11, 30, 23, 59, 30).atZone(IST).toInstant(), testScheduler)
        val dates = mutableListOf<LocalDate>()
        backgroundScope.launch { dailyDates(clock).collect { dates += it } }
        runCurrent()
        assertEquals(listOf(LocalDate.of(2026, 11, 30)), dates)

        // A millisecond before midnight it is still 30 November; at midnight, 1 December.
        advanceTimeBy(30_000L - 1)
        assertEquals(listOf(LocalDate.of(2026, 11, 30)), dates)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 1)), dates)

        // The phone sleeps through the next midnight: its clock moves on a day while its timers
        // stand still. The date catches up within a minute of the phone waking.
        clock.slept = Duration.ofDays(1)
        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(LocalDate.of(2026, 12, 2), dates.last())
    }

    @Test
    fun `picking this month again goes back to following today`() {
        val choice = MonthChoice()
        choice.choose(october, today)
        assertEquals(october, choice.chosen.value)
        choice.choose(YearMonth.of(2026, 11), today)
        assertNull(choice.chosen.value)
    }

    @Test
    fun `a past month runs to its last day and is compared with the whole month before`() {
        val rows = listOf(spend(1, LocalDate.of(2026, 10, 2)), spend(2, LocalDate.of(2026, 10, 31), 5_000), spend(3, today))
        // September: ₹10 a day for 30 days.
        val september = (1..30).map { it * 1_000L }

        val spend = buildMonthSpend(rows, september, today, october)

        assertTrue(spend.isPast)
        assertEquals(LocalDate.of(2026, 10, 31), spend.today)
        assertEquals("October", spend.monthName)
        assertEquals("September", spend.previousMonthName)
        assertEquals(15_000L, spend.spentPaise)
        assertEquals(31, spend.spendline.currentMonthPaise.size)
        assertFalse(spend.spendline.endsToday)
        // The whole of September, not September by the 31st, which it does not have.
        assertEquals(30_000L, spend.previousByTodayPaise)
    }

    @Test
    fun `this month still runs to today`() {
        val spend = buildMonthSpend(listOf(spend(3, today)), emptyList(), today)
        assertFalse(spend.isPast)
        assertEquals(today, spend.today)
        assertTrue(spend.spendline.endsToday)
    }

    @Test
    fun `transactions show the month picked, and say it is a past month`() {
        val rows = listOf(spend(1, LocalDate.of(2026, 10, 2)), spend(3, today))

        val state = buildTransactionsUiState(rows, TransactionFilter.All, today, october)

        assertEquals(listOf(1L), state.days.flatMap { day -> day.rows.map { it.id } })
        assertEquals("October", state.monthName)
        assertTrue(state.isPastMonth)
        assertFalse(buildTransactionsUiState(rows, TransactionFilter.All, today).isPastMonth)
    }

    @Test
    fun `home shows the month picked in its hero, but card bills as of today`() {
        val home = buildHomeUiState(SampleTransactions, SampleCards, 0, emptyList(), today, october)

        assertEquals("October", home.monthSpend.monthName)
        val overdue = home.cardBills.first().status
        assertEquals(CardBillStatus.Due(LocalDate.of(2026, 11, 21), daysOverdue = 2), overdue)
    }

    @Test
    fun `rows left out by you or whose account is not added show with their reason`() {
        val byYou = spend(1, today).copy(counting = Counting(LeftOut.BY_YOU, showsInLists = true, spendPaise = 0, leftOutByYouPaise = 10_000))
        val notAdded = spend(2, today).copy(counting = Counting(LeftOut.NOT_ADDED, showsInLists = true, spendPaise = 0, leftOutByYouPaise = 0))
        val counted = spend(3, today)

        val rows = buildTransactionsUiState(listOf(byYou, notAdded, counted), TransactionFilter.All, today)
            .days.single().rows.associateBy { it.id }

        assertEquals(LeftOut.BY_YOU, rows.getValue(1).leftOut)
        assertEquals(LeftOut.NOT_ADDED, rows.getValue(2).leftOut)
        assertNull(rows.getValue(3).leftOut)
        // Muted: an amount that counts nowhere is not shown as spend.
        assertEquals(DisplayAmount.Rupees(10_000, AmountKind.NotSpend), rows.getValue(2).amount)
    }
}
