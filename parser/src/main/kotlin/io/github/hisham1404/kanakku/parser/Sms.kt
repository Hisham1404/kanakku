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
    /** The body with runs of spaces and line breaks squeezed to single spaces. Templates match this. */
    val text: String = body.replace(' ', ' ').replace(Regex("\\s+"), " ").trim()
}

/** Indian Standard Time. Banks write dates in IST, and the ledger groups days in IST. */
val IST: ZoneId = ZoneId.of("Asia/Kolkata")
