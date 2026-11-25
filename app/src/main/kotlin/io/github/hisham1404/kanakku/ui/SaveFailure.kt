package io.github.hisham1404.kanakku.ui

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Whether a change a screen asked for could not be saved (decision 41). A ViewModel runs each
 * change through [launchIn]; a failure turns [failed] true instead of crashing the app, and the
 * screen shows a short message, keeps what you typed, and calls [clear].
 */
class SaveFailure {
    private val failedFlow = MutableStateFlow(false)

    /** True after a change failed to save, until the screen has said so. */
    val failed: StateFlow<Boolean> = failedFlow.asStateFlow()

    /** The screen has shown the message. */
    fun clear() {
        failedFlow.value = false
    }

    /**
     * Runs [save] in [scope], the app's scope, so leaving the screen does not cut it short. A
     * failure is logged by its class name only (its message could quote an SMS) and reported in
     * [failed]; a cancellation is passed on, as coroutines expect.
     */
    fun launchIn(scope: CoroutineScope, save: suspend () -> Unit): Job = scope.launch {
        try {
            save()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "A change was not saved: ${e.javaClass.simpleName}")
            failedFlow.value = true
        }
    }

    private companion object {
        const val TAG = "SaveFailure"
    }
}
