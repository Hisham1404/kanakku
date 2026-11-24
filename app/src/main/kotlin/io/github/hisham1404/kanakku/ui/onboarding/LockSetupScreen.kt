package io.github.hisham1404.kanakku.ui.onboarding

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.components.GlyphCircle
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.PinnedActions
import io.github.hisham1404.kanakku.ui.components.SwitchRow
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.lock.rememberLockMethod
import io.github.hisham1404.kanakku.ui.lock.rememberUnlockPrompt
import io.github.hisham1404.kanakku.ui.model.LockMethod
import io.github.hisham1404.kanakku.ui.model.LockSetupUiState
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * Step 4 as the navigation shows it. "Turn on lock" asks for your fingerprint first, so the lock
 * is only turned on once it is known to work; then setup ends with [onFinished].
 */
@Composable
fun LockSetupRoute(
    viewModel: LockSetupViewModel,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Turns the ViewModel's StateFlow into Compose state: the screen redraws when it changes.
    val state by viewModel.state.collectAsStateWithLifecycle()
    val method = rememberLockMethod()
    val prompt = rememberUnlockPrompt { passed ->
        if (passed) {
            viewModel.finishWithLock()
            onFinished()
        }
    }
    LockSetupScreen(
        state = state,
        lockAvailable = method != LockMethod.Unavailable,
        onLockChange = viewModel::setLockChoice,
        onHideAmountsChange = viewModel::setHideAmounts,
        onNoAmountsInNotificationsChange = viewModel::setNoAmountsInNotifications,
        onTurnOnLock = { prompt.ask(method) },
        onFinishWithoutLock = {
            viewModel.finishWithoutLock()
            onFinished()
        },
        modifier = modifier,
    )
}

/**
 * Step 4 of 4 (the Onboarding4 board): the lock and two privacy switches. With the lock switch
 * on, the buttons are "Turn on lock" and "Skip for now"; with it off, just "Continue".
 *
 * It holds no state of its own: [LockSetupRoute] passes the switches in and gets every change
 * back (state hoisting).
 *
 * @param lockAvailable false when the phone has no screen lock. The lock switch is then off and
 * cannot be changed, and a line says why.
 */
@Composable
fun LockSetupScreen(
    state: LockSetupUiState,
    lockAvailable: Boolean,
    onLockChange: (Boolean) -> Unit,
    onHideAmountsChange: (Boolean) -> Unit,
    onNoAmountsInNotificationsChange: (Boolean) -> Unit,
    onTurnOnLock: () -> Unit,
    onFinishWithoutLock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lockOn = state.lockOn && lockAvailable
    OnboardingStep(
        step = 4,
        modifier = modifier,
        actions = {
            if (lockOn) {
                PinnedActions(
                    primaryText = stringResource(R.string.onboarding_turn_on_lock),
                    onPrimary = onTurnOnLock,
                    textButtonText = stringResource(R.string.onboarding_skip),
                    onTextButton = onFinishWithoutLock,
                )
            } else {
                PinnedActions(
                    primaryText = stringResource(R.string.onboarding_continue),
                    onPrimary = onFinishWithoutLock,
                    keepTextRow = true,
                )
            }
        },
    ) {
        StepHeadline(stringResource(R.string.onboarding_lock_title))
        StepBody(stringResource(R.string.onboarding_lock_body))
        GlyphCircle(
            glyph = KanakkuGlyphs.Fingerprint,
            // A Modifier sizes and places a composable, like CSS on an element: here, its margins.
            modifier = Modifier.padding(start = 20.dp, top = 24.dp),
        )
        Column(Modifier.padding(top = 8.dp)) {
            SwitchRow(
                title = stringResource(R.string.onboarding_lock_when_open),
                checked = lockOn,
                onCheckedChange = onLockChange,
                enabled = lockAvailable,
            )
            SwitchRow(
                title = stringResource(R.string.onboarding_hide_amounts),
                checked = state.hideAmounts,
                onCheckedChange = onHideAmountsChange,
                showDivider = true,
            )
            SwitchRow(
                title = stringResource(R.string.onboarding_no_amounts_in_notifications),
                checked = state.noAmountsInNotifications,
                onCheckedChange = onNoAmountsInNotificationsChange,
                showDivider = true,
            )
        }
        if (!lockAvailable) {
            Text(
                text = stringResource(R.string.onboarding_lock_unavailable),
                style = KanakkuType.secondary,
                color = KanakkuTheme.colors.ink2,
                modifier = Modifier.padding(start = 20.dp, top = 8.dp, end = 20.dp),
            )
        }
    }
}

/** The Onboarding4 board. */
@KanakkuScreenPreviews
@Composable
private fun LockSetupScreenPreview() {
    KanakkuTheme {
        LockSetupScreen(
            state = LockSetupUiState(lockOn = true, hideAmounts = false, noAmountsInNotifications = true),
            lockAvailable = true,
            onLockChange = {},
            onHideAmountsChange = {},
            onNoAmountsInNotificationsChange = {},
            onTurnOnLock = {},
            onFinishWithoutLock = {},
        )
    }
}
