package io.github.hisham1404.kanakku.ui.onboarding

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.components.KanakkuProgressBar
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.PinnedActions
import io.github.hisham1404.kanakku.ui.format.groupIndian
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.model.ScanState
import io.github.hisham1404.kanakku.ui.model.ScanStatus
import io.github.hisham1404.kanakku.ui.model.fraction
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType
import kotlinx.coroutines.delay

/** How long the full bar stays on screen before the step moves on by itself. */
private const val MoveOnDelayMillis = 800L

/**
 * Step 2 as the navigation shows it. It has no button: when the read is done it waits a moment,
 * so the full bar is seen, then calls [onDone] by itself, saying whether any account was found.
 */
@Composable
fun ScanRoute(
    viewModel: ScanViewModel,
    onDone: (foundAccounts: Boolean) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Turns the ViewModel's StateFlow into Compose state: the screen redraws when it changes.
    val scan by viewModel.scan.collectAsStateWithLifecycle()
    // LaunchedEffect runs this coroutine when the status changes, and cancels it if the step
    // leaves the screen first, so a step you left never moves on behind your back.
    LaunchedEffect(scan.status) {
        if (scan.status == ScanStatus.Done) {
            delay(MoveOnDelayMillis)
            onDone(scan.accountsFound > 0)
        }
    }
    ScanScreen(
        scan = scan,
        onTryAgain = viewModel::tryAgain,
        onSkip = onSkip,
        modifier = modifier,
    )
}

/**
 * Step 2 of 4 (the Onboarding2 board): the progress bar, "3,486 of 5,812 messages", what has
 * been found so far, and two quiet lines at the bottom. If the read stops early, it says so and
 * offers "Try again" or "Skip for now".
 *
 * It holds no state of its own: [ScanRoute] passes the read in and gets every tap back
 * (state hoisting).
 */
@Composable
fun ScanScreen(
    scan: ScanState,
    onTryAgain: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stopped = scan.status == ScanStatus.Stopped
    OnboardingStep(
        step = 2,
        modifier = modifier,
        actions = {
            if (stopped) {
                PinnedActions(
                    primaryText = stringResource(R.string.onboarding_try_again),
                    onPrimary = onTryAgain,
                    textButtonText = stringResource(R.string.onboarding_skip),
                    onTextButton = onSkip,
                )
            } else {
                ScanNotes()
            }
        },
    ) {
        StepHeadline(stringResource(R.string.onboarding_scan_title))
        val readText = groupIndian(scan.messagesRead.toString())
        val countText = if (scan.messagesTotal > 0) {
            stringResource(R.string.onboarding_scan_count, readText, groupIndian(scan.messagesTotal.toString()))
        } else {
            stringResource(R.string.onboarding_scan_counting)
        }
        KanakkuProgressBar(
            progress = scan.fraction,
            label = stringResource(R.string.onboarding_scan_progress_label),
            valueText = countText,
            // A Modifier sizes and places a composable, like CSS on an element: here, space around it.
            modifier = Modifier.padding(start = 20.dp, top = 24.dp, end = 20.dp),
        )
        Text(
            text = countLine(countText, readText, KanakkuTheme.colors.ink),
            style = KanakkuType.paceLine,
            color = KanakkuTheme.colors.ink2,
            modifier = Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp),
        )
        Column(Modifier.padding(top = 8.dp)) {
            GlyphLine(
                glyph = KanakkuGlyphs.Accounts,
                text = pluralStringResource(R.plurals.onboarding_scan_accounts, scan.accountsFound, scan.accountsFound),
            )
            GlyphLine(
                glyph = KanakkuGlyphs.Transactions,
                text = pluralStringResource(
                    R.plurals.onboarding_scan_transactions,
                    scan.transactionsFound,
                    groupIndian(scan.transactionsFound.toString()),
                ),
            )
            GlyphLine(KanakkuGlyphs.ShieldCheck, stringResource(R.string.onboarding_scan_otps))
        }
        if (stopped) StepNote(stringResource(R.string.onboarding_scan_stopped))
    }
}

/** The two quiet lines at the bottom of step 2, 14 dp above the gesture area. */
@Composable
private fun ScanNotes() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
    ) {
        Text(
            text = stringResource(R.string.onboarding_scan_note_time),
            style = KanakkuType.secondary,
            color = KanakkuTheme.colors.ink2,
        )
        Text(
            text = stringResource(R.string.onboarding_scan_note_moves_on),
            style = KanakkuType.secondary,
            color = KanakkuTheme.colors.ink2,
        )
    }
}

/**
 * "3,486 of 5,812 messages" with the first number, the messages read so far, in ink and
 * semibold. An AnnotatedString is text with styles on parts of it, like a span in HTML.
 */
private fun countLine(text: String, read: String, ink: Color): AnnotatedString = buildAnnotatedString {
    append(text)
    val start = text.indexOf(read)
    if (start >= 0) {
        addStyle(SpanStyle(color = ink, fontWeight = FontWeight.SemiBold), start, start + read.length)
    }
}

/** The Onboarding2 board, at 60%. */
@KanakkuScreenPreviews
@Composable
private fun ScanScreenPreview() {
    KanakkuTheme {
        ScanScreen(
            scan = ScanState(
                status = ScanStatus.Reading,
                messagesRead = 3_486,
                messagesTotal = 5_812,
                accountsFound = 6,
                transactionsFound = 1_204,
            ),
            onTryAgain = {},
            onSkip = {},
        )
    }
}

/** Step 2 when the read stopped early. */
@KanakkuScreenPreviews
@Composable
private fun ScanStoppedPreview() {
    KanakkuTheme {
        ScanScreen(
            scan = ScanState(
                status = ScanStatus.Stopped,
                messagesRead = 3_486,
                messagesTotal = 5_812,
                accountsFound = 6,
                transactionsFound = 1_204,
            ),
            onTryAgain = {},
            onSkip = {},
        )
    }
}
