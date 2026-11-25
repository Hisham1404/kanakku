package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.ui.format.dayLabel
import io.github.hisham1404.kanakku.ui.format.timeOfDay
import java.time.LocalDate

/**
 * One block on the "Couldn’t read" screen (the Unknown board).
 *
 * @property whenText "Today, 7:58 am" for today's messages; "Yesterday" or "Sat, 21 Nov" for
 * older ones.
 * @property kept true once you tapped "Keep": the block shows that instead of its two buttons.
 */
data class UnknownMessageRow(
    val id: Long,
    val sender: String,
    val whenText: String,
    val body: String,
    val kept: Boolean,
) {
    // Like RawMessageEntity, it prints no sender or body, so a stray log line cannot leak the SMS.
    override fun toString() = "UnknownMessageRow(id=$id, kept=$kept)"
}

/** Builds the "Couldn’t read" rows from the unknown queue, newest first. */
fun buildUnknownMessageRows(messages: List<UnknownMessage>, today: LocalDate): List<UnknownMessageRow> =
    messages
        .sortedByDescending { it.receivedAt }
        .map { message ->
            val date = message.receivedAt.toLocalDate()
            val day = dayLabel(date, today)
            UnknownMessageRow(
                id = message.id,
                sender = message.sender,
                whenText = if (date == today) "$day, ${timeOfDay(message.receivedAt.toLocalTime())}" else day,
                body = message.body,
                kept = message.kept,
            )
        }
