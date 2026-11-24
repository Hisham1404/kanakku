package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.ParseRecord
import io.github.hisham1404.kanakku.data.db.ParseStatus

/**
 * Has stored messages read again after a parser update (PRD, "Getting the data in": give each
 * parser a version, and re-run old messages when a template improves).
 *
 * Every template set has a version, and each parsed message records the set and the version that
 * read it. A message read by another version of its set, or by a set that no longer exists, is
 * queued again, at every check until the current version has read it. Messages no template
 * recognised (the unknown queue and bank adverts) record no version, so they are queued once each
 * time the versions change: a new template may read them now.
 *
 * Reading a message again keeps its ledger row and your edits (ParseDao.saveResult), and a message
 * the parser reads as before is left as it is (ParseDecision.Unchanged).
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
        val versionsChanged = settings.get(KEY_PARSER_VERSIONS) != current
        val ids = rawMessages.parseRecords().filter { needsReread(it, versions, versionsChanged) }.map { it.id }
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
         * [record] differently. [versionsChanged] says whether any version changed since the last check.
         */
        fun needsReread(record: ParseRecord, versions: Map<String, Int>, versionsChanged: Boolean): Boolean = when {
            // Waiting for its first parse anyway.
            record.parseStatus == ParseStatus.PENDING -> false
            // No template recognised it, so it records no version.
            record.parserSet == null -> versionsChanged
            // Read by another version of its set, or by a set that no longer exists.
            else -> versions[record.parserSet] != record.parserVersion
        }

        /** The versions as text such as "icici-bank=2,sbi=3", sorted by set, so the same versions always give the same text. */
        fun versionsText(versions: Map<String, Int>): String =
            versions.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${it.value}" }
    }
}
