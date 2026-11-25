package io.github.hisham1404.kanakku.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.ui.components.KanakkuIconButton
import io.github.hisham1404.kanakku.ui.components.KanakkuListRow
import io.github.hisham1404.kanakku.ui.components.KanakkuScreen
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.KanakkuSnackbarHost
import io.github.hisham1404.kanakku.ui.components.KanakkuTextButton
import io.github.hisham1404.kanakku.ui.components.KanakkuTextField
import io.github.hisham1404.kanakku.ui.components.LoadingState
import io.github.hisham1404.kanakku.ui.components.NotAddedRow
import io.github.hisham1404.kanakku.ui.components.PrimaryButton
import io.github.hisham1404.kanakku.ui.components.PushedTopBar
import io.github.hisham1404.kanakku.ui.components.RadioRow
import io.github.hisham1404.kanakku.ui.components.SaveFailedMessage
import io.github.hisham1404.kanakku.ui.components.TopBarNavigation
import io.github.hisham1404.kanakku.ui.components.bankName
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.model.AccountForm
import io.github.hisham1404.kanakku.ui.model.FormAccountTypes
import io.github.hisham1404.kanakku.ui.model.NotAddedDigits
import io.github.hisham1404.kanakku.ui.model.NotAddedReason
import io.github.hisham1404.kanakku.ui.model.YourAccount
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * Settings > Accounts and cards as the navigation shows it. The list and the form share this one
 * route: while [AccountsAndCardsViewModel.form] is open the form fills the screen, and Back closes
 * it before it leaves the screen. A change that cannot be saved says so and keeps the form as you
 * typed it (decision 41).
 */
@Composable
fun AccountsAndCardsRoute(
    viewModel: AccountsAndCardsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Each StateFlow becomes Compose state; `by` reads its current value.
    val yours by viewModel.yours.collectAsStateWithLifecycle()
    val notAdded by viewModel.notAdded.collectAsStateWithLifecycle()
    val saveFailed by viewModel.saveFailed.collectAsStateWithLifecycle()
    // The queue of short messages at the bottom; remember keeps it between redraws.
    val snackbarHostState = remember { SnackbarHostState() }
    SaveFailedMessage(saveFailed, snackbarHostState, onShown = viewModel::clearSaveFailed)
    // The form is Compose state in the ViewModel, so reading it here redraws on each change.
    val form = viewModel.form
    // BackHandler takes the phone's Back while it is enabled: here, to close the form first.
    BackHandler(enabled = form != null) { viewModel.closeForm() }
    if (form == null) {
        AccountsAndCardsScreen(
            yours = yours,
            notAdded = notAdded,
            onBack = onBack,
            onAdd = { viewModel.startAdding() },
            onOpenAccount = viewModel::startEditing,
            onRestore = viewModel::restore,
            onAddDigits = viewModel::addOrRestore,
            modifier = modifier,
            snackbarHost = { KanakkuSnackbarHost(snackbarHostState) },
        )
    } else {
        AccountFormScreen(
            form = form,
            onChange = viewModel::onFormChange,
            onSave = viewModel::save,
            onSetArchived = viewModel::setArchived,
            onClose = viewModel::closeForm,
            modifier = modifier,
            snackbarHost = { KanakkuSnackbarHost(snackbarHostState) },
        )
    }
}

/**
 * Settings > Accounts and cards (decisions 26 and 43): your accounts and cards, the ones you
 * archived, and the digits SMS named that are not one of yours, each with how many messages
 * named it and why, and Add. A row whose card or account is not added counts nowhere, so this is
 * where you see what is left out and bring it in.
 *
 * @param yours your accounts and cards, archived ones last, or null while they load.
 * @param notAdded the digits not added, or null while the stored SMS are read.
 */
@Composable
fun AccountsAndCardsScreen(
    yours: List<YourAccount>?,
    notAdded: List<NotAddedDigits>?,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpenAccount: (YourAccount) -> Unit,
    onRestore: (YourAccount) -> Unit,
    onAddDigits: (NotAddedDigits) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
) {
    KanakkuScreen(
        modifier = modifier,
        topBar = {
            PushedTopBar(title = stringResource(R.string.settings_accounts_and_cards), onNavigate = onBack) {
                KanakkuIconButton(
                    glyph = KanakkuGlyphs.Plus,
                    contentDescription = stringResource(R.string.cd_add_account),
                    onClick = onAdd,
                    modifier = Modifier.padding(end = 4.dp),
                )
            }
        },
        snackbarHost = snackbarHost,
    ) { padding ->
        if (yours == null) {
            LoadingState(Modifier.padding(padding))
        } else {
            AccountsAndCardsList(yours, notAdded, padding, onOpenAccount, onRestore, onAddDigits)
        }
    }
}

