package io.github.hisham1404.kanakku.ui.lock

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.components.EmptyState
import io.github.hisham1404.kanakku.ui.components.KanakkuScreen
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.LockPrompt
import io.github.hisham1404.kanakku.ui.components.PinnedActions
import io.github.hisham1404.kanakku.ui.components.Wordmark
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.model.LockMethod
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme

/**
 * The lock as the app shows it. Each time the app locks, it asks once by itself as the screen
 * appears, then waits for a tap. A pass unlocks [appLock]; anything else stays locked.
 *
 * With no screen lock on the phone it cannot ask at all, and it stays locked: it never opens
 * without proof. It says to set a screen lock, and checks again when you come back.
 *
 * @param askNow false while the settings are still being read (decision 15): the lock screen
 * shows, but does not ask until the app knows the lock is on.
 */
@Composable
fun LockRoute(appLock: AppLock, modifier: Modifier = Modifier, askNow: Boolean = true) {
    // .current reads the Android context this screen runs in (a CompositionLocal, like React context).
    val context = LocalContext.current
    val method = rememberLockMethod()
    val prompt = rememberUnlockPrompt { passed -> if (passed) appLock.unlock() }
    // Saved, so turning the phone does not ask a second time. It starts at false each time the
    // app locks, because this screen leaves the screen while the app is unlocked.
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    // LifecycleResumeEffect runs when the screen resumes, and again if `method` or `askNow`
    // changes. It asks once only: the prompt itself pauses the screen, and asking on every resume
    // would never end. While the settings are still being read, askNow is false; when it turns
    // true the effect runs again and asks, even though the screen has not paused in between.
    LifecycleResumeEffect(method, askNow) {
        if (askNow && !askedOnce && method != LockMethod.Unavailable) {
            askedOnce = true
            prompt.ask(method)
        }
        // Nothing to undo when the screen pauses; the effect must still end with this.
        onPauseOrDispose { }
    }
    LockScreen(
        method = method,
        onUnlock = { prompt.ask(method) },
        onUseScreenLock = { prompt.ask(LockMethod.ScreenLock) },
        onOpenSecuritySettings = { openSecuritySettings(context) },
        modifier = modifier,
    )
}

/**
 * The lock screen (the Lock board): the wordmark at the top, "Kanakku is locked" and the
 * fingerprint button in the middle, and "Use screen lock instead" at the bottom. Nothing else:
 * no amounts, no data.
 *
 * It holds no state of its own: [LockRoute] passes the state in and gets every tap back
 * (state hoisting).
 *
 * @param method how this phone can unlock. With only a screen lock, the button shows a lock and
 * there is no second way; with none, it asks you to set one.
 */
@Composable
fun LockScreen(
    method: LockMethod,
    onUnlock: () -> Unit,
    onUseScreenLock: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    KanakkuScreen(modifier = modifier) { padding ->
        // Modifiers apply in order, left to right, like CSS rules: size, then padding, and so on.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            // The wordmark, centred in a 48 dp row 8 dp under the status bar.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .height(KanakkuSizes.touchTarget),
                contentAlignment = Alignment.Center,
            ) {
                Wordmark()
            }
            // The centred block sits in the space between, a little above its middle, as on the board.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(bottom = 68.dp),
                contentAlignment = Alignment.Center,
            ) {
                when (method) {
                    LockMethod.Unavailable -> EmptyState(
                        glyph = KanakkuGlyphs.Lock,
                        title = stringResource(R.string.lock_title),
                        body = stringResource(R.string.lock_needs_screen_lock),
                    )
                    else -> LockPrompt(
                        title = stringResource(R.string.lock_title),
                        onUnlock = onUnlock,
                        glyph = if (method == LockMethod.Fingerprint) {
                            KanakkuGlyphs.Fingerprint
                        } else {
                            KanakkuGlyphs.Lock
                        },
                    )
                }
            }
            PinnedActions(
                textButtonText = when (method) {
                    LockMethod.Fingerprint -> stringResource(R.string.lock_use_screen_lock)
                    LockMethod.ScreenLock -> null
                    LockMethod.Unavailable -> stringResource(R.string.lock_open_security_settings)
                },
                onTextButton = if (method == LockMethod.Unavailable) onOpenSecuritySettings else onUseScreenLock,
                // The empty row keeps the centre where it is when there is no text button.
                keepTextRow = true,
            )
        }
    }
}

/** Opens the phone's security settings, where a screen lock is set, or Settings if that page is missing. */
private fun openSecuritySettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
    } catch (missing: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

/** The Lock board. */
@KanakkuScreenPreviews
@Composable
private fun LockScreenPreview() {
    KanakkuTheme {
        LockScreen(
            method = LockMethod.Fingerprint,
            onUnlock = {},
            onUseScreenLock = {},
            onOpenSecuritySettings = {},
        )
    }
}

/** The lock on a phone with no screen lock set. */
@KanakkuScreenPreviews
@Composable
private fun LockScreenNoScreenLockPreview() {
    KanakkuTheme {
        LockScreen(
            method = LockMethod.Unavailable,
            onUnlock = {},
            onUseScreenLock = {},
            onOpenSecuritySettings = {},
        )
    }
}
