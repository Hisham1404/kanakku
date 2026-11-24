package io.github.hisham1404.kanakku.work

import io.github.hisham1404.kanakku.work.RebuildWorker.Step
import org.junit.Test
import kotlin.test.assertEquals

/**
 * What the rebuild worker does on each try. The worker itself only reads these three inputs from
 * the app and acts on the step, so the choice is tested here, without Android.
 */
class RebuildWorkerTest {

    @Test
    fun `with no request waiting, a try does nothing, whatever the parse queue holds`() {
        assertEquals(Step.NOTHING, RebuildWorker.nextStep(requested = false, parseIdle = true, waits = 0))
        assertEquals(Step.NOTHING, RebuildWorker.nextStep(requested = false, parseIdle = false, waits = 3))
    }

    @Test
    fun `a request is answered at once when no parse work is waiting`() {
        assertEquals(Step.REBUILD, RebuildWorker.nextStep(requested = true, parseIdle = true, waits = 0))
        assertEquals(Step.REBUILD, RebuildWorker.nextStep(requested = true, parseIdle = true, waits = 4))
    }

    @Test
    fun `while parse work is waiting, a request waits, but only for so many tries`() {
        (0 until RebuildWorker.MAX_WAITS).forEach { waits ->
            assertEquals(Step.WAIT, RebuildWorker.nextStep(requested = true, parseIdle = false, waits = waits), "try $waits")
        }
        assertEquals(Step.REBUILD, RebuildWorker.nextStep(requested = true, parseIdle = false, waits = RebuildWorker.MAX_WAITS))
    }
}
