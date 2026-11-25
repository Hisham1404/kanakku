package io.github.hisham1404.kanakku.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A change that cannot be saved reaches the screen's state, never a crash (decision 41). */
@OptIn(ExperimentalCoroutinesApi::class)
class SaveFailureTest {
    private val saving = SaveFailure()

    @Test
    fun `a failed save is reported, not thrown, until the screen has said so`() = runTest {
        saving.launchIn(this) { throw IllegalStateException("disk full") }
        advanceUntilIdle()
        assertTrue(saving.failed.value)

        saving.clear()
        assertFalse(saving.failed.value)
    }

    @Test
    fun `a save that works reports nothing`() = runTest {
        var saved = false
        saving.launchIn(this) { saved = true }
        advanceUntilIdle()
        assertTrue(saved)
        assertFalse(saving.failed.value)
    }

    @Test
    fun `a save cancelled with its scope is not a failure`() = runTest {
        val job = saving.launchIn(this) { awaitCancellation() }
        advanceUntilIdle()
        job.cancel()
        advanceUntilIdle()
        assertTrue(job.isCancelled)
        assertFalse(saving.failed.value)
    }
}
