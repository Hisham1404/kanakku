package io.github.hisham1404.kanakku.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.ui.components.GlyphTile
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.KanakkuSnackbarHost
import io.github.hisham1404.kanakku.ui.components.KanakkuTextField
import io.github.hisham1404.kanakku.ui.components.NotAddedRow
import io.github.hisham1404.kanakku.ui.components.PinnedActions
import io.github.hisham1404.kanakku.ui.components.SaveFailedMessage
import io.github.hisham1404.kanakku.ui.components.SectionHeading
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.model.AccountKind
import io.github.hisham1404.kanakku.ui.model.AccountNameRow
import io.github.hisham1404.kanakku.ui.model.FoundHeadline
import io.github.hisham1404.kanakku.ui.model.NotAddedDigits
import io.github.hisham1404.kanakku.ui.model.NotAddedReason
import io.github.hisham1404.kanakku.ui.model.foundHeadline
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * Step 3 as the navigation shows it: reads [NameAccountsViewModel], saves on Continue, and calls
 * [onContinue] once the names are saved. A save that fails says so and keeps the names as typed
 * (decision 41).
 */
@Composable
fun NameAccountsRoute(
    viewModel: NameAccountsViewModel,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Turns the ViewModel's StateFlow into Compose state: the screen redraws when it changes.
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val notAdded by viewModel.notAdded.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val saveFailed by viewModel.saveFailed.collectAsStateWithLifecycle()
    // The queue of short messages at the bottom; remember keeps it between redraws.
    val snackbarHostState = remember { SnackbarHostState() }
    SaveFailedMessage(saveFailed, snackbarHostState, onShown = viewModel::clearSaveFailed)
    // LaunchedEffect runs its block when `saved` changes, after the screen has drawn: a side
    // effect kept out of drawing, like useEffect in React. The screen moves on here rather than
    // in the ViewModel, so a save that ends after the phone turned moves the screen shown now.
    LaunchedEffect(saved) {
        if (saved) {
            viewModel.onMovedOn()
            onContinue()
        }
    }
    // `?.let` runs the block only when accounts is not null, like optional chaining in JavaScript.
    val rows = accounts?.let { viewModel.rows(it) }
    NameAccountsScreen(
        rows = rows,
        onNameChange = viewModel::onNameChange,
        onContinue = { viewModel.save(accounts.orEmpty()) },
        modifier = modifier,
        notAdded = notAdded.orEmpty(),
        onAddDigits = viewModel::add,
        snackbarHost = { KanakkuSnackbarHost(snackbarHostState) },
    )
}

/**
 * Step 3 of 4 (the Onboarding3 board): what the read found, each with a field for a name you
 * will recognise, prefilled with Kanakku's suggestion. The list scrolls; Continue stays at the
 * bottom.
 *
 * It holds no state of its own: [NameAccountsRoute] passes the names in and gets every key press
 * back through [onNameChange], like a controlled input in React (state hoisting).
 *
 * Under the names, the digits SMS named that the read did not make into an account, with how
 * many messages named each and why, and Add (decision 43): their rows count nowhere until added.
 *
 * @param rows the accounts and cards, or null while they load.
 * @param notAdded the digits not added; empty while the stored SMS are read.
 */
@Composable
fun NameAccountsScreen(
    rows: List<AccountNameRow>?,
    onNameChange: (id: Long, name: String) -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    notAdded: List<NotAddedDigits> = emptyList(),
    onAddDigits: (NotAddedDigits) -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
) {
    OnboardingStep(
        step = 3,
        modifier = modifier,
        snackbarHost = snackbarHost,
        actions = {
            PinnedActions(
                primaryText = stringResource(R.string.onboarding_continue),
                onPrimary = onContinue,
                keepTextRow = true,
            )
        },
    ) {
        if (rows != null) {
            StepHeadline(foundHeadlineText(rows))
            StepBody(stringResource(R.string.onboarding_found_body))
            Column(
                // Each field adds 8 dp above its box for the label, so 24 dp here puts the first
                // box 32 dp under the line above, as on the board.
                modifier = Modifier.padding(top = 24.dp, bottom = 16.dp),
                // 12 dp between rows: with the 8 dp the label adds on top of each field, the
                // fields' boxes are 20 dp apart, as on the board.
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rows.forEachIndexed { index, row ->
                    AccountNameField(
                        row = row,
                        isLast = index == rows.lastIndex,
                        onNameChange = { name -> onNameChange(row.id, name) },
                    )
                }
            }
            if (notAdded.isNotEmpty()) {
                SectionHeading(stringResource(R.string.accounts_not_added))
                Text(
                    text = stringResource(R.string.accounts_not_added_body),
                    style = KanakkuType.secondary,
                    color = KanakkuTheme.colors.ink2,
                    modifier = Modifier.padding(start = 20.dp, top = 4.dp, end = 20.dp),
                )
                Column(Modifier.padding(top = 4.dp, bottom = 16.dp)) {
                    notAdded.forEachIndexed { index, group ->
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

/** "We found 6 accounts and cards", or only bank accounts, or only cards. */
@Composable
private fun foundHeadlineText(rows: List<AccountNameRow>): String {
    val count = rows.size
    val plural = when (foundHeadline(rows.map { it.kind })) {
        FoundHeadline.AccountsAndCards -> R.plurals.onboarding_found_both
        FoundHeadline.BankAccounts -> R.plurals.onboarding_found_banks
        FoundHeadline.Cards -> R.plurals.onboarding_found_cards
    }
    return pluralStringResource(plural, count, count)
}

/**
 * One account: its bank or card tile, then a field whose label is the full name. The tile lines
 * up with the field's box, which starts 8 dp below the field's top, under the label.
 *
 * The keyboard's action key goes to the next field, and closes the keyboard on the last one.
 */
@Composable
private fun AccountNameField(
    row: AccountNameRow,
    isLast: Boolean,
    onNameChange: (String) -> Unit,
) {
    // Modifiers apply in order, left to right, like CSS rules: full width, then the gutters.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
    ) {
        GlyphTile(
            glyph = if (row.kind == AccountKind.Bank) KanakkuGlyphs.Bank else KanakkuGlyphs.Card,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        KanakkuTextField(
            value = row.name,
            onValueChange = onNameChange,
            label = row.fullName,
            modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = if (isLast) ImeAction.Done else ImeAction.Next,
            ),
        )
    }
}

/** The Onboarding3 board. */
@KanakkuScreenPreviews
@Composable
private fun NameAccountsScreenPreview() {
    val rows = listOf(
        AccountNameRow(1, AccountKind.Bank, "ICICI Bank Savings ••7302", "ICICI savings"),
        AccountNameRow(2, AccountKind.Bank, "SBI Savings ••2649", "SBI savings"),
        AccountNameRow(3, AccountKind.Bank, "slice Savings ••8831", "slice savings"),
        AccountNameRow(4, AccountKind.Card, "ICICI Bank Credit Card ••5518", "ICICI card"),
        AccountNameRow(5, AccountKind.Card, "slice card ••6064", "slice card"),
        AccountNameRow(6, AccountKind.Card, "Edge+ card ••9142", "Edge+ card"),
    )
    KanakkuTheme {
        NameAccountsScreen(
            rows = rows,
            onNameChange = { _, _ -> },
            onContinue = {},
            notAdded = listOf(
                NotAddedDigits(Bank.FEDERAL, Instrument.DEBIT_CARD, "2649", 3, NotAddedReason.SEEN_TOO_RARELY),
            ),
        )
    }
}
