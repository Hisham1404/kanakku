package io.github.hisham1404.kanakku.sms

import io.github.hisham1404.kanakku.data.IncomingSms
import io.github.hisham1404.kanakku.data.RawMessageGate
import io.github.hisham1404.kanakku.data.db.MessageSource

/**
 * One part of an SMS as it arrived. A long SMS travels in several parts (on Android, one
 * SmsMessage each), which must be joined before Kanakku reads it.
 *
 * @property sender the sender ID, or null when the part carried none.
 * @property body the part's text, or null when it had none.
 * @property sentAt the SMS centre's timestamp on this part (SmsMessage.getTimestampMillis()), in
 *   epoch milliseconds.
 */
data class SmsPart(val sender: String?, val body: String?, val sentAt: Long) {
    // A data class prints every property in toString(). This one prints no sender or text.
    override fun toString() = "SmsPart(sentAt=$sentAt)"
}

/** Joins the parts of new SMS into whole messages, and picks the ones Kanakku keeps. No Android code, so it is tested on the laptop. */
object SmsParts {
    /**
     * Joins [parts] into one message per sender, in the order the senders first appear. Each
     * sender's parts are joined in the order they arrived, with nothing between them, which is how
     * the phone's SMS app stores a long message, so the copy caught live and the copy an inbox
     * scan finds are the same text and are stored once.
     *
     * A part with no sender is dropped. Each message takes its first part's [SmsPart.sentAt], the
     * stamp the inbox keeps as date_sent; zero or less means unknown and becomes null.
     */
    fun join(parts: List<SmsPart>, receivedAt: Long, subId: Int?): List<IncomingSms> {
        // A LinkedHashMap keeps its keys in the order they were first added.
        val partsBySender = LinkedHashMap<String, MutableList<SmsPart>>()
        for (part in parts) {
            val sender = part.sender?.trim()
            if (sender.isNullOrEmpty()) continue
            partsBySender.getOrPut(sender) { mutableListOf() }.add(part)
        }
        return partsBySender.map { (sender, senderParts) ->
            IncomingSms(
                sender = sender,
                body = senderParts.joinToString(separator = "") { it.body.orEmpty() },
                receivedAt = receivedAt,
                sentAt = senderParts.first().sentAt.takeIf { it > 0 },
                subId = subId,
                source = MessageSource.LIVE,
            )
        }
    }

    /**
     * The joined messages Kanakku stores: from one of its bank or card senders, and not an OTP
     * (CLAUDE.md rule 5). The OTP check reads the whole joined text, so a code split across two
     * parts is still found.
     */
    fun toStore(parts: List<SmsPart>, receivedAt: Long, subId: Int?): List<IncomingSms> =
        join(parts, receivedAt, subId).filter { RawMessageGate.shouldStore(it.sender, it.body) }
}
