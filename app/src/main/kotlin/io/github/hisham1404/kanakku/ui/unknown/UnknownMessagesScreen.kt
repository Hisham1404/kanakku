package io.github.hisham1404.kanakku.ui.unknown

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.components.EmptyState
import io.github.hisham1404.kanakku.ui.components.GlyphTile
import io.github.hisham1404.kanakku.ui.components.Hairline
import io.github.hisham1404.kanakku.ui.components.KanakkuScreen
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.KanakkuSnackbarHost
import io.github.hisham1404.kanakku.ui.components.KanakkuTextButton
import io.github.hisham1404.kanakku.ui.components.LoadingState
import io.github.hisham1404.kanakku.ui.components.PushedTopBar
import io.github.hisham1404.kanakku.ui.components.SaveFailedMessage
import io.github.hisham1404.kanakku.ui.components.StatusNote
import io.github.hisham1404.kanakku.ui.components.negativeMargin
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.model.SampleUnknownMessages
import io.github.hisham1404.kanakku.ui.model.UnknownMessageRow
import io.github.hisham1404.kanakku.ui.model.buildUnknownMessageRows
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType
import java.time.LocalDate

/**
 * The unknown queue as the navigation shows it: it reads [UnknownMessagesViewModel] and hands
 * the rows and the events to the stateless [UnknownMessagesScreen].
 */
@Composable
fun UnknownMessagesRoute(
    viewModel: UnknownMessagesViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val saveFailed by viewModel.saveFailed.collectAsStateWithLifecycle()
    // The queue of short messages at the bottom; remember keeps it between redraws.
    val snackbarHostState = remember { SnackbarHostState() }
    SaveFailedMessage(saveFailed, snackbarHostState, onShown = viewModel::clearSaveFailed)
    UnknownMessagesScreen(
        rows = rows,
        onBack = onBack,
        onNotMoney = viewModel::markNotMoney,
        onKeep = viewModel::keep,
        modifier = modifier,
        snackbarHost = { KanakkuSnackbarHost(snackbarHostState) },
    )
}

/**
 * "Couldn’t read" (the Unknown board): the bank SMS that no template understood, newest first,
 * each with "Not money" and "Keep". They are kept and counted nowhere: the parser's to-do list.
 *
 * @param rows the messages, or null while the ledger loads (then a quiet "Loading").
 * @param snackbarHost where short messages show, such as a change that could not be saved.
 */
@Composable
fun UnknownMessagesScreen(
    rows: List<UnknownMessageRow>?,
    onBack: () -> Unit,
    onNotMoney: (messageId: Long) -> Unit,
    onKeep: (messageId: Long) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
) {
    KanakkuScreen(
        modifier = modifier,
        snackbarHost = snackbarHost,
        topBar = { PushedTopBar(title = stringResource(R.string.unknown_title), onNavigate = onBack) },
    ) { padding ->
        if (rows != null) {
            // A LazyColumn builds only the rows on screen, like a virtualised list on the web.
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
            ) {
                if (rows.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            glyph = KanakkuGlyphs.Check,
                            title = stringResource(R.string.unknown_empty_title),
                            body = stringResource(R.string.unknown_empty_body),
                            modifier = Modifier.padding(top = 64.dp),
                        )
                    }
                } else {
                    item(key = "intro") {
                        Text(
                            text = pluralStringResource(R.plurals.unknown_intro, rows.size, rows.size),
                            style = KanakkuType.secondary,
                            color = KanakkuTheme.colors.ink2,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
                        )
                    }
                    itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
                        MessageBlock(
                            row = row,
                            onNotMoney = { onNotMoney(row.id) },
                            onKeep = { onKeep(row.id) },
                            showDivider = index > 0,
                            // The list starts 12 dp under the line above it.
                            modifier = if (index == 0) Modifier.padding(top = 12.dp) else Modifier,
                        )
                    }
                }
                item(key = "otps") { OtpNote(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) }
            }
        } else {
            LoadingState(Modifier.padding(padding))
        }
    }
}

/**
 * One message: an SMS tile, the sender and when, the text in two lines (a tap shows all of it),
 * then "Not money" and "Keep", or a quiet note once kept.
 */
@Composable
private fun MessageBlock(
    row: UnknownMessageRow,
    onNotMoney: () -> Unit,
    onKeep: () -> Unit,
    showDivider: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = KanakkuTheme.colors
    // Whether the whole text shows. rememberSaveable keeps it while the row scrolls away.
    var expanded by rememberSaveable(row.id) { mutableStateOf(false) }
    val expandLabel = stringResource(if (expanded) R.string.unknown_show_less else R.string.unknown_show_whole)
    Box(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GlyphTile(KanakkuGlyphs.Sms)
            Column(Modifier.weight(1f)) {
                Column(
                    Modifier.clickable(onClickLabel = expandLabel, role = Role.Button) {
                        expanded = !expanded
                    },
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = row.sender,
                            style = KanakkuType.captionStrong,
                            color = colors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text(text = row.whenText, style = KanakkuType.caption, color = colors.ink2)
                    }
                    Text(
                        // A message is full of amounts, so it hides with them.
                        text = if (KanakkuTheme.hideAmounts) stringResource(R.string.sms_hidden) else row.body,
                        style = KanakkuType.secondary,
                        color = colors.ink2,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (row.kept) {
                    StatusNote(
                        text = stringResource(R.string.unknown_kept),
                        modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                    )
                } else {
                    MessageActions(row = row, onNotMoney = onNotMoney, onKeep = onKeep)
                }
            }
        }
        if (showDivider) {
            Hairline(Modifier.align(Alignment.TopStart))
        }
    }
}

/**
 * "Not money" and "Keep": 48 dp buttons that reach 4 dp past the block above and below, and
 * start 12 dp to the left so their words line up with the text, as on the board.
 */
@Composable
private fun MessageActions(row: UnknownMessageRow, onNotMoney: () -> Unit, onKeep: () -> Unit) {
    val notMoney = stringResource(R.string.unknown_not_money)
    val keep = stringResource(R.string.unknown_keep)
    Row(
        modifier = Modifier
            .offset(x = (-12).dp)
            .negativeMargin(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KanakkuTextButton(
            text = notMoney,
            onClick = onNotMoney,
            small = true,
            contentDescription = stringResource(R.string.cd_unknown_action, notMoney, row.sender, row.whenText),
        )
        KanakkuTextButton(
            text = keep,
            onClick = onKeep,
            small = true,
            contentDescription = stringResource(R.string.cd_unknown_action, keep, row.sender, row.whenText),
        )
    }
}

/** The promise at the bottom: a shield and "OTPs are never stored." */
@Composable
private fun OtpNote(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        KanakkuIcon(KanakkuGlyphs.ShieldCheck, size = 16.dp, tint = KanakkuTheme.colors.ink2)
        Text(
            text = stringResource(R.string.unknown_otps),
            style = KanakkuType.secondary,
            color = KanakkuTheme.colors.ink2,
        )
    }
}

/** The data sheet's six messages, as on the Unknown board. */
@KanakkuScreenPreviews
@Composable
private fun UnknownMessagesPreview() {
    KanakkuTheme {
        UnknownMessagesScreen(
            rows = buildUnknownMessageRows(SampleUnknownMessages, LocalDate.of(2026, 11, 23)),
            onBack = {},
            onNotMoney = {},
            onKeep = {},
        )
    }
}
