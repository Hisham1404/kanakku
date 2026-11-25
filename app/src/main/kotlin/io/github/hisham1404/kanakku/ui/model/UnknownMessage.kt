package io.github.hisham1404.kanakku.ui.model

import java.time.LocalDateTime

/**
 * A bank SMS that no template could read: the unknown queue (CLAUDE.md rule 5, lose nothing).
 * It is kept, and nothing in it is counted, until a template learns to read it or you say it
 * is not money.
 *
 * @property sender the SMS sender ID: "AX-ICICIT".
 * @property body the message as it came, with account digits already masked by the bank.
 * @property kept true once you tapped "Keep": it stays for a future template and stops asking.
 */
data class UnknownMessage(
    val id: Long,
    val sender: String,
    val receivedAt: LocalDateTime,
    val body: String,
    val kept: Boolean = false,
) {
    // Like RawMessageEntity, it prints no sender or body, so a stray log line cannot leak the SMS.
    override fun toString() = "UnknownMessage(id=$id, kept=$kept)"
}
