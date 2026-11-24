package io.github.hisham1404.kanakku.sms

import io.github.hisham1404.kanakku.data.db.MessageSource
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Every message is made up, in the shapes of the parser's fixtures. */
class SmsPartsTest {
    private val receivedAt = 1_795_000_001_500L
    private val firstStamp = 1_795_000_000_000L

    private val alertStart = "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; ROHAN MEHRA cre"
    private val alertEnd = "dited. UPI:604512398765. Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000."

    @Test
    fun `the parts of a long SMS are joined in order, with nothing between them`() {
        val joined = SmsParts.join(
            listOf(
                SmsPart("AX-ICICIT-S", alertStart, firstStamp),
                SmsPart("AX-ICICIT-S", alertEnd, firstStamp + 1_000),
            ),
            receivedAt = receivedAt,
            subId = 2,
        ).single()

        assertEquals("AX-ICICIT-S", joined.sender)
        assertEquals(alertStart + alertEnd, joined.body)
        assertEquals(receivedAt, joined.receivedAt)
        assertEquals(firstStamp, joined.sentAt)
        assertEquals(2, joined.subId)
        assertEquals(MessageSource.LIVE, joined.source)
    }

    @Test
    fun `parts from two senders become two messages, each joined in the order its parts arrived`() {
        val joined = SmsParts.join(
            listOf(
                SmsPart("AX-ICICIT-S", "one ", firstStamp),
                SmsPart("JD-SLCBNK-S", "uno ", firstStamp + 10),
                SmsPart("AX-ICICIT-S", "two", firstStamp + 20),
                SmsPart("JD-SLCBNK-S", "dos", firstStamp + 30),
            ),
            receivedAt = receivedAt,
            subId = null,
        )

        assertEquals(listOf("AX-ICICIT-S", "JD-SLCBNK-S"), joined.map { it.sender })
        assertEquals(listOf("one two", "uno dos"), joined.map { it.body })
        assertEquals(listOf(firstStamp, firstStamp + 10), joined.map { it.sentAt })
    }

    @Test
    fun `parts without a sender are dropped, and a part without text adds none`() {
        val joined = SmsParts.join(
            listOf(
                SmsPart(null, "lost", firstStamp),
                SmsPart("  ", "lost too", firstStamp),
                SmsPart(" AX-ICICIT-S ", "kept", firstStamp),
                SmsPart("AX-ICICIT-S", null, firstStamp),
            ),
            receivedAt = receivedAt,
            subId = null,
        )

        assertEquals("AX-ICICIT-S", joined.single().sender)
        assertEquals("kept", joined.single().body)
    }

    @Test
    fun `a missing SMS centre stamp becomes null`() {
        val joined = SmsParts.join(listOf(SmsPart("AX-ICICIT-S", "text", 0)), receivedAt = receivedAt, subId = null)
        assertNull(joined.single().sentAt)
    }

    @Test
    fun `a bank alert split in two is kept as one message`() {
        val kept = SmsParts.toStore(
            listOf(SmsPart("AX-ICICIT-S", alertStart, firstStamp), SmsPart("AX-ICICIT-S", alertEnd, firstStamp)),
            receivedAt = receivedAt,
            subId = 1,
        )
        assertEquals(alertStart + alertEnd, kept.single().body)
    }

    @Test
    fun `an OTP split across two parts is dropped, though neither part alone looks like one`() {
        val firstHalf = "Your OTP for login is "
        val secondHalf = "482913. Do not share it with anyone."
        listOf(firstHalf, secondHalf).forEach { half ->
            assertEquals(1, SmsParts.toStore(listOf(SmsPart("JX-ICICIT-S", half, firstStamp)), receivedAt, null).size)
        }

        val kept = SmsParts.toStore(
            listOf(SmsPart("JX-ICICIT-S", firstHalf, firstStamp), SmsPart("JX-ICICIT-S", secondHalf, firstStamp)),
            receivedAt = receivedAt,
            subId = null,
        )
        assertTrue(kept.isEmpty())
    }

    @Test
    fun `messages from people and shops are not kept`() {
        val kept = SmsParts.toStore(
            listOf(
                SmsPart("+919000000000", "Sent you Rs 500 for dinner. Check your a/c XX1234.", firstStamp),
                SmsPart("VK-MYSHOP-S", "Your order A1234 has been shipped and will arrive tomorrow.", firstStamp),
                SmsPart("AX-ICICIT-S", alertStart + alertEnd, firstStamp),
            ),
            receivedAt = receivedAt,
            subId = null,
        )
        assertEquals(listOf("AX-ICICIT-S"), kept.map { it.sender })
    }
}
