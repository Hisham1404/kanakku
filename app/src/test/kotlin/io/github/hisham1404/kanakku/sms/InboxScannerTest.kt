package io.github.hisham1404.kanakku.sms

import io.github.hisham1404.kanakku.data.FakeRawMessageDao
import io.github.hisham1404.kanakku.data.FakeSettingsDao
import io.github.hisham1404.kanakku.data.IncomingSms
import io.github.hisham1404.kanakku.data.RawMessageGate
import io.github.hisham1404.kanakku.data.RawMessageRepository
import io.github.hisham1404.kanakku.data.SettingsRepository
import io.github.hisham1404.kanakku.data.db.MessageSource
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Every message is made up, in the shapes of the parser's fixtures. The fakes are in Fakes.kt. */
class InboxScannerTest {
    private val dayMs = 24 * 60 * 60 * 1_000L
    private var clock = 1_795_000_000_000L

    private val rawDao = FakeRawMessageDao()
    private val settingsDao = FakeSettingsDao()

    /** What the fake inbox holds, and the `since` of every read. */
    private val inbox = mutableListOf<IncomingSms>()
    private val reads = mutableListOf<Long?>()
    private val queued = mutableListOf<List<Long>>()

    /** When true, reading the inbox fails, as when Android stops the app in the middle of setup. */
    private var inboxFails = false

    /** When set, the read stops with an error after this many pages, as when Android stops a scan part way. */
    private var failAfterPages: Int? = null

    /** How many times the ledger rebuild was queued. */
    private var rebuildsQueued = 0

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

    private val scanner = InboxScanner(
        // Reads like InboxReader: oldest first, a page per pageSize rows. Every row counts as read,
        // but a page holds only the messages of senders Kanakku may keep.
        readInbox = { since, pageSize, onPage ->
            reads += since
            check(!inboxFails) { "The inbox could not be read" }
            val rows = inbox.filter { since == null || it.receivedAt >= since }.sortedBy { it.receivedAt }
            val stopAfter = failAfterPages
            rows.chunked(pageSize).forEachIndexed { index, chunk ->
                check(stopAfter == null || index < stopAfter) { "The scan was stopped" }
                val read = minOf((index + 1) * pageSize, rows.size)
                onPage(InboxPage(chunk.filter { RawMessageGate.mayKeepSender(it.sender) }, read = read, total = rows.size))
            }
        },
        rawMessages = RawMessageRepository(rawDao),
        settings = SettingsRepository(settingsDao, inTransaction = ::inTransaction, queueRebuildWork = { rebuildsQueued++ }),
        queueParse = { ids -> queued += ids },
        now = { clock },
    )

    private fun alert(receivedAt: Long, amount: String = "1,240.00") = IncomingSms(
        sender = "AX-ICICIT-S",
        body = "ICICI Bank Acct XX512 debited for Rs $amount on 21-Nov-26; ROHAN MEHRA credited. UPI:604512398765. " +
            "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000.",
        receivedAt = receivedAt,
        sentAt = receivedAt - 2_000,
        subId = 1,
        source = MessageSource.INBOX_SCAN,
    )

    /** Money moving in an account at a bank Kanakku has no templates for. The gate keeps it since version 2. */
    private fun otherBankAlert(receivedAt: Long) = IncomingSms(
        sender = "AX-HILLBK-S",
        body = "Rs 250.00 debited from your A/c XX1234 on 21-11-2026 via UPI to MANGO MART. Ref 604512398775.",
        receivedAt = receivedAt,
        sentAt = receivedAt - 2_000,
        subId = 1,
        source = MessageSource.INBOX_SCAN,
    )

    /** A message from a person, which Kanakku never keeps. */
    private fun personal(receivedAt: Long) = IncomingSms(
        sender = "+919000000000",
        body = "Reaching in ten minutes. Paid Rs 300 for the cab, will settle later.",
        receivedAt = receivedAt,
        sentAt = receivedAt - 2_000,
        subId = 1,
        source = MessageSource.INBOX_SCAN,
    )

    private val bankOtp = IncomingSms(
        sender = "JX-ICICIT-S",
        body = "482913 is your OTP for login. Do not share it with anyone.",
        receivedAt = clock - 5 * dayMs,
        sentAt = null,
        subId = null,
        source = MessageSource.INBOX_SCAN,
    )

