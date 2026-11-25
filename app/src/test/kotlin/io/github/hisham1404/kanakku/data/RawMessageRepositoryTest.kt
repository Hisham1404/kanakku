package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.MessageSource
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Every message is made up, in the shapes of the parser's fixtures. The fake DAO is in Fakes.kt. */
class RawMessageRepositoryTest {
    private val dao = FakeRawMessageDao()
    private val repository = RawMessageRepository(dao, now = { 42L })

    private val sentAt = 1_795_000_000_000L
    private val alert =
        "ICICI Bank Acct XX512 debited for Rs 60.00 on 20-Nov-26; hilltopbooks@okexample credited. UPI:604512398766. " +
            "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000."

    private fun sms(
        body: String = alert,
        sender: String = "AX-ICICIT-S",
        sentAt: Long? = this.sentAt,
        receivedAt: Long = this.sentAt + 1_500,
        subId: Int? = 1,
        source: MessageSource = MessageSource.LIVE,
    ) = IncomingSms(sender, body, receivedAt, sentAt, subId, source)

    /** A stored message with [status]; its made-up text does not matter here. */
    private fun storedRow(id: Long, status: ParseStatus) = RawMessageEntity(
        id = id,
        sender = "AX-ICICIT-S",
        body = "Made-up text about an invented shop, Quillfeather Stores",
        receivedAt = sentAt + id,
        sentAt = null,
        subId = null,
        source = MessageSource.INBOX_SCAN,
        dedupeKey = "key-$id",
        parseStatus = status,
    )

    @Test
    fun `a bank alert is stored as it arrived, waiting for the parser`() = runTest {
        val id = assertNotNull(repository.save(sms()))
        val row = dao.rows.single()
        assertEquals(id, row.id)
        assertEquals(alert, row.body)
        assertEquals(sentAt, row.sentAt)
        assertEquals(1, row.subId)
        assertEquals(MessageSource.LIVE, row.source)
        assertEquals(ParseStatus.PENDING, row.parseStatus)
        assertEquals(listOf(id), repository.pendingIds(limit = 10))
    }

    @Test
    fun `the same SMS caught live and found again by an inbox scan is stored once`() = runTest {
        assertNotNull(repository.save(sms(receivedAt = sentAt + 1_500, source = MessageSource.LIVE)))
        assertNull(repository.save(sms(receivedAt = sentAt + 3_000, source = MessageSource.INBOX_SCAN)))
        assertNull(repository.save(sms(receivedAt = sentAt + 3_000, source = MessageSource.INBOX_SCAN)))
        assertEquals(1, dao.rows.size)
    }

    @Test
    fun `a live SMS and its inbox copy are stored once, even when the SMS app rewrote its line breaks`() = runTest {
        val live = alert.replace("credited. ", "credited.\u000C")
        assertNotNull(repository.save(sms(body = live, receivedAt = sentAt + 1_500, source = MessageSource.LIVE)))
        val inboxCopy = sms(body = live.replace('\u000C', '\n'), sender = "AXICICIT", receivedAt = sentAt + 3_000, source = MessageSource.INBOX_SCAN)
        assertNull(repository.save(inboxCopy))
        assertEquals(1, dao.rows.size)
    }

    @Test
    fun `two identical alerts at different times are both kept`() = runTest {
        assertNotNull(repository.save(sms(sentAt = sentAt)))
        assertNotNull(repository.save(sms(sentAt = sentAt + 60_000, receivedAt = sentAt + 61_000)))
        assertEquals(2, dao.rows.size)
    }

    @Test
    fun `OTPs and other senders are dropped before anything is written`() = runTest {
        assertNull(repository.save(sms(body = "482913 is your OTP for login. Do not share it with anyone.")))
        assertNull(repository.save(sms(sender = "VK-MYSHOP-S", body = "Your order A1234 has been shipped.")))
        assertEquals(0, dao.rows.size)
    }

    @Test
    fun `an unknown SIM and a missing SMS centre stamp are stored as null`() = runTest {
        repository.save(sms(sentAt = 0, subId = -1))
        val row = dao.rows.single()
        assertNull(row.sentAt)
        assertNull(row.subId)
    }

    @Test
    fun `marking a message parsed records the parser and the time`() = runTest {
        val id = assertNotNull(repository.save(sms()))
        repository.markParsed(id, ParseStatus.TRANSACTION, parserSet = "icici-bank", parserVersion = 3)
        val row = assertNotNull(repository.get(id))
        assertEquals(ParseStatus.TRANSACTION, row.parseStatus)
        assertEquals("icici-bank", row.parserSet)
        assertEquals(3, row.parserVersion)
        assertEquals(42L, row.parsedAt)
        assertEquals(emptyList<Long>(), repository.pendingIds(limit = 10))
    }

    @Test
    fun `saving a batch keeps the bank alerts, drops the rest, and returns only the new rows`() = runTest {
        val alreadyStored = assertNotNull(repository.save(sms(source = MessageSource.LIVE)))
        val second = sms(body = alert.replace("Rs 60.00", "Rs 75.00"), sentAt = sentAt + 60_000, source = MessageSource.INBOX_SCAN)

        val newIds = repository.saveAll(
            listOf(
                sms(source = MessageSource.INBOX_SCAN), // the alert caught live already
                sms(body = "482913 is your OTP for login. Do not share it with anyone.", source = MessageSource.INBOX_SCAN),
                sms(sender = "VK-MYSHOP-S", body = "Your order A1234 has been shipped.", source = MessageSource.INBOX_SCAN),
                second,
            ),
        )

        assertEquals(1, newIds.size)
        assertEquals(listOf(alreadyStored, newIds.single()), dao.rows.map { it.id })
        assertEquals(MessageSource.INBOX_SCAN, dao.rows.last().source)
        assertEquals(emptyList<Long>(), repository.saveAll(listOf(second)))
    }

    @Test
    fun `not money takes an unknown message out of the queue and keeps it, and keep stops it asking`() = runTest {
        dao.rows += storedRow(1, ParseStatus.UNKNOWN)
        dao.rows += storedRow(2, ParseStatus.UNKNOWN)
        dao.rows += storedRow(3, ParseStatus.TRANSACTION)

        repository.markNotMoney(1)
        repository.keep(2)
        // A message that is no longer unknown is left as it is.
        repository.markNotMoney(3)
        repository.keep(3)

        assertEquals(ParseStatus.NOT_MONEY, dao.rows.single { it.id == 1L }.parseStatus, "Kept, with its new status")
        assertEquals(listOf(2L), repository.unknownQueue().first().map { it.id })
        assertTrue(dao.rows.single { it.id == 2L }.kept)
        assertEquals(0, repository.unknownWaitingCount().first(), "A kept message stops asking")
        assertEquals(1, repository.unknownCount().first(), "It stays in the queue")
        assertEquals(ParseStatus.TRANSACTION, dao.rows.single { it.id == 3L }.parseStatus)
        assertFalse(dao.rows.single { it.id == 3L }.kept)
    }
}
