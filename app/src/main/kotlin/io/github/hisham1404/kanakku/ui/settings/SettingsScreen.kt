package io.github.hisham1404.kanakku.ui.settings

import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.components.GlyphTile
import io.github.hisham1404.kanakku.ui.components.Hairline
import io.github.hisham1404.kanakku.ui.components.KanakkuBottomSheet
import io.github.hisham1404.kanakku.ui.components.KanakkuListRow
import io.github.hisham1404.kanakku.ui.components.KanakkuScreen
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.KanakkuSnackbarHost
import io.github.hisham1404.kanakku.ui.components.LoadingState
import io.github.hisham1404.kanakku.ui.components.PushedTopBar
import io.github.hisham1404.kanakku.ui.components.RadioRow
import io.github.hisham1404.kanakku.ui.components.RowText
import io.github.hisham1404.kanakku.ui.components.SaveFailedMessage
import io.github.hisham1404.kanakku.ui.components.SectionHeading
import io.github.hisham1404.kanakku.ui.components.SheetTitle
import io.github.hisham1404.kanakku.ui.components.SwitchRow
import io.github.hisham1404.kanakku.ui.format.groupIndian
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.lock.rememberLockMethod
import io.github.hisham1404.kanakku.ui.lock.rememberUnlockPrompt
import io.github.hisham1404.kanakku.ui.model.LockMethod
import io.github.hisham1404.kanakku.ui.model.LockTimeout
import io.github.hisham1404.kanakku.ui.model.ScanState
import io.github.hisham1404.kanakku.ui.model.ScanStatus
import io.github.hisham1404.kanakku.ui.model.SettingsUiState
import io.github.hisham1404.kanakku.ui.model.TemplateVersion
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * Settings as the navigation shows it. Turning the app lock on asks for your fingerprint first,
 * so the lock only goes on once it is known to work. Rows whose screens are not built yet say so
 * in a short message at the bottom of the screen, and so does a switch that could not be saved
 * (decision 41).
 */
@Composable
fun SettingsRoute(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenYou: () -> Unit,
    onOpenAccountsAndCards: () -> Unit,
    onOpenUnknownMessages: () -> Unit,
    onOpenDataCheck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Turns the ViewModel's StateFlow into Compose state: the screen redraws when it changes.
    val state by viewModel.state.collectAsStateWithLifecycle()
    val saveFailed by viewModel.saveFailed.collectAsStateWithLifecycle()
    // The queue of short messages at the bottom; remember keeps it between redraws.
    val snackbarHostState = remember { SnackbarHostState() }
    SaveFailedMessage(saveFailed, snackbarHostState, onShown = viewModel::clearSaveFailed)
    // .current reads the Android context this screen runs in (a CompositionLocal, like React context).
    val context = LocalContext.current
    val lockMethod = rememberLockMethod()
    val prompt = rememberUnlockPrompt { passed -> if (passed) viewModel.turnOnLock() }
    val notBuiltYet = stringResource(R.string.not_built_yet)
    // remember keeps the version name across redraws, so the package is read only once.
    val versionName = remember(context) { versionNameOf(context) }
    SettingsScreen(
        state = state,
        lockMethod = lockMethod,
        versionName = versionName,
        onBack = onBack,
        onHideAmountsChange = viewModel::setHideAmounts,
        onAppLockChange = { on -> if (on) prompt.ask(lockMethod) else viewModel.turnOffLock() },
        onLockTimeoutChange = viewModel::setLockTimeout,
        onAmountsInNotificationsChange = viewModel::setAmountsInNotifications,
        onCountCashChange = viewModel::setCountCashWithdrawals,
        onOpenYou = onOpenYou,
        onOpenAccountsAndCards = onOpenAccountsAndCards,
        onOpenUnknownMessages = onOpenUnknownMessages,
        onOpenDataCheck = onOpenDataCheck,
        onScanAgain = viewModel::scanAgain,
        // A Toast is Android's small message that shows for a moment and goes by itself.
        onNotBuiltYet = { Toast.makeText(context, notBuiltYet, Toast.LENGTH_SHORT).show() },
        modifier = modifier,
        snackbarHost = { KanakkuSnackbarHost(snackbarHostState) },
    )
}

