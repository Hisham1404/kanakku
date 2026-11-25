package io.github.hisham1404.kanakku.ui.home

import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.ui.insights.InsightsViewModel
import io.github.hisham1404.kanakku.ui.model.FakeLedgerSource
import io.github.hisham1404.kanakku.ui.model.FakeSettingsStore
import io.github.hisham1404.kanakku.ui.model.MonthChoice
import io.github.hisham1404.kanakku.ui.model.TransactionFilter
import io.github.hisham1404.kanakku.ui.transactions.TransactionsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The month picker (decision 17): one month for Home, Transactions and Insights, picked from the
 * months that have data. The sample ledger has November 2026 and October 2026.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MonthChoiceViewModelTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val october = YearMonth.of(2026, 10)

    @Test
    fun `a month picked on Home is the month Transactions and Insights show`() = runTest {
        val ledger = FakeLedgerSource()
        val choice = MonthChoice()
        val home = HomeViewModel(ledger, FakeSettingsStore(), FakeLedgerSource.SampleClock, choice)
        val transactions = TransactionsViewModel(ledger, FakeLedgerSource.SampleClock, TransactionFilter.All, choice)
        val insights = InsightsViewModel(ledger, FakeLedgerSource.SampleClock, choice)
        backgroundScope.launch { home.month.collect {} }
        backgroundScope.launch { home.uiState.collect {} }
        backgroundScope.launch { home.monthOptions.collect {} }
        backgroundScope.launch { transactions.uiState.collect {} }
        backgroundScope.launch { insights.month.collect {} }
        backgroundScope.launch { insights.uiState.collect {} }
        // The watchers run in backgroundScope, and runCurrent starts them. advanceUntilIdle would
        // never return here: a watched screen reads today's date again every minute (dailyDates).
        runCurrent()
        assertEquals("November", home.month.value.label)
        assertEquals(listOf(YearMonth.of(2026, 11), october), home.monthOptions.value.map { it.month })

        home.chooseMonth(october)
        runCurrent()

        assertEquals("October", home.month.value.label)
        assertEquals("October", home.uiState.value?.monthSpend?.monthName)
        assertTrue(home.uiState.value?.monthSpend?.isPast == true)
        assertEquals("October", transactions.uiState.value?.monthName)
        assertEquals("October", insights.month.value.label)
        assertEquals("October", insights.uiState.value?.monthSpend?.monthName)
    }

    /** A clock a test moves on by hand, as the days pass. */
    private class MovableClock(var now: Instant) : Clock() {
        override fun getZone(): ZoneId = IST

        override fun withZone(zone: ZoneId?): Clock = this

        override fun instant(): Instant = now
    }

    @Test
    fun `a screen you come back to after the month ended shows the new month`() = runTest {
        val clock = MovableClock(LocalDateTime.of(2026, 11, 30, 23, 50).atZone(IST).toInstant())
        val ledger = FakeLedgerSource()
        val choice = MonthChoice()
        val home = HomeViewModel(ledger, FakeSettingsStore(), clock, choice)
        val transactions = TransactionsViewModel(ledger, clock, TransactionFilter.All, choice)
        val insights = InsightsViewModel(ledger, clock, choice)
        // What each screen watches while it is on screen. The watchers run in backgroundScope, and
        // runCurrent starts them. advanceUntilIdle would never return here: a watched screen reads
        // today's date again every minute (dailyDates).
        fun watch() = listOf(
            backgroundScope.launch { home.month.collect {} },
            backgroundScope.launch { home.uiState.collect {} },
            backgroundScope.launch { transactions.uiState.collect {} },
            backgroundScope.launch { insights.month.collect {} },
            backgroundScope.launch { insights.uiState.collect {} },
        )
        val onScreen = watch()
        runCurrent()
        assertEquals("November", home.month.value.label)
        assertEquals("November", home.uiState.value?.monthSpend?.monthName)

        // You leave the app, and come back to it on 1 December.
        onScreen.forEach { it.cancel() }
        advanceTimeBy(6_000)
        clock.now = LocalDateTime.of(2026, 12, 1, 9, 0).atZone(IST).toInstant()
        watch()
        runCurrent()

        assertEquals("December", home.month.value.label)
        assertEquals("December", home.uiState.value?.monthSpend?.monthName)
        assertEquals("December", transactions.uiState.value?.monthName)
        assertEquals("December", insights.month.value.label)
        assertEquals("December", insights.uiState.value?.monthSpend?.monthName)
    }

    @Test
    fun `a screen left open as the month ends moves on to the new month at midnight`() = runTest {
        val clock = MovableClock(LocalDateTime.of(2026, 11, 30, 23, 50).atZone(IST).toInstant())
        val ledger = FakeLedgerSource()
        val choice = MonthChoice()
        val home = HomeViewModel(ledger, FakeSettingsStore(), clock, choice)
        val transactions = TransactionsViewModel(ledger, clock, TransactionFilter.All, choice)
        val insights = InsightsViewModel(ledger, clock, choice)
        backgroundScope.launch { home.month.collect {} }
        backgroundScope.launch { home.uiState.collect {} }
        backgroundScope.launch { home.monthOptions.collect {} }
        backgroundScope.launch { transactions.uiState.collect {} }
        backgroundScope.launch { insights.month.collect {} }
        backgroundScope.launch { insights.uiState.collect {} }
        backgroundScope.launch { insights.monthOptions.collect {} }
        runCurrent()
        assertEquals("November", home.month.value.label)

        // Ten minutes pass and the clock passes midnight, with every screen still watched and no
        // new transaction.
        clock.now = LocalDateTime.of(2026, 12, 1, 0, 0).atZone(IST).toInstant()
        advanceTimeBy(10 * 60_000L)
        runCurrent()

        val december = YearMonth.of(2026, 12)
        assertEquals("December", home.month.value.label)
        assertEquals("December", home.uiState.value?.monthSpend?.monthName)
        // The picker offers December, the month the screens now show, first.
        assertEquals(december, home.monthOptions.value.first().month)
        assertEquals("December", transactions.uiState.value?.monthName)
        assertEquals("December", insights.month.value.label)
        assertEquals("December", insights.uiState.value?.monthSpend?.monthName)
        assertEquals(december, insights.monthOptions.value.first().month)
    }
}
