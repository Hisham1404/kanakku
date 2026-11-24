package io.github.hisham1404.kanakku.sms

import io.github.hisham1404.kanakku.data.IncomingSms
import io.github.hisham1404.kanakku.data.RawMessageGate
import io.github.hisham1404.kanakku.data.RawMessageRepository
import io.github.hisham1404.kanakku.data.SettingsRepository
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.ledger.LedgerPipeline
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.util.concurrent.TimeUnit

/** How far a scan has got: [done] of the [total] rows in the inbox it reads have been read and saved. */
data class ScanProgress(val done: Int, val total: Int)

/**
 * One page of the inbox, as a scan reads it: the [messages] Kanakku may keep from the next rows,
 * and how far the read has got. [read] of the [total] rows have been read, this page's included.
 * Rows from senders Kanakku never keeps count in [read] but give no message.
 */
data class InboxPage(val messages: List<IncomingSms>, val read: Int, val total: Int)

/**
 * Reads the phone's SMS inbox and stores the messages the store gate keeps (RawMessageGate): the
 * first full scan when you set the app up, and the catch-up scans that find anything the receiver
 * missed. It reads and saves a page at a time, so a big inbox is never held in memory at once.
 * Storing an SMS that is already stored adds nothing, so scans may overlap freely. Every new row
 * is queued for parsing, by row id only.
 *
 * Only one scan runs at a time: each holds a Mutex, the coroutine version of a lock. The time of
 * the last scan, whether a full scan has finished, and the version of the gate the last full scan
 * read under are kept in settings. So is the history cut-off, set once when the first full scan
 * starts: rows dated before the first day of the previous month come in as history, not to the
 * review inbox (decision 8). A scan that stops part way records none of these, so it is not taken
 * as finished.
 *
 * It has no Android code of its own, so it is tested on the laptop.
 *
 * @param readInbox reads the inbox's messages received at or after a time, or all of them for
 *   null, oldest first, and hands them over a page of the given number of rows at a time. In the
 *   app this is InboxReader.readPages.
 * @param queueParse queues parsing for the ids of new rows. In the app this is ParseQueue.enqueue.
 * @param now the clock, in epoch milliseconds.
 */
class InboxScanner(
    private val readInbox: suspend (since: Long?, pageSize: Int, onPage: suspend (InboxPage) -> Unit) -> Unit,
    private val rawMessages: RawMessageRepository,
    private val settings: SettingsRepository,
    private val queueParse: (List<Long>) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()

    /**
     * The first full scan: every message in the inbox. Does nothing when a full scan has already
     * finished. Returns how many messages it stored.
     */
    suspend fun firstScan(onProgress: suspend (ScanProgress) -> Unit = {}): Int = lock.withLock {
        if (isFirstScanDone()) 0 else scan(since = null, onProgress)
    }

    /**
     * A catch-up scan: messages received since the last scan began, reaching [OVERLAP_MS] further
     * back in case the phone's clock changed or a message reached the inbox late. A last scan time
     * in the future (the clock was wrong then) counts as now.
     *
     * It is a full scan itself until a full scan has finished under the store gate as it is now:
     * so your history still arrives if setup was interrupted, and after an update that lets the
     * gate keep more (a new [RawMessageGate.VERSION]), the whole inbox is read once more for the
     * messages it now keeps. Returns how many messages it stored.
     */
    suspend fun catchUp(onProgress: suspend (ScanProgress) -> Unit = {}): Int = lock.withLock {
        val lastScannedAt = settings.get(KEY_LAST_SCANNED_AT)?.toLongOrNull()
        val since = if (lastScannedAt != null && isFullScanCurrent()) minOf(lastScannedAt, now()) - OVERLAP_MS else null
        scan(since, onProgress)
    }

    /** True once a full scan of the inbox has finished. */
    suspend fun isFirstScanDone(): Boolean = settings.get(KEY_FIRST_SCAN_DONE_AT) != null

    /** True when the last finished full scan read under the store gate's current version, or a later one. */
    private suspend fun isFullScanCurrent(): Boolean =
        (settings.get(KEY_GATE_VERSION)?.toIntOrNull() ?: 0) >= RawMessageGate.VERSION

    /** Reads the inbox from [since] (everything when null), stores what Kanakku keeps and queues the new rows for parsing. */
    private suspend fun scan(since: Long?, onProgress: suspend (ScanProgress) -> Unit): Int {
        val startedAt = now()
        val fullScan = since == null
        // Before any message is queued, so every one is parsed knowing the cut-off.
        if (fullScan) {
            val today = Instant.ofEpochMilli(startedAt).atZone(IST).toLocalDate()
            settings.setHistoryStartIfUnset(LedgerPipeline.historyStart(today))
        }
        var stored = 0
        var firstPage = true
        readInbox(since, SAVE_CHUNK) { page ->
            // The first page brings the inbox's size, so the count shows while it is saved.
            if (firstPage) {
                onProgress(ScanProgress(done = 0, total = page.total))
                firstPage = false
            }
            // One database transaction per page.
            val newIds = rawMessages.saveAll(page.messages)
            if (newIds.isNotEmpty()) queueParse(newIds)
            stored += newIds.size
            onProgress(ScanProgress(done = page.read, total = page.total))
        }
        // Only now, with the whole inbox read. The start time, not the end: a message that arrived
        // during the scan is read again next time.
        settings.put(KEY_LAST_SCANNED_AT, startedAt.toString())
        if (fullScan) finishFullScan()
        return stored
    }

    /**
     * Records that a full scan read the whole inbox under the gate as it is now, together with a
     * request for a ledger rebuild, which runs once the stored messages are parsed (decision 3): a
     * message found late, such as one an older gate left out, may be the other side of a row
     * already in the ledger, or repeat one. It asks even when this scan stored nothing, since an
     * earlier try that stopped part way may have stored those messages. The record and the request
     * are saved in one database transaction, so a finished scan never goes without its rebuild.
     */
    private suspend fun finishFullScan() {
        // Read before the transaction: the first full scan's time stays when a later one reads the inbox again.
        val firstScanDone = isFirstScanDone()
        settings.saveWithRebuild {
            settings.put(KEY_GATE_VERSION, RawMessageGate.VERSION.toString())
            if (!firstScanDone) settings.put(KEY_FIRST_SCAN_DONE_AT, now().toString())
        }
    }

    companion object {
        /** Setting: when the last finished scan began, in epoch milliseconds. */
        const val KEY_LAST_SCANNED_AT = "inbox.last_scanned_at"

        /** Setting: when the first full scan finished, in epoch milliseconds. Not set until then. */
        const val KEY_FIRST_SCAN_DONE_AT = "inbox.first_scan_done_at"

        /** Setting: the store gate's version ([RawMessageGate.VERSION]) when the last full scan finished. */
        const val KEY_GATE_VERSION = "inbox.gate_version"

        /** How far before the last scan a catch-up reads again. Reading a message twice stores it once. */
        val OVERLAP_MS: Long = TimeUnit.DAYS.toMillis(3)

        /** Inbox rows read and saved per page, one database transaction each. */
        const val SAVE_CHUNK = 200
    }
}