/** The three sections, under the top bar. */
@Composable
private fun AccountsAndCardsList(
    yours: List<YourAccount>,
    notAdded: List<NotAddedDigits>?,
    padding: PaddingValues,
    onOpenAccount: (YourAccount) -> Unit,
    onRestore: (YourAccount) -> Unit,
    onAddDigits: (NotAddedDigits) -> Unit,
) {
    // `partition` splits one list in two by a test: the ones that pass, then the rest.
    val (archived, active) = yours.partition { it.archived }
    // A LazyColumn builds only the rows on screen, like a virtualised list on the web.
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding(),
            bottom = padding.calculateBottomPadding() + 16.dp,
        ),
    ) {
        item(key = "yours") {
            SettingsSection(stringResource(R.string.accounts_yours), first = true) {
                if (active.isEmpty()) {
                    Note(stringResource(R.string.accounts_none_yet))
                }
                active.forEachIndexed { index, account ->
                    KanakkuListRow(
                        title = account.name,
                        subtitle = accountSubtitle(account),
                        onClick = { onOpenAccount(account) },
                        leadingGlyph = accountGlyph(account.type),
                        showDivider = index > 0,
                    )
                }
            }
        }
        if (archived.isNotEmpty()) {
            item(key = "archived") {
                SettingsSection(stringResource(R.string.accounts_archived)) {
                    archived.forEachIndexed { index, account ->
                        KanakkuListRow(
                            title = account.name,
                            subtitle = accountSubtitle(account),
                            onClick = { onOpenAccount(account) },
                            leadingGlyph = accountGlyph(account.type),
                            showDivider = index > 0,
                            trailing = {
                                KanakkuTextButton(
                                    text = stringResource(R.string.accounts_restore),
                                    onClick = { onRestore(account) },
                                    contentDescription = stringResource(R.string.cd_restore, account.name),
                                )
                            },
                        )
                    }
                }
            }
        }
        item(key = "not-added") {
            SettingsSection(stringResource(R.string.accounts_not_added)) {
                Note(stringResource(R.string.accounts_not_added_body))
                when {
                    notAdded == null -> Note(stringResource(R.string.accounts_not_added_reading))
                    notAdded.isEmpty() -> Note(stringResource(R.string.accounts_not_added_none))
                    else -> notAdded.forEachIndexed { index, group ->
                        NotAddedRow(
                            group = group,
                            onAdd = { onAddDigits(group) },
                            showDivider = index > 0,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The form that adds an account or card, or changes one (decision 26): its name, whether it is a
 * bank account or a credit card, its bank, its last digits and, for a card, the days its
 * statement comes and its bill is due. SMS match an account at the same bank only, so the bank is
 * asked for too. Save waits until the form holds what the accounts table takes.
 */
@Composable
fun AccountFormScreen(
    form: AccountForm,
    onChange: (AccountForm) -> Unit,
    onSave: () -> Unit,
    onSetArchived: (Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
) {
    KanakkuScreen(
        modifier = modifier,
        topBar = {
            PushedTopBar(
                title = stringResource(
                    if (form.id == null) R.string.account_form_add_title else R.string.account_form_edit_title,
                ),
                onNavigate = onClose,
                navigation = TopBarNavigation.Close,
            )
        },
        snackbarHost = snackbarHost,
    ) { padding ->
        // verticalScroll lets the form scroll when the keyboard leaves it too little room.
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
        ) {
            KanakkuTextField(
                value = form.name,
                onValueChange = { onChange(form.copy(name = it)) },
                label = stringResource(R.string.account_form_name),
                modifier = Modifier.padding(start = 20.dp, top = 8.dp, end = 20.dp),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
            )
            SettingsSection(stringResource(R.string.account_form_type)) {
                // selectableGroup tells screen readers that these rows are one set of choices.
                Column(
                    Modifier
                        .padding(horizontal = 20.dp)
                        .selectableGroup(),
                ) {
                    FormAccountTypes.forEach { type ->
                        RadioRow(
                            text = accountTypeName(type),
                            selected = form.type == type,
                            onClick = { onChange(form.copy(type = type)) },
                        )
                    }
                }
            }
            SettingsSection(stringResource(R.string.account_form_bank)) {
                Column(
                    Modifier
                        .padding(horizontal = 20.dp)
                        .selectableGroup(),
                ) {
                    // `entries` lists an enum's values in the order they are written.
                    Bank.entries.forEach { bank ->
                        RadioRow(
                            text = bankName(bank),
                            selected = form.bank == bank,
                            onClick = { onChange(form.copy(bank = bank)) },
                        )
                    }
                }
            }
            val numberKeys = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done)
            KanakkuTextField(
                value = form.digits,
                onValueChange = { onChange(form.copy(digits = it)) },
                label = stringResource(R.string.account_form_digits),
                modifier = Modifier.padding(start = 20.dp, top = 20.dp, end = 20.dp),
                keyboardOptions = numberKeys,
                supportingText = stringResource(R.string.account_form_digits_hint),
            )
            if (form.cardDigits.isNotEmpty()) {
                Note(
                    stringResource(
                        R.string.account_form_debit_cards,
                        // map is inline, so its block may read strings; joinToString's may not.
                        form.cardDigits.map { digits -> maskedDigits(digits) }.joinToString(", "),
                    ),
                )
            }
            if (form.isCard) {
                KanakkuTextField(
                    value = form.statementDay,
                    onValueChange = { onChange(form.copy(statementDay = it)) },
                    label = stringResource(R.string.account_form_statement_day),
                    modifier = Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp),
                    keyboardOptions = numberKeys,
                    supportingText = stringResource(R.string.account_form_day_hint),
                )
                KanakkuTextField(
                    value = form.dueDay,
                    onValueChange = { onChange(form.copy(dueDay = it)) },
                    label = stringResource(R.string.account_form_due_day),
                    modifier = Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp),
                    keyboardOptions = numberKeys,
                    supportingText = stringResource(R.string.account_form_day_hint),
                )
            }
            PrimaryButton(
                text = stringResource(R.string.account_form_save),
                onClick = onSave,
                enabled = form.canSave,
                modifier = Modifier.padding(start = 20.dp, top = 24.dp, end = 20.dp),
            )
            // Only an account you have can be archived or brought back.
            if (form.id != null) {
                KanakkuTextButton(
                    text = stringResource(if (form.archived) R.string.accounts_restore else R.string.account_form_archive),
                    onClick = { onSetArchived(!form.archived) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, top = 4.dp, end = 20.dp),
                )
                Note(stringResource(R.string.account_form_archive_note))
            }
        }
    }
}

/** A short line in ink-2 between the gutters. */
@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = KanakkuType.secondary,
        color = KanakkuTheme.colors.ink2,
        modifier = Modifier.padding(start = 20.dp, top = 4.dp, end = 20.dp, bottom = 4.dp),
    )
}

/** "ICICI Bank ••7302", the bank alone, or null when the account has neither. */
@Composable
private fun accountSubtitle(account: YourAccount): String? {
    val bank = account.bank?.let { bankName(it) }
    val digits = account.digits
    return when {
        bank != null && digits != null -> stringResource(R.string.accounts_row_bank_digits, bank, digits)
        bank != null -> bank
        digits != null -> maskedDigits(digits)
        else -> null
    }
}

/** "••7302". */
@Composable
private fun maskedDigits(digits: String): String = stringResource(R.string.digits_masked, digits)

/** A bank or card tile. */
private fun accountGlyph(type: AccountType) =
    if (type == AccountType.CREDIT_CARD) KanakkuGlyphs.Card else KanakkuGlyphs.Bank

/** "Bank account" or "Credit card". */
@Composable
private fun accountTypeName(type: AccountType): String = stringResource(
    when (type) {
        AccountType.CREDIT_CARD -> R.string.account_type_card
        AccountType.BANK_ACCOUNT, AccountType.CASH -> R.string.account_type_bank
    },
)

/** Every value here is invented. */
private val PreviewAccounts = listOf(
    YourAccount(1, "ICICI savings", AccountType.BANK_ACCOUNT, Bank.ICICI, "7302", listOf("9142"), null, null, archived = false),
    YourAccount(2, "slice card", AccountType.CREDIT_CARD, Bank.SLICE, "6064", emptyList(), 5, 21, archived = false),
    YourAccount(3, "Old SBI", AccountType.BANK_ACCOUNT, Bank.SBI, "2649", emptyList(), null, null, archived = true),
)

@KanakkuScreenPreviews
@Composable
private fun AccountsAndCardsScreenPreview() {
    KanakkuTheme {
        AccountsAndCardsScreen(
            yours = PreviewAccounts,
            notAdded = listOf(
                NotAddedDigits(Bank.ICICI, Instrument.CREDIT_CARD, "5518", 12, NotAddedReason.NEVER_ADDED),
                NotAddedDigits(Bank.SBI, Instrument.BANK_ACCOUNT, "2649", 40, NotAddedReason.ARCHIVED),
                NotAddedDigits(Bank.FEDERAL, Instrument.DEBIT_CARD, "8831", 3, NotAddedReason.SEEN_TOO_RARELY),
            ),
            onBack = {},
            onAdd = {},
            onOpenAccount = {},
            onRestore = {},
            onAddDigits = {},
        )
    }
}

@KanakkuScreenPreviews
@Composable
private fun AccountFormScreenPreview() {
    KanakkuTheme {
        AccountFormScreen(
            form = AccountForm(
                id = 2,
                name = "slice card",
                type = AccountType.CREDIT_CARD,
                bank = Bank.SLICE,
                digits = "6064",
                statementDay = "5",
                dueDay = "21",
            ),
            onChange = {},
            onSave = {},
            onSetArchived = {},
            onClose = {},
        )
    }
}
