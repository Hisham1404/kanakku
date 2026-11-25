package io.github.hisham1404.kanakku.work

import androidx.work.Data
import androidx.work.WorkInfo
import androidx.work.workDataOf
import org.junit.Test
import kotlin.test.assertEquals

class FirstScanProgressTest {
    private fun from(done: Boolean = false, state: WorkInfo.State? = null, progress: Data? = null, output: Data? = null) =
        FirstScanProgress.from(firstScanDone = done, state = state, progress = progress, output = output)

    @Test
    fun `a finished first scan reads as done for good, whatever WorkManager remembers`() {
        assertEquals(FirstScanProgress.Done, from(done = true))
        assertEquals(FirstScanProgress.Done, from(done = true, state = WorkInfo.State.SUCCEEDED))
        assertEquals(FirstScanProgress.Done, from(done = true, state = WorkInfo.State.RUNNING))
    }

    @Test
    fun `a first scan that read the inbox but then failed or was stopped says so, so it can be started again`() {
        assertEquals(FirstScanProgress.DoneButStopped, from(done = true, state = WorkInfo.State.FAILED))
        assertEquals(FirstScanProgress.DoneButStopped, from(done = true, state = WorkInfo.State.CANCELLED))
    }

    @Test
    fun `with no work and no finished scan, it has not started`() {
        assertEquals(FirstScanProgress.NotStarted, from())
    }

    @Test
    fun `waiting work reads as reading, with no counts yet`() {
        assertEquals(FirstScanProgress.Reading(0, 0), from(state = WorkInfo.State.ENQUEUED))
        assertEquals(FirstScanProgress.Reading(0, 0), from(state = WorkInfo.State.BLOCKED))
        assertEquals(FirstScanProgress.Reading(0, 0), from(state = WorkInfo.State.RUNNING))
    }

    @Test
    fun `running work passes on its counts`() {
        val progress = workDataOf(CatchUpWorker.KEY_DONE to 400, CatchUpWorker.KEY_TOTAL to 1_250)
        assertEquals(FirstScanProgress.Reading(done = 400, total = 1_250), from(state = WorkInfo.State.RUNNING, progress = progress))
    }

    @Test
    fun `succeeded work is done`() {
        assertEquals(FirstScanProgress.Done, from(state = WorkInfo.State.SUCCEEDED))
    }

    @Test
    fun `failed work says whether the permission was missing, and cancelled work failed too`() {
        val noPermission = workDataOf(CatchUpWorker.KEY_PERMISSION_MISSING to true)
        assertEquals(FirstScanProgress.Failed(permissionMissing = true), from(state = WorkInfo.State.FAILED, output = noPermission))
        assertEquals(FirstScanProgress.Failed(permissionMissing = false), from(state = WorkInfo.State.FAILED))
        assertEquals(FirstScanProgress.Failed(permissionMissing = false), from(state = WorkInfo.State.CANCELLED))
    }
}