    @Test
    fun `the first scan reads the whole inbox, stores the bank alerts and queues them for parsing`() = runTest {
        inbox += listOf(alert(clock - 30 * dayMs), bankOtp, alert(clock - dayMs, amount = "60.00"))
        val progress = mutableListOf<ScanProgress>()

        val stored = scanner.firstScan { progress += it }

        assertEquals(listOf<Long?>(null), reads)
        assertEquals(2, stored)
        assertEquals(2, rawDao.rows.size)
        assertEquals(listOf(rawDao.rows.map { it.id }), queued)
        assertEquals(ScanProgress(done = 3, total = 3), progress.last())
        assertEquals(clock.toString(), settingsDao.values[InboxScanner.KEY_LAST_SCANNED_AT])
        assertTrue(scanner.isFirstScanDone())
        assertEquals(RawMessageGate.VERSION.toString(), settingsDao.values[InboxScanner.KEY_GATE_VERSION])
        // Once the stored messages are parsed, the ledger is rebuilt over them.
        assertNotNull(settingsDao.values[SettingsRepository.KEY_LEDGER_REBUILD])
        assertEquals(1, rebuildsQueued)
    }

    @Test
    fun `once the first scan has finished, starting it again reads nothing`() = runTest {
        inbox += alert(clock - dayMs)
        scanner.firstScan()

        assertEquals(0, scanner.firstScan())
        assertEquals(1, reads.size)
    }

    @Test
    fun `a catch-up reads from three days before the last scan, and queues only new rows`() = runTest {
        inbox += alert(clock - 10 * dayMs)
        scanner.firstScan()
        val firstScanAt = clock
        queued.clear()

        clock += 6 * 60 * 60 * 1_000L
        inbox += alert(clock - 60_000, amount = "75.00")
        val stored = scanner.catchUp()

        assertEquals(firstScanAt - InboxScanner.OVERLAP_MS, reads.last())
        assertEquals(1, stored)
        assertEquals(listOf(listOf(rawDao.rows.last().id)), queued)
        assertEquals(clock.toString(), settingsDao.values[InboxScanner.KEY_LAST_SCANNED_AT])
        assertEquals(1, rebuildsQueued, "Only the first scan asked for a rebuild")
    }

    @Test
    fun `a last scan time in the future counts as now`() = runTest {
        settingsDao.values[InboxScanner.KEY_LAST_SCANNED_AT] = (clock + 40 * dayMs).toString()
        settingsDao.values[InboxScanner.KEY_FIRST_SCAN_DONE_AT] = clock.toString()
        settingsDao.values[InboxScanner.KEY_GATE_VERSION] = RawMessageGate.VERSION.toString()

        scanner.catchUp()

        assertEquals(clock - InboxScanner.OVERLAP_MS, reads.single())
    }

    @Test
    fun `a catch-up before any full scan reads everything and counts as the first scan`() = runTest {
        inbox += alert(clock - 90 * dayMs)

        assertEquals(1, scanner.catchUp())

        assertEquals(listOf<Long?>(null), reads)
        assertNotNull(settingsDao.values[InboxScanner.KEY_FIRST_SCAN_DONE_AT])
    }

    @Test
    fun `the first scan sets where the ledger's history ends, and a full scan after it never moves it`() = runTest {
        val settings = SettingsRepository(settingsDao, inTransaction = { it() })
        // The clock reads 18 Nov 2026 in India, so history is everything dated before 1 Oct 2026,
        // the first day of the month before (decision 8). It is saved before the inbox is read.
        inboxFails = true
        assertFailsWith<IllegalStateException> { scanner.firstScan() }
        assertEquals(LocalDate.of(2026, 10, 1), settings.historyStart())

        // Setup was interrupted, so a catch-up six weeks later reads the whole inbox again.
        inboxFails = false
        clock += 45 * dayMs
        inbox += alert(clock - dayMs)
        assertEquals(1, scanner.catchUp())

        assertEquals(listOf<Long?>(null, null), reads)
        assertEquals(LocalDate.of(2026, 10, 1), settings.historyStart())
    }

    @Test
    fun `a big inbox is saved in chunks, with progress after each one`() = runTest {
        repeat(450) { i -> inbox += alert(clock - (i + 1) * 60_000L) }
        val progress = mutableListOf<ScanProgress>()

        assertEquals(450, scanner.firstScan { progress += it })

        assertEquals(listOf(0, 200, 400, 450), progress.map { it.done })
        assertTrue(progress.all { it.total == 450 })
        assertEquals(listOf(200, 200, 50), queued.map { it.size })
    }

    @Test
    fun `rows from senders Kanakku never keeps count as read, and store nothing`() = runTest {
        repeat(250) { i -> inbox += personal(clock - (i + 1) * 60_000L) }
        val progress = mutableListOf<ScanProgress>()

        assertEquals(0, scanner.firstScan { progress += it })

        assertEquals(listOf(0, 200, 250), progress.map { it.done })
        assertTrue(progress.all { it.total == 250 })
        assertTrue(rawDao.rows.isEmpty())
        assertTrue(queued.isEmpty())
        assertTrue(scanner.isFirstScanDone())
        // A full scan asks for the rebuild whatever it stored; the rebuild finds nothing to change.
        assertEquals(1, rebuildsQueued)
    }

