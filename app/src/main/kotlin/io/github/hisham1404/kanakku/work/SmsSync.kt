package io.github.hisham1404.kanakku.work

import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.hisham1404.kanakku.data.SettingsRepository
import io.github.hisham1404.kanakku.sms.InboxScanner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.concurrent.TimeUnit

/** How the first full scan of the inbox is going, for onboarding. */
sealed interface FirstScanProgress {
    /** Not started yet. */
    data object NotStarted : FirstScanProgress

    /**
     * Reading your messages. [done] of the [total] rows in the inbox, from every sender, have been
     * read and saved so far; both are 0 until the first page has been read.
     */
    data class Reading(val done: Int, val total: Int) : FirstScanProgress

    /** Every message the store gate keeps is stored and queued for parsing; the ledger fills in over the next moments. */
    data object Done : FirstScanProgress

    /**
     * The whole inbox was read, but the work then failed or was stopped, as when making the
     * accounts it found yours could not be saved (CatchUpWorker). Start it again to retry: the
     * read is not repeated.
     */
    data object DoneButStopped : FirstScanProgress

    /** It stopped. [permissionMissing] is true when Kanakku may not read SMS. Start it again to retry. */
    data class Failed(val permissionMissing: Boolean) : FirstScanProgress

    companion object {
        /**
         * The progress, from whether a full scan ever finished (kept in settings) and the state of
         * the first scan's work. WorkManager forgets finished work after a day, so the setting is
         * what keeps [Done] true for good. A read that finished in work that then failed or was
         * stopped is [DoneButStopped], so onboarding can offer to start it again.
         */
        fun from(firstScanDone: Boolean, state: WorkInfo.State?, progress: Data?, output: Data?): FirstScanProgress {
            if (firstScanDone) {
                return if (state == WorkInfo.State.FAILED || state == WorkInfo.State.CANCELLED) DoneButStopped else Done
            }
            return when (state) {
                null -> NotStarted
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> Reading(done = 0, total = 0)
                WorkInfo.State.RUNNING -> Reading(
                    done = progress?.getInt(CatchUpWorker.KEY_DONE, 0) ?: 0,
                    total = progress?.getInt(CatchUpWorker.KEY_TOTAL, 0) ?: 0,
                )
                // The worker saves the setting before it succeeds, so this only beats the setting by a moment.
                WorkInfo.State.SUCCEEDED -> Done
                WorkInfo.State.FAILED -> Failed(
                    permissionMissing = output?.getBoolean(CatchUpWorker.KEY_PERMISSION_MISSING, false) ?: false,
                )
                WorkInfo.State.CANCELLED -> Failed(permissionMissing = false)
            }
        }
    }
}

/**
 * Keeps Kanakku's stored SMS in step with the phone's inbox by scheduling CatchUpWorker: the first
 * full scan, which onboarding starts and watches, a catch-up every 6 hours, one when you open the
 * app, and one soon after the receiver could not store a new SMS.
 *
 * Scheduling only talks to WorkManager. The settings, and with them the encrypted database, are
 * opened only when [firstScanProgress] is watched: the app calls the schedule functions while it
 * starts, on the main thread, where unwrapping the database key would slow it down.
 *
 * @param lazySettings the settings, given as a Kotlin Lazy: a box whose value is made on first use.
 */
class SmsSync(
    private val workManager: WorkManager,
    lazySettings: Lazy<SettingsRepository>,
) {
    // `by` reads the property from the Lazy box, so the settings are made the first time this is used.
    private val settings: SettingsRepository by lazySettings

    /**
     * Starts the first full scan of the inbox. While it is waiting or running, calling this again
     * changes nothing; after it finished or failed, it starts a new one. Watch it with [firstScanProgress].
     */
    fun startFirstScan() {
        val request = OneTimeWorkRequestBuilder<CatchUpWorker>()
            .setInputData(workDataOf(CatchUpWorker.KEY_FIRST_SCAN to true))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        workManager.enqueueUniqueWork(FIRST_SCAN, ExistingWorkPolicy.KEEP, request)
    }

    /**
     * How the first full scan is going, as it changes. Once the inbox has been read, it reads
     * [FirstScanProgress.Done] for good, or [FirstScanProgress.DoneButStopped] while the work that
     * read it last failed or was stopped.
     */
    fun firstScanProgress(): Flow<FirstScanProgress> =
        combine(
            settings.observe(InboxScanner.KEY_FIRST_SCAN_DONE_AT),
            workManager.getWorkInfosForUniqueWorkFlow(FIRST_SCAN),
        ) { doneAt, infos ->
            val info = infos.firstOrNull()
            FirstScanProgress.from(
                firstScanDone = doneAt != null,
                state = info?.state,
                progress = info?.progress,
                output = info?.outputData,
            )
        }.distinctUntilChanged()

    /**
     * Schedules a catch-up every 6 hours. Safe to call each time the app starts: an existing
     * schedule keeps its timing and only takes on changes to the request.
     */
    fun schedulePeriodicCatchUp() {
        val request = PeriodicWorkRequestBuilder<CatchUpWorker>(CATCH_UP_EVERY_HOURS, TimeUnit.HOURS).build()
        workManager.enqueueUniquePeriodicWork(PERIODIC_CATCH_UP, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** A catch-up now, for when you open the app. Does nothing while one is waiting or running. */
    fun catchUp() {
        workManager.enqueueUniqueWork(CATCH_UP, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<CatchUpWorker>().build())
    }

    /**
     * A catch-up shortly, after the receiver could not store a new SMS. It waits a little so the
     * phone's SMS app has saved the message to the inbox, and runs after any scan already under
     * way, which may have started before the message got there.
     */
    fun catchUpSoon() {
        val request = OneTimeWorkRequestBuilder<CatchUpWorker>()
            .setInitialDelay(CATCH_UP_SOON_DELAY_SECONDS, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(CATCH_UP, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    private companion object {
        const val FIRST_SCAN = "inbox-first-scan"
        const val CATCH_UP = "inbox-catch-up"
        const val PERIODIC_CATCH_UP = "inbox-catch-up-periodic"
        const val CATCH_UP_EVERY_HOURS = 6L
        const val CATCH_UP_SOON_DELAY_SECONDS = 30L
    }
}
