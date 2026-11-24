package io.github.hisham1404.kanakku.work

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.hisham1404.kanakku.appContainer
import kotlinx.coroutines.CancellationException

/**
 * Parses stored SMS in the background. Its input is a list of raw_messages row ids and nothing
 * else; it reads each message from the encrypted database and hands it to ParseRunner, which saves
 * the status, the ledger row and the card statement.
 *
 * A CoroutineWorker is WorkManager's worker for Kotlin: WorkManager calls the suspend function
 * doWork in the background, and the Result it returns says whether the work is done or should be
 * tried again later.
 */
class ParseWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val rowIds = inputData.getLongArray(KEY_ROW_IDS)?.toList().orEmpty()
        if (rowIds.isEmpty()) return Result.success()
        return try {
            val failed = applicationContext.appContainer.parseRunner.parse(rowIds)
            // Rows that failed stay as they were, and a later catch-up queues them again; at its third
            // failure, a row waiting for its first parse goes to the unknown queue (ParseRunner).
            // Only when every row failed is something wider wrong, such as the database, so then
            // try again later.
            if (failed < rowIds.size) Result.success() else retryOrGiveUp()
        } catch (e: CancellationException) {
            throw e // Android stopped the work; WorkManager runs it again later
        } catch (e: Exception) {
            // The class name only, never the message, which could quote the SMS.
            Log.w(TAG, "Parsing stopped: ${e.javaClass.simpleName}")
            retryOrGiveUp()
        }
    }

    private fun retryOrGiveUp(): Result = if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()

    companion object {
        private const val TAG = "ParseWorker"

        /** The input key for the row ids, a LongArray. */
        const val KEY_ROW_IDS = "row_ids"

        /** Tries after the first one, with WorkManager's growing wait between them. */
        private const val MAX_ATTEMPTS = 3

        /** The input for a worker that parses these rows. */
        fun inputFor(rowIds: List<Long>): Data = workDataOf(KEY_ROW_IDS to rowIds.toLongArray())
    }
}
