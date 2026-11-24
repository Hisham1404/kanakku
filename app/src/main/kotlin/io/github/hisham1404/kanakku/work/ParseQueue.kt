package io.github.hisham1404.kanakku.work

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import kotlinx.coroutines.flow.first

/**
 * Queues the parsing of stored SMS. WorkManager runs queued work in the background, even after
 * the app closes or the phone restarts.
 *
 * Work carries row ids only, never SMS text: WorkManager keeps its queue in its own database,
 * which is not encrypted.
 *
 * A row is never parsed by two workers at once. The receiver's single-row work is unique work
 * named after the row id, so asking again while it waits changes nothing. A scan's batch may still
 * share a row with other queued work, but every ParseWorker runs through the one ParseRunner,
 * whose lock lets one parse run at a time, and parsing a row a second time with the same parser
 * changes nothing.
 */
class ParseQueue(private val workManager: WorkManager) {
    /**
     * Queues the parse of one message the receiver just stored. Expedited: Android runs it at once
     * when it can, and as ordinary work when the app has used up its allowance for urgent work.
     */
    fun enqueueNew(rowId: Long) {
        val request = OneTimeWorkRequestBuilder<ParseWorker>()
            .setInputData(ParseWorker.inputFor(listOf(rowId)))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(TAG)
            .build()
        workManager.enqueueUniqueWork(uniqueNameFor(rowId), ExistingWorkPolicy.KEEP, request)
    }

    /** Queues the parse of many messages, [BATCH_SIZE] row ids per worker. */
    fun enqueue(rowIds: Collection<Long>) {
        val requests = rowIds.distinct().sorted().chunked(BATCH_SIZE).map { batch ->
            OneTimeWorkRequestBuilder<ParseWorker>()
                .setInputData(ParseWorker.inputFor(batch))
                .addTag(TAG)
                .build()
        }
        if (requests.isNotEmpty()) workManager.enqueue(requests)
    }

    /** True when no parse work is waiting or running. */
    suspend fun isIdle(): Boolean = workManager.getWorkInfosByTagFlow(TAG).first().all { it.state.isFinished }

    companion object {
        /** The tag on every parse request, used by [isIdle]. */
        const val TAG = "parse"

        /** Row ids per worker. 100 ids take under 1 KB, far below WorkManager's 10 KB limit for input. */
        const val BATCH_SIZE = 100

        /** The unique work name for one row's parse. */
        fun uniqueNameFor(rowId: Long): String = "parse-row-$rowId"
    }
}
