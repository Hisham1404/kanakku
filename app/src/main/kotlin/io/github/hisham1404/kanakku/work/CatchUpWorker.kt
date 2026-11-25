package io.github.hisham1404.kanakku.work

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.hisham1404.kanakku.AppContainer
import io.github.hisham1404.kanakku.appContainer
import io.github.hisham1404.kanakku.sms.ScanProgress
import io.github.hisham1404.kanakku.sms.SmsPermissions
import kotlinx.coroutines.CancellationException

/**
 * Scans the phone's SMS inbox and stores the messages the store gate keeps. SmsSync schedules it:
 * as the first full scan (input [KEY_FIRST_SCAN] true, which reports its progress), every 6 hours,
 * when you open the app, and soon after the receiver could not store a new SMS. A catch-up reads
 * the whole inbox once more after an update that lets the gate keep more (InboxScanner), which
 * makes the first catch-up after that update the one full scan it needs. A catch-up also queues
 * stored messages that still need the parser, including the ones a parser update may read
 * differently.
 *
 * Without the READ_SMS permission there is nothing to read: a catch-up then succeeds without doing
 * anything, while the first scan fails with [KEY_PERMISSION_MISSING] so onboarding can ask again.
 *
 * A CoroutineWorker is WorkManager's worker for Kotlin; see ParseWorker.
 */
class CatchUpWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val firstScan = inputData.getBoolean(KEY_FIRST_SCAN, false)
        if (!SmsPermissions.canRead(applicationContext)) {
            return if (firstScan) Result.failure(workDataOf(KEY_PERMISSION_MISSING to true)) else Result.success()
        }
        val container = applicationContext.appContainer
        return try {
            if (firstScan) {
                container.inboxScanner.firstScan { progress -> setProgress(progressData(progress)) }
            } else {
                container.inboxScanner.catchUp()
                queueWaitingMessages(container)
            }
            // Once the first full scan is done, the accounts it found become yours, once (decision
            // 26). A catch-up does it too, for a first scan that ended before it could.
            container.foundAccounts.createOnce()
            Result.success()
        } catch (e: CancellationException) {
            throw e // Android stopped the work; WorkManager runs it again later
        } catch (e: Exception) {
            // The class name only, never the message, which could quote an SMS.
            Log.w(TAG, "Inbox scan failed: ${e.javaClass.simpleName}")
            when {
                // The first scan fails at once, so onboarding can show it and offer to try again.
                firstScan -> Result.failure()
                runAttemptCount < MAX_ATTEMPTS -> Result.retry()
                // A catch-up gives up quietly: the next one tries again. A failure would also fail
                // any catch-up queued behind this one.
                else -> Result.success()
            }
        }
    }

    /**
     * Queues stored messages that need the parser, only while no parse work is waiting, so
     * messages that are already queued are not queued twice: messages stored but never parsed, such
     * as one the receiver saved just before Android stopped it, and messages an updated parser may
     * read differently (ParserUpgrade). If parse work is waiting, the next catch-up does this.
     * First it runs a ledger rebuild that still waits, as a safety net for RebuildWorker: one that
     * was stopped or failed leaves its request in settings.
     */
    private suspend fun queueWaitingMessages(container: AppContainer) {
        if (!container.parseQueue.isIdle()) return
        container.parseRunner.rebuildLedgerIfNeeded()
        val stranded = container.rawMessages.pendingIds(limit = STRANDED_LIMIT)
        container.parseQueue.enqueue(stranded)
        container.parserUpgrade.queueRereads()
    }

    companion object {
        private const val TAG = "CatchUpWorker"

        /** Input: true for the first full scan. */
        const val KEY_FIRST_SCAN = "first_scan"

        /** Progress: how many inbox rows have been read and saved so far. */
        const val KEY_DONE = "done"

        /** Progress: how many rows the inbox holds for this scan, from every sender. */
        const val KEY_TOTAL = "total"

        /** Output of a failed first scan: true when Kanakku may not read SMS. */
        const val KEY_PERMISSION_MISSING = "permission_missing"

        /** Tries after the first one, for a catch-up. */
        private const val MAX_ATTEMPTS = 3

        /** Stranded messages queued per catch-up; any more wait for the next one. */
        private const val STRANDED_LIMIT = 500

        private fun progressData(progress: ScanProgress): Data =
            workDataOf(KEY_DONE to progress.done, KEY_TOTAL to progress.total)
    }
}
