package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.MessageSource
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.parser.OtpDetector
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every value is made up; the stored texts do not matter here. The fakes are in Fakes.kt. */
class ParserUpgradeTest {
    private val rawDao = FakeRawMessageDao()
    private val settingsDao = FakeSettingsDao()
    private val queued = mutableListOf<List<Long>>()
    private val versions = mapOf("icici-bank" to 3, "sbi" to 2)

    private fun upgrade(versions: Map<String, Int> = this.versions) = ParserUpgrade(
        rawMessages = RawMessageRepository(rawDao),
        settings = SettingsRepository(settingsDao, inTransaction = { it() }),
        versions = versions,
        queueParse = { ids -> queued += ids },
    )

    private fun row(id: Long, status: ParseStatus, set: String? = null, version: Int? = null) {
        rawDao.rows += RawMessageEntity(
            id = id,
            sender = "AX-ICICIT-S",
            body = "made-up text",
            receivedAt = 1_795_000_000_000L + id,
            sentAt = null,
            subId = null,
            source = MessageSource.INBOX_SCAN,
            dedupeKey = "key-$id",
            parseStatus = status,
            parserSet = set,
            parserVersion = version,
            parsedAt = if (status == ParseStatus.PENDING) null else 100,
        )
    }

    @Test
    fun `when the versions change, messages read by another version and ones no template recognised are queued`() = runTest {
        row(1, ParseStatus.TRANSACTION, "icici-bank", 2) // read by an older version
        row(2, ParseStatus.TRANSACTION, "icici-bank", 3) // read by the current one
        row(3, ParseStatus.UNKNOWN) // the unknown queue
        row(4, ParseStatus.PROMOTION) // a bank advert
        row(5, ParseStatus.PENDING) // waiting for its first parse anyway
        row(6, ParseStatus.NOTICE, "old-set", 1) // read by a set that no longer exists
        row(7, ParseStatus.CARD_BILL, "sbi", 2)

        assertEquals(4, upgrade().queueRereads())

        assertEquals(listOf(listOf(1L, 3L, 4L, 6L)), queued)
        assertEquals("icici-bank=3,sbi=2", settingsDao.values[ParserUpgrade.KEY_PARSER_VERSIONS])
    }

    @Test
    fun `once checked, only messages still read by another version are queued again`() = runTest {
        row(1, ParseStatus.TRANSACTION, "icici-bank", 2)
        row(3, ParseStatus.UNKNOWN)
        upgrade().queueRereads()
        queued.clear()

        // Message 1 could not be saved, so it is still at the old version; message 3 was checked.
        assertEquals(1, upgrade().queueRereads())

        assertEquals(listOf(listOf(1L)), queued)
    }

    @Test
    fun `a new version queues the unknown queue again`() = runTest {
        row(3, ParseStatus.UNKNOWN)
        upgrade().queueRereads()
        queued.clear()

        assertEquals(1, upgrade(versions + ("sbi" to 3)).queueRereads())

        assertEquals(listOf(listOf(3L)), queued)
        assertEquals("icici-bank=3,sbi=3", settingsDao.values[ParserUpgrade.KEY_PARSER_VERSIONS])
    }

    @Test
    fun `a new OTP detector queues every parsed message again, since any of them may read as an OTP now`() = runTest {
        row(1, ParseStatus.TRANSACTION, "icici-bank", 3) // read by the current version of its set
        row(2, ParseStatus.NOTICE, "sbi", 2)
        row(3, ParseStatus.UNKNOWN)
        row(4, ParseStatus.PENDING) // waiting for its first parse anyway
        upgrade(versions + (OtpDetector.VERSION_KEY to 1)).queueRereads()
        queued.clear()

        // The detector goes up and no set does, as when a change to the detector forgot the sets.
        assertEquals(3, upgrade(versions + (OtpDetector.VERSION_KEY to 2)).queueRereads())

        assertEquals(listOf(listOf(1L, 2L, 3L)), queued)
        queued.clear()
        assertEquals(0, upgrade(versions + (OtpDetector.VERSION_KEY to 2)).queueRereads(), "Checked once, they are not queued again")
    }

    @Test
    fun `a message you marked not money is read again only for a new OTP detector`() = runTest {
        row(1, ParseStatus.NOT_MONEY)
        upgrade(versions + (OtpDetector.VERSION_KEY to 1)).queueRereads()
        queued.clear()

        // Every set changes: the unknown queue would be read again, but not this message.
        assertEquals(0, upgrade(versions.mapValues { it.value + 1 } + (OtpDetector.VERSION_KEY to 1)).queueRereads())
        // A new detector may read it as an OTP, which must not be kept.
        assertEquals(1, upgrade(versions.mapValues { it.value + 1 } + (OtpDetector.VERSION_KEY to 2)).queueRereads())
        assertEquals(listOf(listOf(1L)), queued)
    }

    @Test
    fun `nothing is queued when no message needs it, and the versions are still saved`() = runTest {
        row(2, ParseStatus.TRANSACTION, "icici-bank", 3)

        assertEquals(0, upgrade().queueRereads())

        assertTrue(queued.isEmpty())
        assertEquals("icici-bank=3,sbi=2", settingsDao.values[ParserUpgrade.KEY_PARSER_VERSIONS])
    }

    @Test
    fun `the same versions always give the same text, whatever their order`() {
        assertEquals(
            ParserUpgrade.versionsText(mapOf("sbi" to 2, "icici-bank" to 3)),
            ParserUpgrade.versionsText(linkedMapOf("icici-bank" to 3, "sbi" to 2)),
        )
    }
}
