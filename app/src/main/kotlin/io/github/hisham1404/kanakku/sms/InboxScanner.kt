package io.github.hisham1404.kanakku.sms

import io.github.hisham1404.kanakku.data.IncomingSms
import io.github.hisham1404.kanakku.data.RawMessageRepository
import io.github.hisham1404.kanakku.data.SettingsRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/** How far a scan has got: [done] of the [total] bank messages it found in the inbox are stored. */
data class ScanProgress(val done: Int, val total: Int)

/**
 * Reads the phone's SMS inbox and stores the bank and card messages in it: the first full scan
 * when you set the app up, and the catch-up scans that find anything the receiver missed. Storing
 * an SMS that is already stored adds nothing, so scans may overlap freely. Every new row is queued
 * for parsing, by row id only.
 *
 * Only one scan runs at a time: each holds a Mutex, the coroutine version of a lock. The time of
 * the last scan, and whether a full scan has finished, are kept in settings.
 *
 * It has no Android code of its own, so it is tested on the laptop.
 *
 * @param readInbox reads the inbox's bank messages received at or after a time, or all of them
 *   for null, oldest first. In the app this is InboxReader.readBankMessages.
 * @param queueParse queues parsing for the ids of new rows. In the app this is ParseQueue.enqueue.
 * @param now the clock, in epoch milliseconds.
 */
class InboxScanner(
    private val readInbox: suspend (since: Long?) -> List<IncomingSms>,
    private val rawMessages: RawMessageRepository,
    private val settings: SettingsRepository,
    private val queueParse: (List<Long>) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()

    /**
     * The first full scan: every bank message in the inbox. Does nothing when a full scan has
     * already finished. Returns how many messages it stored.
     */
    suspend fun firstScan(onProgress: suspend (ScanProgress) -> Unit = {}): Int = lock.withLock {
        if (isFirstScanDone()) 0 else scan(since = null, onProgress)
    }

    /**
     * A catch-up scan: messages received since the last scan began, reaching [OVERLAP_MS] further
     * back in case the phone's clock changed or a message reached the inbox late. A last scan time
     * in the future (the clock was wrong then) counts as now. Until a full scan has finished, this
     * is a full scan itself, so your history still arrives if setup was interrupted.
     * Returns how many messages it stored.
     */
    suspend fun catchUp(onProgress: suspend (ScanProgress) -> Unit = {}): Int = lock.withLock {
        val lastScannedAt = settings.get(KEY_LAST_SCANNED_AT)?.toLongOrNull()
        val since = lastScannedAt?.let { minOf(it, now()) - OVERLAP_MS }
        scan(since, onProgress)
    }

    /** True once a full scan of the inbox has finished. */
    suspend fun isFirstScanDone(): Boolean = settings.get(KEY_FIRST_SCAN_DONE_AT) != null

    /** Reads the inbox from [since] (everything when null), stores what Kanakku keeps and queues the new rows for parsing. */
    private suspend fun scan(since: Long?, onProgress: suspend (ScanProgress) -> Unit): Int {
        val startedAt = now()
        val messages = readInbox(since)
        onProgress(ScanProgress(done = 0, total = messages.size))
        var done = 0
        var stored = 0
        for (chunk in messages.chunked(SAVE_CHUNK)) {
            val newIds = rawMessages.saveAll(chunk)
            if (newIds.isNotEmpty()) queueParse(newIds)
            stored += newIds.size
            done += chunk.size
            onProgress(ScanProgress(done = done, total = messages.size))
        }
        // The start time, not the end: a message that arrived during the scan is read again next time.
        settings.put(KEY_LAST_SCANNED_AT, startedAt.toString())
        if (since == null) settings.put(KEY_FIRST_SCAN_DONE_AT, now().toString())
        return stored
    }

    companion object {
        /** Setting: when the last finished scan began, in epoch milliseconds. */
        const val KEY_LAST_SCANNED_AT = "inbox.last_scanned_at"

        /** Setting: when the first full scan finished, in epoch milliseconds. Not set until then. */
        const val KEY_FIRST_SCAN_DONE_AT = "inbox.first_scan_done_at"

        /** How far before the last scan a catch-up reads again. Reading a message twice stores it once. */
        val OVERLAP_MS: Long = TimeUnit.DAYS.toMillis(3)

        /** Messages saved per database transaction. */
        const val SAVE_CHUNK = 200
    }
}
