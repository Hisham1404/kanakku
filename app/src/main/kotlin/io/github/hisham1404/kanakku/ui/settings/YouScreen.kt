package io.github.hisham1404.kanakku.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.components.Hairline
import io.github.hisham1404.kanakku.ui.components.KanakkuIconButton
import io.github.hisham1404.kanakku.ui.components.KanakkuScreen
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.KanakkuSnackbarHost
import io.github.hisham1404.kanakku.ui.components.KanakkuTextButton
import io.github.hisham1404.kanakku.ui.components.KanakkuTextField
import io.github.hisham1404.kanakku.ui.components.PushedTopBar
import io.github.hisham1404.kanakku.ui.components.SaveFailedMessage
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * Settings > You as the navigation shows it: it reads [YouViewModel] and hands the lists, what
 * you are typing and the events to the stateless [YouScreen]. A change that cannot be saved says
 * so, and the field keeps what you typed (decision 41).
 */
@Composable
fun YouRoute(
    viewModel: YouViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Each StateFlow becomes Compose state; `by` reads its current value.
    val names by viewModel.names.collectAsStateWithLifecycle()
    val upiIds by viewModel.upiIds.collectAsStateWithLifecycle()
    val saveFailed by viewModel.saveFailed.collectAsStateWithLifecycle()
    // The queue of short messages at the bottom; remember keeps it between redraws.
    val snackbarHostState = remember { SnackbarHostState() }
    SaveFailedMessage(saveFailed, snackbarHostState, onShown = viewModel::clearSaveFailed)
    YouScreen(
        names = names,
        upiIds = upiIds,
        nameDraft = viewModel.nameDraft,
        upiIdDraft = viewModel.upiIdDraft,
        canAddName = viewModel.canAddName,
        canAddUpiId = viewModel.canAddUpiId,
        onNameDraftChange = viewModel::onNameDraftChange,
        onUpiIdDraftChange = viewModel::onUpiIdDraftChange,
        onAddName = viewModel::addName,
        onAddUpiId = viewModel::addUpiId,
        onRemoveName = viewModel::removeName,
        onRemoveUpiId = viewModel::removeUpiId,
        onBack = onBack,
        modifier = modifier,
        snackbarHost = { KanakkuSnackbarHost(snackbarHostState) },
    )
}

/**
 * Settings > You (decision 16): the names your banks print for you, and your own UPI IDs. The
 * ledger reads both to tell money you move to yourself from a payment to someone else. Each list
 * starts empty; a field under it adds one, and the x beside each takes it off.
 *
 * Stateless: [YouRoute] passes the lists and the fields in and gets every change back.
 */
@Composable
fun YouScreen(
    names: List<String>,
    upiIds: List<String>,
    nameDraft: String,
    upiIdDraft: String,
    canAddName: Boolean,
    canAddUpiId: Boolean,
    onNameDraftChange: (String) -> Unit,
    onUpiIdDraftChange: (String) -> Unit,
    onAddName: () -> Unit,
    onAddUpiId: () -> Unit,
    onRemoveName: (String) -> Unit,
    onRemoveUpiId: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
) {
    KanakkuScreen(
        modifier = modifier,
        topBar = { PushedTopBar(title = stringResource(R.string.you_title), onNavigate = onBack) },
        snackbarHost = snackbarHost,
    ) { padding ->
        // A LazyColumn builds only the rows on screen, like a virtualised list on the web.
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
        ) {
            item(key = "names") {
                YouList(
                    title = stringResource(R.string.settings_your_names),
                    body = stringResource(R.string.you_names_body),
                    values = names,
                    draft = nameDraft,
                    fieldLabel = stringResource(R.string.you_add_name_label),
                    addDescription = stringResource(R.string.cd_add_name),
                    canAdd = canAddName,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done,
                    ),
                    onDraftChange = onNameDraftChange,
                    onAdd = onAddName,
                    onRemove = onRemoveName,
                    first = true,
                )
            }
            item(key = "upi-ids") {
                YouList(
                    title = stringResource(R.string.settings_your_upi_ids),
                    body = stringResource(R.string.you_upi_ids_body),
                    values = upiIds,
                    draft = upiIdDraft,
                    fieldLabel = stringResource(R.string.you_add_upi_id_label),
                    addDescription = stringResource(R.string.cd_add_upi_id),
                    canAdd = canAddUpiId,
                    // The email keyboard has the @ key and no spaces.
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Done,
                    ),
                    onDraftChange = onUpiIdDraftChange,
                    onAdd = onAddUpiId,
                    onRemove = onRemoveUpiId,
                )
            }
        }
    }
}