/**
 * Settings (the Settings board): You, Privacy, Your data, Ledger, Reading SMS, Security and
 * About, each a heading over its rows. You (decisions 16 and 26) holds what tells your own money
 * apart: your names, your UPI IDs, and your accounts and cards, each opening its own screen.
 * "Lock again after" shows only while the lock is on, and opens a sheet to choose the time.
 * "Data check", last under Your data, opens counts from the database.
 *
 * Apart from whether that sheet is open, it holds no state of its own: [SettingsRoute] passes the
 * settings in and gets every change back (state hoisting).
 *
 * @param state the settings, or null while they load (then a quiet "Loading").
 * @param lockMethod how the phone can unlock: the App lock row's second line. With no screen
 * lock, the lock cannot be turned on.
 * @param versionName the app's version, for About.
 */
@Composable
fun SettingsScreen(
    state: SettingsUiState?,
    lockMethod: LockMethod,
    versionName: String,
    onBack: () -> Unit,
    onHideAmountsChange: (Boolean) -> Unit,
    onAppLockChange: (Boolean) -> Unit,
    onLockTimeoutChange: (LockTimeout) -> Unit,
    onAmountsInNotificationsChange: (Boolean) -> Unit,
    onCountCashChange: (Boolean) -> Unit,
    onOpenYou: () -> Unit,
    onOpenAccountsAndCards: () -> Unit,
    onOpenUnknownMessages: () -> Unit,
    onOpenDataCheck: () -> Unit,
    onScanAgain: () -> Unit,
    onNotBuiltYet: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
) {
    // Whether the "Lock again after" sheet is open. Saved, so it stays open when the phone turns.
    var choosingTimeout by rememberSaveable { mutableStateOf(false) }
    KanakkuScreen(
        modifier = modifier,
        snackbarHost = snackbarHost,
        topBar = { PushedTopBar(title = stringResource(R.string.settings_title), onNavigate = onBack) },
    ) { padding ->
        if (state != null) {
            // A LazyColumn builds only the rows on screen, like a virtualised list on the web.
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
            ) {
                item(key = "you") {
                    SettingsSection(stringResource(R.string.settings_you), first = true) {
                        KanakkuListRow(
                            title = stringResource(R.string.settings_your_names),
                            subtitle = state.selfNames.ifEmpty { stringResource(R.string.settings_none_yet) },
                            onClick = onOpenYou,
                        )
                        KanakkuListRow(
                            title = stringResource(R.string.settings_your_upi_ids),
                            subtitle = state.ownUpiIds.ifEmpty { stringResource(R.string.settings_none_yet) },
                            onClick = onOpenYou,
                            showDivider = true,
                        )
                        KanakkuListRow(
                            title = stringResource(R.string.settings_accounts_and_cards),
                            onClick = onOpenAccountsAndCards,
                            showDivider = true,
                        )
                    }
                }
                item(key = "privacy") {
                    SettingsSection(stringResource(R.string.settings_privacy)) {
                        SwitchRow(
                            title = stringResource(R.string.settings_hide_amounts),
                            checked = state.hideAmounts,
                            onCheckedChange = onHideAmountsChange,
                        )
                        SwitchRow(
                            title = stringResource(R.string.settings_app_lock),
                            subtitle = lockMethodLabel(lockMethod),
                            checked = state.appLockOn,
                            onCheckedChange = onAppLockChange,
                            showDivider = true,
                            // It can always be turned off; it can be turned on only with a screen lock.
                            enabled = state.appLockOn || lockMethod != LockMethod.Unavailable,
                        )
                        if (state.appLockOn) {
                            KanakkuListRow(
                                title = stringResource(R.string.settings_lock_after),
                                subtitle = timeoutLabel(state.lockTimeout),
                                onClick = { choosingTimeout = true },
                                showDivider = true,
                                trailing = {},
                            )
                        }
                        SwitchRow(
                            title = stringResource(R.string.settings_amounts_in_notifications),
                            checked = state.amountsInNotifications,
                            onCheckedChange = onAmountsInNotificationsChange,
                            showDivider = true,
                        )
                    }
                }
                item(key = "data") {
                    SettingsSection(stringResource(R.string.settings_your_data)) {
                        KanakkuListRow(
                            title = stringResource(R.string.settings_export_csv),
                            onClick = onNotBuiltYet,
                            trailing = {},
                        )
                        KanakkuListRow(
                            title = stringResource(R.string.settings_back_up),
                            subtitle = stringResource(R.string.settings_back_up_subtitle),
                            onClick = onNotBuiltYet,
                            showDivider = true,
                            trailing = {},
                        )
                        KanakkuListRow(
                            title = stringResource(R.string.settings_delete_everything),
                            onClick = onNotBuiltYet,
                            showDivider = true,
                            trailing = {},
                        )
                        KanakkuListRow(
                            title = stringResource(R.string.settings_data_check),
                            subtitle = stringResource(R.string.settings_data_check_subtitle),
                            onClick = onOpenDataCheck,
                            showDivider = true,
                        )
                    }
                }
                item(key = "ledger") {
                    SettingsSection(stringResource(R.string.settings_ledger)) {
                        KanakkuListRow(
                            title = stringResource(R.string.settings_categories),
                            onClick = onNotBuiltYet,
                        )
                        KanakkuListRow(
                            title = stringResource(R.string.settings_rules),
                            onClick = onNotBuiltYet,
                            showDivider = true,
                        )
                        SwitchRow(
                            title = stringResource(R.string.settings_count_cash),
                            // A cash spend you add yourself would count twice (decision 20).
                            subtitle = stringResource(R.string.settings_count_cash_subtitle),
                            checked = state.countCashWithdrawals,
                            onCheckedChange = onCountCashChange,
                            showDivider = true,
                        )
                    }
                }
                item(key = "reading") {
                    SettingsSection(stringResource(R.string.settings_reading_sms)) {
                        KanakkuListRow(
                            title = stringResource(R.string.settings_unknown_messages),
                            subtitle = state.unknownMessages.toString(),
                            onClick = onOpenUnknownMessages,
                        )
                        InfoRow(
                            title = stringResource(R.string.settings_templates),
                            subtitle = templatesLine(state.templates),
                            showDivider = true,
                        )
                        KanakkuListRow(
                            title = stringResource(R.string.settings_scan_again),
                            subtitle = scanSubtitle(state.scan),
                            onClick = onScanAgain,
                            showDivider = true,
                            trailing = {},
                        )
                    }
                }
                item(key = "security") {
                    SettingsSection(stringResource(R.string.settings_security)) {
                        InfoRow(
                            title = stringResource(R.string.settings_database_encrypted),
                            subtitle = stringResource(R.string.settings_key_in_keystore),
                            leadingGlyph = KanakkuGlyphs.ShieldCheck,
                        )
                    }
                }
                item(key = "about") {
                    SettingsSection(stringResource(R.string.settings_about)) {
                        Text(
                            text = stringResource(R.string.settings_about_line, versionName),
                            style = KanakkuType.body,
                            color = KanakkuTheme.colors.ink2,
                            modifier = Modifier.padding(start = 20.dp, top = 4.dp, end = 20.dp),
                        )
                    }
                }
            }
            if (choosingTimeout) {
                LockTimeoutSheet(
                    selected = state.lockTimeout,
                    onSelect = onLockTimeoutChange,
                    onDismiss = { choosingTimeout = false },
                )
            }
        } else {
            LoadingState(Modifier.padding(padding))
        }
    }
}

