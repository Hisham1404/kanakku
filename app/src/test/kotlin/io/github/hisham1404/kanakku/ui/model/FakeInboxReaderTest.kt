package io.github.hisham1404.kanakku.ui.model

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The pretend inbox read. `runTest` runs on a virtual clock, so the read's pauses take no real
 * time. The reader runs in `backgroundScope`, which the test ends by itself when it finishes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FakeInboxReaderTest {

    @Test
    fun theBoardsMomentHasTheBoardsNumbers() {
        val state = fakeScanState(read = 3_486)
        assertEquals(ScanStatus.Reading, state.status)
        assertEquals(5_812, state.messagesTotal)
        assertEquals(6, state.accountsFound)
        assertEquals(1_204, state.transactionsFound)
    }

    @Test
    fun nothingIsFoundBeforeTheFirstMessage() {
        val state = fakeScanState(read = 0)
        assertEquals(0, state.accountsFound)
        assertEquals(0, state.transactionsFound)
    }

    @Test
    fun aReadGoesToTheLastMessageAndIsDone() = runTest {
        val reader = FakeInboxReader(backgroundScope)
        reader.startScan()
        // advanceUntilIdle would not wait for backgroundScope's work, so move the clock instead:
        // the whole read takes about six seconds.
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(ScanStatus.Done, reader.scan.value.status)
        assertEquals(5_812, reader.scan.value.messagesRead)
    }

    @Test
    fun startingAgainDuringAReadDoesNotStartOver() = runTest {
        val reader = FakeInboxReader(backgroundScope, tickMillis = 100)
        reader.startScan()
        advanceTimeBy(1_000)
        runCurrent()
        val readSoFar = reader.scan.value.messagesRead
        assertTrue(readSoFar in 1 until 5_812)

        reader.startScan()
        runCurrent()
        assertEquals(readSoFar, reader.scan.value.messagesRead)
    }

    @Test
    fun namesYouGiveReplaceOnlyTheirSuggestions() = runTest {
        val reader = FakeInboxReader(backgroundScope)
        reader.nameAccounts(mapOf(1L to "ICICI ••7302"))
        val accounts = reader.foundAccounts.first()
        assertEquals("ICICI ••7302", accounts.first { it.id == 1L }.name)
        assertEquals("SBI savings", accounts.first { it.id == 2L }.name)
    }
}
