package io.github.hisham1404.kanakku.ui.onboarding

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.PinnedActions
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.model.SmsAccess
import io.github.hisham1404.kanakku.ui.model.smsRefusal
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme

/** What Kanakku asks Android for: reading the messages already there, and hearing new ones arrive. */
private val SmsPermissions = arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

/**
 * Step 1 as the navigation shows it. "Allow SMS access" asks Android with the Activity Result
 * API, the Compose way to show a system dialog and get its answer back. [onGranted] runs when
 * you allow it; when you don't, the step stays and says so calmly.
 */
@Composable
fun SmsAccessRoute(
    onGranted: () -> Unit,
    onNotNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // .current reads the Android context this screen runs in (a CompositionLocal, like React context).
    val context = LocalContext.current
    // LocalActivity is the activity this screen is in. Only an activity can tell whether Android
    // would explain its permission question first.
    val activity = LocalActivity.current
    // rememberSaveable keeps these when the phone turns, which can happen while Android's
    // question is open: its answer then arrives in the new screen.
    var access by rememberSaveable { mutableStateOf(SmsAccess.NotAsked) }
    // Whether Android would explain the question, read just before asking it.
    var explainedBefore by rememberSaveable { mutableStateOf(false) }
    // Registers for the dialog's answer once and hands back a launcher that shows the dialog.
    val askAndroid = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { answers ->
        access = if (answers.isNotEmpty() && answers.values.all { it }) {
            SmsAccess.Granted
        } else {
            smsRefusal(
                explainedBefore = explainedBefore,
                explainsNow = wouldExplainSms(activity),
                refusedBefore = access == SmsAccess.Denied,
            )
        }
        if (access == SmsAccess.Granted) onGranted()
    }
    // Back from App info: if SMS access was turned on there, move on by yourself.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (access == SmsAccess.DeniedForGood && hasSmsAccess(context)) {
            access = SmsAccess.Granted
            onGranted()
        }
    }
    SmsAccessScreen(
        access = access,
        onAllow = {
            if (access == SmsAccess.DeniedForGood) {
                openAppInfo(context)
            } else {
                explainedBefore = wouldExplainSms(activity)
                askAndroid.launch(SmsPermissions)
            }
        },
        onNotNow = onNotNow,
        modifier = modifier,
    )
}

/**
 * Step 1 of 4 (the Onboarding1 board): what Kanakku does with your SMS, three promises, and
 * "Allow SMS access". After a refusal, a calm note says what happens next.
 *
 * It holds no state of its own: [SmsAccessRoute] passes [access] in and gets every tap back
 * (state hoisting).
 */
@Composable
fun SmsAccessScreen(
    access: SmsAccess,
    onAllow: () -> Unit,
    onNotNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OnboardingStep(
        step = 1,
        modifier = modifier,
        actions = {
            PinnedActions(
                primaryText = stringResource(
                    if (access == SmsAccess.DeniedForGood) R.string.onboarding_open_app_info else R.string.onboarding_allow_sms,
                ),
                onPrimary = onAllow,
                textButtonText = stringResource(R.string.onboarding_not_now),
                onTextButton = onNotNow,
            )
        },
    ) {
        StepHeadline(stringResource(R.string.onboarding_sms_title))
        StepBody(stringResource(R.string.onboarding_sms_body), balanced = true)
        // A Modifier sizes and places a composable, like CSS on an element: here, a top margin.
        Column(Modifier.padding(top = 16.dp)) {
            GlyphLine(KanakkuGlyphs.Phone, stringResource(R.string.onboarding_promise_offline))
            GlyphLine(KanakkuGlyphs.ShieldCheck, stringResource(R.string.onboarding_promise_otps))
            GlyphLine(KanakkuGlyphs.Download, stringResource(R.string.onboarding_promise_export))
        }
        when (access) {
            SmsAccess.Denied -> StepNote(stringResource(R.string.onboarding_sms_denied))
            SmsAccess.DeniedForGood -> StepNote(stringResource(R.string.onboarding_sms_denied_for_good))
            SmsAccess.NotAsked, SmsAccess.Granted -> Unit
        }
    }
}

/** True when Android has given Kanakku every SMS permission it asks for. */
private fun hasSmsAccess(context: Context): Boolean =
    SmsPermissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

/**
 * True when Android would explain why Kanakku asks to read SMS, which it does after one
 * "Don't allow". False before the first answer, and once Android has stopped asking.
 */
private fun wouldExplainSms(activity: Activity?): Boolean =
    activity?.shouldShowRequestPermissionRationale(Manifest.permission.READ_SMS) == true

/** Opens Kanakku's page in the phone's settings (App info), where SMS access can be turned on. */
private fun openAppInfo(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
    )
}

/** The Onboarding1 board. */
@KanakkuScreenPreviews
@Composable
private fun SmsAccessScreenPreview() {
    KanakkuTheme {
        SmsAccessScreen(access = SmsAccess.NotAsked, onAllow = {}, onNotNow = {})
    }
}

/** Step 1 after a refusal that Android will not ask about again. */
@KanakkuScreenPreviews
@Composable
private fun SmsAccessDeniedPreview() {
    KanakkuTheme {
        SmsAccessScreen(access = SmsAccess.DeniedForGood, onAllow = {}, onNotNow = {})
    }
}
