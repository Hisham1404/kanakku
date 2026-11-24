package io.github.hisham1404.kanakku.ui.lock

import android.content.Context
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultCallback
import androidx.biometric.AuthenticationResultLauncher
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.compose.rememberAuthenticationLauncher
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.model.LockMethod

/**
 * Which [LockMethod] this phone has right now, from AndroidX Biometric's BiometricManager. A
 * fingerprint counts only when one is enrolled; otherwise the screen lock, if one is set.
 */
fun lockMethodOf(context: Context): LockMethod {
    val manager = BiometricManager.from(context)
    return when {
        manager.canAuthenticate(Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS ->
            LockMethod.Fingerprint
        manager.canAuthenticate(Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS ->
            LockMethod.ScreenLock
        else -> LockMethod.Unavailable
    }
}

/**
 * The phone's [LockMethod], checked again each time the screen comes back, because you may have
 * set a screen lock or a fingerprint in the phone's settings meanwhile.
 */
@Composable
fun rememberLockMethod(): LockMethod {
    // .current reads the Android context this screen runs in (a CompositionLocal, like React context).
    val context = LocalContext.current
    // remember keeps the method across redraws; mutableStateOf redraws the screen when it changes.
    var method by remember { mutableStateOf(lockMethodOf(context)) }
    // LifecycleEventEffect runs the block each time the screen gets this lifecycle event; here,
    // each time it resumes.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { method = lockMethodOf(context) }
    return method
}

/**
 * The phone's own unlock prompt: the fingerprint sheet, or the screen lock. Make one with
 * [rememberUnlockPrompt], which also says how it went.
 */
class UnlockPrompt internal constructor(
    private val launcher: AuthenticationResultLauncher,
    private val title: String,
    private val showing: MutableState<Boolean>,
) {
    /** True while the prompt is on screen. A second tap meanwhile opens nothing. */
    val isShowing: Boolean get() = showing.value

    /**
     * Asks with [method]: the fingerprint with the screen lock as its fallback, or the screen
     * lock alone. With no screen lock there is nothing to ask with, so it does nothing.
     */
    fun ask(method: LockMethod) {
        if (showing.value) return
        val request = when (method) {
            LockMethod.Fingerprint -> AuthenticationRequest.biometricRequest(
                title,
                AuthenticationRequest.Biometric.Fallback.DeviceCredential,
            ) {
                // Open as soon as the finger matches, with no extra Confirm tap.
                setIsConfirmationRequired(false)
            }
            LockMethod.ScreenLock -> AuthenticationRequest.credentialRequest(title) {}
            LockMethod.Unavailable -> return
        }
        showing.value = true
        try {
            launcher.launch(request)
        } catch (notReady: IllegalStateException) {
            // The prompt is not ready in the first moment a screen is shown. Nothing opened,
            // so the next tap can try again.
            showing.value = false
        }
    }
}

/**
 * Makes an [UnlockPrompt] with AndroidX Biometric's Compose launcher. [onResult] gets true when
 * the fingerprint or screen lock passed, and false for anything else: cancelled, too many tries,
 * no screen lock. Failures are not told apart, because each one leaves things as they were.
 */
@Composable
fun rememberUnlockPrompt(onResult: (passed: Boolean) -> Unit): UnlockPrompt {
    val title = stringResource(R.string.lock_prompt_title)
    val showing = remember { mutableStateOf(false) }
    // The answer comes later, so it must reach the newest onResult, not the one from the first
    // draw. rememberUpdatedState keeps that newest value.
    val currentOnResult by rememberUpdatedState(onResult)
    val callback = remember {
        object : AuthenticationResultCallback {
            override fun onAuthResult(result: AuthenticationResult) {
                showing.value = false
                currentOnResult(result is AuthenticationResult.Success)
            }
        }
    }
    val launcher = rememberAuthenticationLauncher(callback)
    return remember(launcher, title) { UnlockPrompt(launcher, title, showing) }
}
