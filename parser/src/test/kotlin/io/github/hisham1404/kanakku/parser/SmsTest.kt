package io.github.hisham1404.kanakku.parser

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class SmsTest {
    @Test
    fun `squeezes no-break spaces and line breaks to one plain space, as the phone does`() {
        // \u00A0 is a no-break space, and \u202F the narrow no-break space some phones put
        // before "PM". The laptop's \s leaves both alone, so Sms.text spells out every space.
        val sms = Sms("VM-SBIUPI-S", " Rs\u00A0250.00\n debited at 9:41\u202FPM ", Instant.EPOCH)
        assertEquals("Rs 250.00 debited at 9:41 PM", sms.text)
    }

    @Test
    fun `drops invisible format characters before squeezing the spaces`() {
        // A zero-width space (\u200B), a soft hyphen (\u00AD), a word joiner (\u2060) and a
        // zero-width no-break space (\uFEFF) show nothing, but each would split a word or a number
        // such as "2,0\u200B00.00" in two. Dropped first, they leave "a  b c", which the squeeze
        // then turns into "a b c".
        val sms = Sms("VM-SBIBNK-S", "a \u200B b\u00AD\u2060\uFEFF c", Instant.EPOCH)
        assertEquals("a b c", sms.text)
    }
}