/**
 * A section: its heading (18/24 bold), then its rows 4 dp under it. The first sits 8 dp under the
 * bar, the rest 20 dp apart. `internal`: the Data check screen uses it too.
 */
@Composable
internal fun SettingsSection(
    title: String,
    first: Boolean = false,
    rows: @Composable ColumnScope.() -> Unit,
) {
    // Modifiers apply in order, left to right, like CSS rules: full width, then the space above.
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = if (first) 8.dp else 20.dp),
    ) {
        SectionHeading(title)
        Column(Modifier.padding(top = 4.dp), content = rows)
    }
}

/**
 * A row that only tells you something: no tap, no switch. A screen reader reads it as one item.
 * `internal`: the Data check screen uses it too.
 */
@Composable
internal fun InfoRow(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    leadingGlyph: ImageVector? = null,
    showDivider: Boolean = false,
) {
    Box(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (subtitle == null) KanakkuSizes.rowOneLine else KanakkuSizes.rowTwoLine)
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
        ) {
            if (leadingGlyph != null) GlyphTile(leadingGlyph)
            RowText(title = title, subtitle = subtitle, modifier = Modifier.weight(1f))
        }
        if (showDivider) {
            Hairline(
                modifier = Modifier.align(Alignment.TopStart),
                start = if (leadingGlyph != null) KanakkuSizes.textColumnStart else 20.dp,
            )
        }
    }
}

