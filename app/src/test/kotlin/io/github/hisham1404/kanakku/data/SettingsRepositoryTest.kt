package io.github.hisham1404.kanakku.data

import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The typed settings the ledger reads (decision 12). Every name and UPI ID is made up. */
class SettingsRepositoryTest {
    private var rebuildsQueued = 0
    private val settingsDao = FakeSettingsDao()
    private val settings = SettingsRepository(settingsDao, inTransaction = ::inTransaction, queueRebuildWork = { rebuildsQueued++ })

    /** Like a database transaction: when the block fails, the settings go back to how they were. */
    private suspend fun inTransaction(block: suspend () -> Unit) {
        val saved = settingsDao.values.toMap()
        try {
            block()
        } catch (e: Throwable) {
            settingsDao.values.clear()
            settingsDao.values.putAll(saved)
            throw e
        }
    }

    @Test
    fun `your names and their rebuild request are saved together, or not at all`() = runTest {
        // The rebuild request cannot be written, as on a full disk.
        settingsDao.beforePut = { key -> check(key != SettingsRepository.KEY_LEDGER_REBUILD) { "disk full" } }

        assertFailsWith<IllegalStateException> { settings.setSelfNames(listOf("Rohan Mehra")) }

        assertEquals(emptyList<String>(), settings.selfNames(), "No change is saved without its rebuild (decision 3)")
        assertEquals(0, rebuildsQueued)

        // So saving the same names again later is a change, and asks for the rebuild.
        settingsDao.beforePut = {}
        settings.setSelfNames(listOf("Rohan Mehra"))
        assertEquals(listOf("Rohan Mehra"), settings.selfNames())
        assertTrue(settings.isLedgerRebuildNeeded())
        assertEquals(1, rebuildsQueued)
    }

    @Test
    fun `your names are saved trimmed, without blanks or repeats, and a change asks for a ledger rebuild`() = runTest {
        assertEquals(emptyList<String>(), settings.selfNames())

        settings.setSelfNames(listOf(" Rohan Mehra ", "", "R Mehra", "Rohan Mehra"))

        assertEquals(listOf("Rohan Mehra", "R Mehra"), settings.selfNames())
        assertTrue(settings.isLedgerRebuildNeeded())
        assertEquals(1, rebuildsQueued)

        settings.clearLedgerRebuildRequest(assertNotNull(settings.ledgerRebuildRequest()))
        settings.setSelfNames(listOf("Rohan Mehra", "R Mehra "))
        assertFalse(settings.isLedgerRebuildNeeded(), "The same names again change nothing")
        assertEquals(1, rebuildsQueued)
    }

    @Test
    fun `your UPI IDs are saved the same way`() = runTest {
        settings.setOwnUpiIds(listOf("rohan.mehra@okexample", " rohan.mehra@okexample ", " "))

        assertEquals(listOf("rohan.mehra@okexample"), settings.ownUpiIds())
        assertTrue(settings.isLedgerRebuildNeeded())
        assertEquals(1, rebuildsQueued)
    }

    @Test
    fun `each rebuild request is new, and clearing an older one leaves the newer one waiting`() = runTest {
        settings.markLedgerRebuildNeeded()
        val first = assertNotNull(settings.ledgerRebuildRequest())
        settings.markLedgerRebuildNeeded()
        val second = assertNotNull(settings.ledgerRebuildRequest())
        assertNotEquals(first, second)
        // Marking queues no work: the caller queues it once its database transaction is saved.
        assertEquals(0, rebuildsQueued)

        settings.clearLedgerRebuildRequest(first)
        assertEquals(second, settings.ledgerRebuildRequest())

        settings.clearLedgerRebuildRequest(second)
        assertFalse(settings.isLedgerRebuildNeeded())
    }

    @Test
    fun `cash withdrawals count as spending until you turn that off`() = runTest {
        assertTrue(settings.countCashWithdrawals())
        settings.setCountCashWithdrawals(false)
        assertFalse(settings.countCashWithdrawals())
        settings.setCountCashWithdrawals(true)
        assertTrue(settings.countCashWithdrawals())
    }

    @Test
    fun `the history start is set once`() = runTest {
        assertNull(settings.historyStart())
        settings.setHistoryStartIfUnset(LocalDate.of(2026, 10, 1))
        settings.setHistoryStartIfUnset(LocalDate.of(2027, 1, 1))
        assertEquals(LocalDate.of(2026, 10, 1), settings.historyStart())
    }
}
