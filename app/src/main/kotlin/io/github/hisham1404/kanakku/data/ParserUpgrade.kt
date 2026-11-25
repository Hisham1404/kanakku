package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.ParseRecord
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.parser.OtpDetector

/**
 * Has stored messages read again after a parser update (PRD, "Getting the data in": give each
 * parser a version, and re-run old messages when a template improves).
 *
 * Every template set has a version, and each parsed message records the set and the version that
 * read it. A message read by another version of its set, or by a set that no longer exists, is
 * queued again, at every check until the current version has read it. Messages no template
 * recognised (the unknown queue and bank adverts) record no version, so they are queued once each
 * time any version changes, the OTP detector's included (its own key in SmsParser.versions()): a
 * new template may read them now. When the OTP detector's version changes, every parsed message is
 * queued once, whichever set read it: the detector runs before every set, and a message it now
 * reads as an OTP is forgotten (CLAUDE.md rule 5).
 *
 * Reading a message again keeps both of its ledger rows, its own and a card side derived from it,
 * with their ids and what you set by hand (decisions 4 and 5): a message that reads as before keeps
 * its rows as they are (LedgerWriter), and one that reads differently has the ledger rebuilt. A
 * message the parser reads exactly as before is left as it is (ParseDecision.Unchanged).
 *
 * It has no Android code of its own, so it is tested on the laptop.
 *
 * @param versions each template set's version, from SmsParser.versions().
 * @param queueParse queues parsing for row ids. In the app this is ParseQueue.enqueue.
 */
class ParserUpgrade(
    private val rawMessages: RawMessageRepository,
    private val settings: SettingsRepository,
    private val versions: Map<String, Int>,
    private val queueParse: (List<Long>) -> Unit,
) {
    /**
     * Queues the stored messages the current parser may read differently, and returns how many.
     * CatchUpWorker calls it while no parse work is waiting, so nothing is queued twice.
     */
    suspend fun queueRereads(): Int {
        val current = versionsText(versions)
        val last = settings.get(KEY_PARSER_VERSIONS)
        val versionsChanged = last != current
        // At the first check no versions are saved yet: the messages were read by this app's own parser.
        val otpDetectorChanged = last != null && versionIn(last, OtpDetector.VERSION_KEY) != versions[OtpDetector.VERSION_KEY]
        val ids = rawMessages.parseRecords().filter { needsReread(it, versions, versionsChanged, otpDetectorChanged) }.map { it.id }
        if (ids.isNotEmpty()) queueParse(ids)
        // Saved after queueing: if the app stops in between, the next check queues them again, which is harmless.
        if (versionsChanged) settings.put(KEY_PARSER_VERSIONS, current)
        return ids.size
    }

    companion object {
        /** Setting: the template set versions at the last check, as [versionsText] writes them. */
        const val KEY_PARSER_VERSIONS = "parser.versions"

        /**
         * True when a parser with these template set [versions] may read the message behind
         * [record] differently. [versionsChanged] says whether any version changed since the last
         * check, and [otpDetectorChanged] whether the OTP detector's did.
         */
        fun needsReread(
            record: ParseRecord,
            versions: Map<String, Int>,
            versionsChanged: Boolean,
            otpDetectorChanged: Boolean = false,
        ): Boolean = when {
            // Waiting for its first parse anyway.
            record.parseStatus == ParseStatus.PENDING -> false
            // The detector runs before every set, so a new one may read any message as an OTP now.
            otpDetectorChanged -> true
            // You said it holds no money: only the OTP detector, above, may read it again.
            record.parseStatus == ParseStatus.NOT_MONEY -> false
            // No template recognised it, so it records no version.
            record.parserSet == null -> versionsChanged
            // Read by another version of its set, or by a set that no longer exists.
            else -> versions[record.parserSet] != record.parserVersion
        }

        /** The version that [text], as [versionsText] writes it, gives [key], or null when it gives none. */
        fun versionIn(text: String, key: String): Int? =
            text.split(",").map { it.split("=") }.firstOrNull { it.size == 2 && it[0] == key }?.get(1)?.toIntOrNull()

        /** The versions as text such as "icici-bank=2,sbi=3", sorted by set, so the same versions always give the same text. */
        fun versionsText(versions: Map<String, Int>): String =
            versions.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${it.value}" }
    }
}