/**
 * One list: its heading and a line on what it is for, each value with an x to take it off, then
 * a field and Add. The keyboard's Done key adds too.
 */
@Composable
private fun YouList(
    title: String,
    body: String,
    values: List<String>,
    draft: String,
    fieldLabel: String,
    addDescription: String,
    canAdd: Boolean,
    keyboardOptions: KeyboardOptions,
    onDraftChange: (String) -> Unit,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    first: Boolean = false,
) {
    SettingsSection(title, first = first) {
        Text(
            text = body,
            style = KanakkuType.secondary,
            color = KanakkuTheme.colors.ink2,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
        )
        values.forEachIndexed { index, value ->
            RemovableRow(
                text = value,
                removeDescription = stringResource(R.string.cd_remove, value),
                onRemove = { onRemove(value) },
                showDivider = index > 0,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KanakkuTextField(
                value = draft,
                onValueChange = onDraftChange,
                label = fieldLabel,
                modifier = Modifier.weight(1f),
                keyboardOptions = keyboardOptions,
                keyboardActions = KeyboardActions(onDone = { if (canAdd) onAdd() }),
            )
            // 8 dp down: the field's label takes 8 dp above its box, so this centres on the box.
            KanakkuTextButton(
                text = stringResource(R.string.you_add),
                onClick = onAdd,
                enabled = canAdd,
                contentDescription = addDescription,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
            )
        }
    }
}

/** A saved name or UPI ID, with the x that takes it off. */
@Composable
private fun RemovableRow(
    text: String,
    removeDescription: String,
    onRemove: () -> Unit,
    showDivider: Boolean,
) {
    Box(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = KanakkuSizes.rowOneLine)
                .padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = KanakkuType.rowTitle,
                color = KanakkuTheme.colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            KanakkuIconButton(
                glyph = KanakkuGlyphs.X,
                contentDescription = removeDescription,
                onClick = onRemove,
            )
        }
        if (showDivider) {
            Hairline(modifier = Modifier.align(Alignment.TopStart), start = 20.dp)
        }
    }
}

/** You, with two names and a UPI ID added. Every value is invented. */
@KanakkuScreenPreviews
@Composable
private fun YouScreenPreview() {
    KanakkuTheme {
        YouScreen(
            names = listOf("NIKHIL MENON", "N MENON"),
            upiIds = listOf("nikhil@okexample"),
            nameDraft = "",
            upiIdDraft = "nikhil.m@okex",
            canAddName = false,
            canAddUpiId = true,
            onNameDraftChange = {},
            onUpiIdDraftChange = {},
            onAddName = {},
            onAddUpiId = {},
            onRemoveName = {},
            onRemoveUpiId = {},
            onBack = {},
        )
    }
}

/** You before anything is added: nothing is prefilled. */
@KanakkuScreenPreviews
@Composable
private fun YouScreenEmptyPreview() {
    KanakkuTheme {
        YouScreen(
            names = emptyList(),
            upiIds = emptyList(),
            nameDraft = "",
            upiIdDraft = "",
            canAddName = false,
            canAddUpiId = false,
            onNameDraftChange = {},
            onUpiIdDraftChange = {},
            onAddName = {},
            onAddUpiId = {},
            onRemoveName = {},
            onRemoveUpiId = {},
            onBack = {},
        )
    }
}
