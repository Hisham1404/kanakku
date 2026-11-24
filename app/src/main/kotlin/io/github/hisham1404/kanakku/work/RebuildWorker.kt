package io.github.hisham1404.kanakku.work

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.hisham1404.kanakku.appContainer
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Rebuilds the ledger in the background (decision 3): every SMS transaction is worked out again,
 * in transaction-time order, keeping each row's id and what you set by hand. It answers the
 * rebuild request kept in settings, which is made when an account is added, changed or archived,
 * when your names or UPI IDs change, when a parser update reads a message differently, at the end
 * of every full inbox scan, and (slice 3) after a restore.
 *
 * It takes no input at all, so no message text and not even a row id: it reads everything from
 * the encrypted database through ParseRunner, whose lock keeps it from running beside a parse.
 *
 * While parse work is waiting, it waits too, by asking WorkManager to try again later, so a scan's
 * or a parser update's messages are all in before the rebuild. After [MAX_WAITS] tries it rebuilds
 * anyway. If it is stopped, or the rebuild fails, the request stays in settings and the next
 * catch-up runs the rebuild instead (CatchUpWorker).
 */
class RebuildWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = applicationContext.appContainer
        return try {
            val step = nextStep(
                requested = container.settings.isLedgerRebuildNeeded(),
                parseIdle = container.parseQueue.isIdle(),
                waits = runAttemptCount,
            )
            when (step) {
                Step.NOTHING -> Unit
                Step.WAIT -> return Result.retry()
                Step.REBUILD -> container.parseRunner.rebuildLedgerIfNeeded()
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e // Android stopped the work; the request stays for the next try
        } catch (e: Exception) {
            // The class name only, never the message. The request stays, so the next catch-up rebuilds.
            Log.w(TAG, "Ledger rebuild stopped: ${e.javaClass.simpleName}")
            Result.success()
        }
    }

    /** What the worker does on one try. */
    enum class Step {
        /** No request waits: an earlier rebuild answered it. */
        NOTHING,

        /** Parse work is still waiting: try again later. */
        WAIT,

        /** Rebuild now. */
        REBUILD,
    }

    companion object {
        private const val TAG = "RebuildWorker"

        /** The unique name of the rebuild work. */
        const val UNIQUE_NAME = "ledger-rebuild"

        /** Tries spent waiting for parse work before rebuilding anyway: about 27 minutes, with the linear backoff below. */
        const val MAX_WAITS = 10

        /** The first wait between tries; each later wait is this much longer than the one before. */
        private const val BACKOFF_SECONDS = 30L

        /**
         * What to do on a try: nothing when no rebuild is [requested]; wait while parse work is not
         * idle ([parseIdle]), for up to [MAX_WAITS] tries ([waits] tries so far); otherwise rebuild.
         */
        fun nextStep(requested: Boolean, parseIdle: Boolean, waits: Int): Step = when {
            !requested -> Step.NOTHING
            parseIdle || waits >= MAX_WAITS -> Step.REBUILD
            else -> Step.WAIT
        }

        /**
         * Queues a rebuild. A request that comes while one is waiting or running is added after it
         * (APPEND_OR_REPLACE), so a request made during a rebuild gets one of its own; one that
         * finds its request already answered does nothing.
         */
        fun enqueue(workManager: WorkManager) {
            val request = OneTimeWorkRequestBuilder<RebuildWorker>()
                .setBackoffCriteria(BackoffPolicy.LINEAR, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .build()
            workManager.enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
