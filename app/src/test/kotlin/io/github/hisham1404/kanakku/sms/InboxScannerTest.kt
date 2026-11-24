package io.github.hisham1404.kanakku.sms

import io.github.hisham1404.kanakku.data.FakeRawMessageDao
import io.github.hisham1404.kanakku.data.FakeSettingsDao
import io.github.hisham1404.kanakku.data.IncomingSms
import io.github.hisham1404.kanakku.data.RawMessageRepository
import io.github.hisham1404.kanakku.data.SettingsRepository
import io.github.hisham1404.kanakku.data.db.MessageSource
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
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

    private val scanner = InboxScanner(
        readInbox = { since ->
            reads += since
            inbox.filter { since == null || it.receivedAt >= since }
        },
        rawMessages = RawMessageRepository(rawDao),
        settings = SettingsRepository(settingsDao),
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
    }

    @Test
    fun `a last scan time in the future counts as now`() = runTest {
        settingsDao.values[InboxScanner.KEY_LAST_SCANNED_AT] = (clock + 40 * dayMs).toString()
        settingsDao.values[InboxScanner.KEY_FIRST_SCAN_DONE_AT] = clock.toString()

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
    fun `a big inbox is saved in chunks, with progress after each one`() = runTest {
        repeat(450) { i -> inbox += alert(clock - (i + 1) * 60_000L) }
        val progress = mutableListOf<ScanProgress>()

        assertEquals(450, scanner.firstScan { progress += it })

        assertEquals(listOf(0, 200, 400, 450), progress.map { it.done })
        assertTrue(progress.all { it.total == 450 })
        assertEquals(listOf(200, 200, 50), queued.map { it.size })
    }
}