    @Test
    fun `after an update that lets the gate keep more, one catch-up reads the whole inbox again`() = runTest {
        // As an install from before the update left things: a full scan finished, no gate version saved.
        val alreadyStored = alert(clock - 20 * dayMs)
        RawMessageRepository(rawDao).save(alreadyStored)
        val firstScanDoneAt = (clock - 10 * dayMs).toString()
        settingsDao.values[InboxScanner.KEY_FIRST_SCAN_DONE_AT] = firstScanDoneAt
        settingsDao.values[InboxScanner.KEY_LAST_SCANNED_AT] = (clock - dayMs).toString()
        inbox += listOf(alreadyStored, otherBankAlert(clock - 15 * dayMs))

        assertEquals(1, scanner.catchUp())

        assertEquals(listOf<Long?>(null), reads)
        assertEquals("AX-HILLBK-S", rawDao.rows.last().sender)
        assertEquals(RawMessageGate.VERSION.toString(), settingsDao.values[InboxScanner.KEY_GATE_VERSION])
        assertEquals(firstScanDoneAt, settingsDao.values[InboxScanner.KEY_FIRST_SCAN_DONE_AT])
        assertNotNull(settingsDao.values[SettingsRepository.KEY_LEDGER_REBUILD])
        assertEquals(1, rebuildsQueued)

        // The next catch-up reads from when the full scan began, less the overlap, and asks for no rebuild.
        val fullScanAt = clock
        clock += 6 * 60 * 60 * 1_000L
        scanner.catchUp()
        assertEquals(fullScanAt - InboxScanner.OVERLAP_MS, reads.last())
        assertEquals(1, rebuildsQueued)
    }

    @Test
    fun `a scan that stops part way keeps the pages it saved, but is not taken as finished`() = runTest {
        repeat(450) { i -> inbox += alert(clock - (i + 1) * 60_000L) }
        failAfterPages = 1

        assertFailsWith<IllegalStateException> { scanner.firstScan() }

        assertEquals(200, rawDao.rows.size)
        assertEquals(listOf(200), queued.map { it.size })
        assertNull(settingsDao.values[InboxScanner.KEY_LAST_SCANNED_AT])
        assertNull(settingsDao.values[InboxScanner.KEY_GATE_VERSION])
        assertFalse(scanner.isFirstScanDone())
        assertEquals(0, rebuildsQueued)

        // Tried again, it reads everything, and stores only what the first try did not.
        failAfterPages = null
        assertEquals(250, scanner.firstScan())
        assertEquals(450, rawDao.rows.size)
        assertTrue(scanner.isFirstScanDone())
        assertEquals(1, rebuildsQueued)
    }

    @Test
    fun `a full scan whose rebuild request cannot be saved records no finished scan, so the next one reads everything again`() = runTest {
        inbox += alert(clock - dayMs)
        // The rebuild request cannot be written, as on a full disk.
        settingsDao.beforePut = { key -> check(key != SettingsRepository.KEY_LEDGER_REBUILD) { "disk full" } }

        assertFailsWith<IllegalStateException> { scanner.firstScan() }

        assertNull(settingsDao.values[InboxScanner.KEY_GATE_VERSION], "Saved with the rebuild request, or not at all")
        assertNull(settingsDao.values[InboxScanner.KEY_FIRST_SCAN_DONE_AT])
        assertFalse(scanner.isFirstScanDone())
        assertEquals(0, rebuildsQueued)

        // The next catch-up is a full scan again, and asks for the rebuild this time.
        settingsDao.beforePut = {}
        scanner.catchUp()
        assertEquals(null, reads.last())
        assertTrue(scanner.isFirstScanDone())
        assertNotNull(settingsDao.values[SettingsRepository.KEY_LEDGER_REBUILD])
        assertEquals(1, rebuildsQueued)
    }

    @Test
    fun `a full scan ends by asking for the rebuild, even when a try that stopped part way stored everything`() = runTest {
        // Every message Kanakku keeps is in the first two pages; the last page is all from people.
        repeat(400) { i -> inbox += alert(clock - (1_000 + i) * 60_000L) }
        repeat(50) { i -> inbox += personal(clock - (i + 1) * 60_000L) }
        failAfterPages = 2

        assertFailsWith<IllegalStateException> { scanner.firstScan() }
        assertEquals(400, rawDao.rows.size)
        assertEquals(0, rebuildsQueued)

        failAfterPages = null
        assertEquals(0, scanner.firstScan())

        assertTrue(scanner.isFirstScanDone())
        assertNotNull(settingsDao.values[SettingsRepository.KEY_LEDGER_REBUILD])
        assertEquals(1, rebuildsQueued)
    }
}
