package io.github.hisham1404.kanakku.data.db

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The message is made up, in the shape of the parser's ICICI fixtures. */
class DedupeKeyTest {
    private val sender = "AX-ICICIT-S"
    private val body =
        "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; ROHAN MEHRA credited. UPI:604512398765. " +
            "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000."
    private val sentAt = 1_795_000_000_000L

    @Test
    fun `the same message always gives the same key, as 64 hex characters`() {
        val key = dedupeKey(sender, sentAt, sentAt + 2_000, body)
        assertEquals(key, dedupeKey(sender, sentAt, sentAt + 2_000, body))
        assertTrue(Regex("[0-9a-f]{64}").matches(key), key)
    }

    @Test
    fun `when the SMS centre's stamp is known, the moment the phone saw it does not matter`() {
        // A live capture and a later inbox scan see one SMS a little apart.
        assertEquals(dedupeKey(sender, sentAt, sentAt + 1_500, body), dedupeKey(sender, sentAt, sentAt + 4_000, body))
    }

    @Test
    fun `without a stamp the received time is used, and zero or less counts as no stamp`() {
        val received = sentAt + 1_500
        val key = dedupeKey(sender, null, received, body)
        assertEquals(key, dedupeKey(sender, 0, received, body))
        assertEquals(key, dedupeKey(sender, -1, received, body))
        assertNotEquals(key, dedupeKey(sender, null, received + 1, body))
    }

    @Test
    fun `one SMS read twice gets the same key, even when the SMS app rewrote its spacing or its sender`() {
        val key = dedupeKey(sender, sentAt, sentAt + 1_500, body)
        // AOSP's SMS app stores a form feed as a line break. Others may change line endings, keep
        // trailing spaces, or write the sender without its prefix's hyphen and its suffix.
        val withFormFeed = body.replace("credited. ", "credited.\u000C")
        assertEquals(key, dedupeKey(sender, sentAt, sentAt + 1_500, withFormFeed))
        assertEquals(key, dedupeKey(sender, sentAt, sentAt + 4_000, withFormFeed.replace('\u000C', '\n')))
        assertEquals(key, dedupeKey(sender, sentAt, sentAt + 4_000, body.replace(". ", ".\r\n") + "  "))
        assertEquals(key, dedupeKey(sender, sentAt, sentAt + 4_000, body.replace("1,240", "1,2​40")))
        assertEquals(key, dedupeKey("AXICICIT", sentAt, sentAt + 4_000, body))
        assertEquals(key, dedupeKey(" ICICIT ", sentAt, sentAt + 4_000, body))
    }

    @Test
    fun `a different sender, time or body is a different message`() {
        val key = dedupeKey(sender, sentAt, sentAt, body)
        assertNotEquals(key, dedupeKey("JX-SBIUPI-S", sentAt, sentAt, body))
        assertNotEquals(key, dedupeKey(sender, sentAt + 1_000, sentAt, body))
        assertNotEquals(key, dedupeKey(sender, sentAt, sentAt, body.replace("1,240.00", "1,240.01")))
    }
}
