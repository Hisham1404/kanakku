package io.github.hisham1404.kanakku.parser

import java.time.Instant
import java.time.ZoneId

/**
 * One SMS as the phone delivered it.
 *
 * [sender] is the sender ID the phone shows, for example "JX-ICICIT-S" or, in older
 * messages, "VMSBIUPI". [receivedAt] is when the phone received it.
 */
data class Sms(
    val sender: String,
    val body: String,
    val receivedAt: Instant,
) {
    /**
     * The body as the templates read it: every [INVISIBLE] character dropped, then every run of
     * [WHITE_SPACE] squeezed to one plain space, and trimmed. [body] keeps the message exactly as
     * it arrived.
     */
    val text: String = body.replace(INVISIBLE, "").replace(WHITE_SPACE, " ").trim()
}

/**
 * Runs of invisible format characters (\p{Cf}), such as the zero-width space U+200B, the
 * left-to-right mark U+200E, the soft hyphen U+00AD, the word joiner U+2060 and the zero-width
 * no-break space U+FEFF. They show nothing, but one can split a word or a number in two: with a
 * zero-width space after "2,0", "Rs 2,000.00" would read as Rs 20. On the phone, \b also reads
 * differently next to one (see parserRegex).
 *
 * Dropping them has two costs. \p{Cf} also takes the zero-width joiners U+200C and U+200D that
 * Malayalam and other Indian scripts use inside words, so a name written in such a script loses
 * them in [Sms.text]. And two numbers kept apart only by an invisible character run together.
 * Checked on the real inbox in November 2026: no bank message carried one.
 */
internal val INVISIBLE = parserRegex("""\p{Cf}+""")

/**
 * Runs of white space: tabs, line breaks (\n, \u000B, \f, \r, \u0085) and every Unicode space
 * (\p{Z}), such as the no-break space U+00A0, or the narrow no-break space U+202F that some
 * systems put before "AM".
 *
 * The class is spelled out because \s is not the same everywhere: on the laptop's JVM it is
 * ASCII only, while on the phone it also takes Unicode spaces (see parserRegex). Spelled out,
 * both squeeze the same characters, and after the squeeze every \s and \S in the templates
 * reads the same on both.
 */
internal val WHITE_SPACE = parserRegex("""[\t\n\u000B\f\r\u0085\p{Z}]+""")

/** Indian Standard Time. Banks write dates in IST, and the ledger groups days in IST. */
val IST: ZoneId = ZoneId.of("Asia/Kolkata")