/** The sheet for "Lock again after": one choice per row; choosing one closes the sheet. */
@Composable
private fun LockTimeoutSheet(
    selected: LockTimeout,
    onSelect: (LockTimeout) -> Unit,
    onDismiss: () -> Unit,
) {
    KanakkuBottomSheet(onDismissRequest = onDismiss) { close ->
        SheetTitle(stringResource(R.string.settings_lock_after))
        Text(
            text = stringResource(R.string.settings_lock_after_body),
            style = KanakkuType.secondary,
            color = KanakkuTheme.colors.ink2,
            modifier = Modifier.padding(top = 4.dp),
        )
        // selectableGroup tells screen readers that these rows are one set of choices.
        Column(
            Modifier
                .padding(top = 8.dp)
                .selectableGroup(),
        ) {
            LockTimeout.entries.forEach { timeout ->
                RadioRow(
                    text = timeoutLabel(timeout),
                    selected = timeout == selected,
                    onClick = {
                        onSelect(timeout)
                        close()
                    },
                )
            }
        }
    }
}

/** The App lock row's second line: how the phone unlocks. */
@Composable
private fun lockMethodLabel(method: LockMethod): String = stringResource(
    when (method) {
        LockMethod.Fingerprint -> R.string.settings_lock_fingerprint
        LockMethod.ScreenLock -> R.string.settings_lock_screen_lock
        LockMethod.Unavailable -> R.string.settings_lock_unavailable
    },
)

/** A lock timeout in words: "Right away", "1 minute". */
@Composable
private fun timeoutLabel(timeout: LockTimeout): String = stringResource(
    when (timeout) {
        LockTimeout.Immediately -> R.string.lock_timeout_immediately
        LockTimeout.ThirtySeconds -> R.string.lock_timeout_30_seconds
        LockTimeout.OneMinute -> R.string.lock_timeout_1_minute
        LockTimeout.FiveMinutes -> R.string.lock_timeout_5_minutes
    },
)

/** "ICICI v3, SBI v2, slice v2, Edge+ v1". */
@Composable
private fun templatesLine(templates: List<TemplateVersion>): String =
    templates
        .map { stringResource(R.string.settings_template_version, it.name, it.version) }
        .joinToString(", ")

/** The second line of "Scan the inbox again": how far a read has got, or that it stopped. */
@Composable
private fun scanSubtitle(scan: ScanState): String? = when (scan.status) {
    ScanStatus.Reading -> stringResource(
        R.string.settings_scan_reading,
        groupIndian(scan.messagesRead.toString()),
        groupIndian(scan.messagesTotal.toString()),
    )
    ScanStatus.Stopped -> stringResource(R.string.settings_scan_stopped)
    ScanStatus.NotStarted, ScanStatus.Done -> null
}

/** The app's version name from its package, such as "0.1.0". */
private fun versionNameOf(context: Context): String =
    context.packageManager
        .getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        .versionName
        .orEmpty()

/** The Settings board. */
@KanakkuScreenPreviews
@Composable
private fun SettingsScreenPreview() {
    KanakkuTheme {
        SettingsScreen(
            state = SettingsUiState(
                hideAmounts = false,
                appLockOn = true,
                lockTimeout = LockTimeout.OneMinute,
                amountsInNotifications = false,
                countCashWithdrawals = true,
                selfNames = "NIKHIL MENON, N MENON",
                ownUpiIds = "nikhil@okexample",
                unknownMessages = 6,
                templates = listOf(
                    TemplateVersion("ICICI", 3),
                    TemplateVersion("SBI", 2),
                    TemplateVersion("slice", 2),
                    TemplateVersion("Edge+", 1),
                ),
                scan = ScanState(),
            ),
            lockMethod = LockMethod.Fingerprint,
            versionName = "0.1.0",
            onBack = {},
            onHideAmountsChange = {},
            onAppLockChange = {},
            onLockTimeoutChange = {},
            onAmountsInNotificationsChange = {},
            onCountCashChange = {},
            onOpenYou = {},
            onOpenAccountsAndCards = {},
            onOpenUnknownMessages = {},
            onOpenDataCheck = {},
            onScanAgain = {},
            onNotBuiltYet = {},
        )
    }
}
