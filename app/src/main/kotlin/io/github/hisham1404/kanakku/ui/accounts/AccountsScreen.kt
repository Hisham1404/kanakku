package io.github.hisham1404.kanakku.ui.accounts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.components.AmountColumn
import io.github.hisham1404.kanakku.ui.components.CardAccountRow
import io.github.hisham1404.kanakku.ui.components.KanakkuListRow
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.KanakkuSnackbarHost
import io.github.hisham1404.kanakku.ui.components.LoadingState
import io.github.hisham1404.kanakku.ui.components.OverdueCardBlock
import io.github.hisham1404.kanakku.ui.components.SaveFailedMessage
import io.github.hisham1404.kanakku.ui.components.SectionHeading
import io.github.hisham1404.kanakku.ui.components.StatusText
import io.github.hisham1404.kanakku.ui.components.TabScreen
import io.github.hisham1404.kanakku.ui.components.TabTitleRow
import io.github.hisham1404.kanakku.ui.components.inlineMoney
import io.github.hisham1404.kanakku.ui.format.RUPEE
import io.github.hisham1404.kanakku.ui.format.formatForeign
import io.github.hisham1404.kanakku.ui.format.formatMoney
import io.github.hisham1404.kanakku.ui.format.shortDate
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.model.AccountsUiState
import io.github.hisham1404.kanakku.ui.model.CardAccountItem
import io.github.hisham1404.kanakku.ui.model.DisplayAmount
import io.github.hisham1404.kanakku.ui.model.LastBill
import io.github.hisham1404.kanakku.ui.model.MainTab
import io.github.hisham1404.kanakku.ui.model.SampleBankAccounts
import io.github.hisham1404.kanakku.ui.model.SampleCards
import io.github.hisham1404.kanakku.ui.model.buildAccountsUiState
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType
import java.time.LocalDate

/**
 * The Accounts tab as the navigation shows it: it reads [AccountsViewModel] and hands the state
 * to the stateless [AccountsScreen]. "Mark paid" marks the bill at once and offers Undo in a
 * short message (decision 21); a mark that cannot be saved says so instead (decision 41).
 */
@Composable
fun AccountsRoute(
    viewModel: AccountsViewModel,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The StateFlow becomes Compose state; `by` reads its current value.
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saveFailed by viewModel.saveFailed.collectAsStateWithLifecycle()
    val justPaid by viewModel.justPaid.collectAsStateWithLifecycle()
    // The queue of short messages at the bottom; remember keeps it between redraws.
    val snackbarHostState = remember { SnackbarHostState() }
    SaveFailedMessage(saveFailed, snackbarHostState, onShown = viewModel::clearSaveFailed)
    val markedPaid = stringResource(R.string.card_marked_paid)
    val undo = stringResource(R.string.undo)
    // Runs each time a bill is marked paid: the message waits for Undo, or for its time to end.
    LaunchedEffect(justPaid) {
        if (justPaid == null) return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = markedPaid,
            actionLabel = undo,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undoMarkPaid() else viewModel.undoOfferEnded()
    }
    AccountsScreen(
        state = state,
        onSelectTab = onSelectTab,
        // A card's or an account's own screen is not built yet.
        onOpenCard = {},
        onMarkPaid = viewModel::markPaid,
        onOpenBankAccount = {},
        modifier = modifier,
        snackbarHost = { KanakkuSnackbarHost(snackbarHostState) },
    )
}

/**
 * The Accounts tab (the Accounts board): what the cards owe and where each bill stands, then
 * the bank balances from each bank's latest SMS. An overdue bill is the only red on the screen.
 *
 * Stateless: it draws [state] and reports taps through the lambdas.
 *
 * @param state what to show, or null while the ledger loads (then a quiet "Loading").
 * @param snackbarHost where short messages show, such as "Bill marked paid" with Undo.
 */
@Composable
fun AccountsScreen(
    state: AccountsUiState?,
    onSelectTab: (MainTab) -> Unit,
    onOpenCard: (cardId: Long) -> Unit,
    onMarkPaid: (cardId: Long) -> Unit,
    onOpenBankAccount: (accountId: Long) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
) {
    TabScreen(
        selectedTab = MainTab.Accounts,
        onSelectTab = onSelectTab,
        modifier = modifier,
        topBar = { TabTitleRow(title = stringResource(R.string.tab_accounts)) },
        snackbarHost = snackbarHost,
    ) { padding ->
        if (state != null) {
            AccountsContent(
                state = state,
                contentPadding = padding,
                onOpenCard = onOpenCard,
                onMarkPaid = onMarkPaid,
                onOpenBankAccount = onOpenBankAccount,
            )
        } else {
            LoadingState(Modifier.padding(padding))
        }
    }
}

/** The two sections, spaced as on the Accounts board. */
@Composable
private fun AccountsContent(
    state: AccountsUiState,
    contentPadding: PaddingValues,
    onOpenCard: (cardId: Long) -> Unit,
    onMarkPaid: (cardId: Long) -> Unit,
    onOpenBankAccount: (accountId: Long) -> Unit,
) {
    // A few cards and accounts: a scrolling Column is enough, no lazy list needed.
    // Modifiers apply in order, like CSS rules: fill, scroll, then keep clear of the bars.
    // rememberScrollState keeps the scroll position across redraws.
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SectionHeading(
            text = stringResource(R.string.accounts_cards),
            modifier = Modifier.padding(top = 16.dp),
        )
        OwedTotal(
            totalPaise = state.totalOwedPaise,
            cardCount = state.cards.size,
            modifier = Modifier.padding(start = 20.dp, top = 4.dp, end = 20.dp),
        )
        Column(Modifier.padding(top = 16.dp)) {
            state.cards.forEachIndexed { index, card ->
                // The red band keeps 12 dp clear of whatever comes before or after it.
                val nextToBand = index > 0 && (card.isOverdue || state.cards[index - 1].isOverdue)
                val top = if (nextToBand) 12.dp else 0.dp
                if (card.isOverdue) {
                    OverdueCardBlock(
                        title = card.name,
                        owedPaise = card.owedPaise,
                        overdue = billFact(card),
                        onClick = { onOpenCard(card.cardId) },
                        actionLabel = stringResource(R.string.card_mark_paid),
                        actionDescription = stringResource(R.string.cd_card_mark_paid, card.name),
                        onAction = { onMarkPaid(card.cardId) },
                        factsBelow = listOf(unbilledFact(card)),
                        modifier = Modifier.padding(top = top),
                    )
                } else {
                    CardAccountRow(
                        title = card.name,
                        owedPaise = card.owedPaise,
                        facts = listOf(billFact(card), unbilledFact(card)),
                        onClick = { onOpenCard(card.cardId) },
                        showDivider = index > 0,
                        modifier = Modifier.padding(top = top),
                    )
                }
            }
        }
        SectionHeading(
            text = stringResource(R.string.accounts_banks),
            modifier = Modifier.padding(top = 20.dp),
        )
        Column(Modifier.padding(top = 4.dp)) {
            state.bankAccounts.forEachIndexed { index, account ->
                // No chevron: the balance ends at the right gutter, as amounts do everywhere.
                KanakkuListRow(
                    title = account.name,
                    subtitle = account.asOf?.let { stringResource(R.string.balance_as_of, it) }
                        ?: stringResource(R.string.balance_not_known),
                    onClick = { onOpenBankAccount(account.accountId) },
                    leadingGlyph = KanakkuGlyphs.Bank,
                    showDivider = index > 0,
                    trailing = { account.balancePaise?.let { AmountColumn(amount = DisplayAmount.Rupees(it)) } },
                )
            }
        }
        Text(
            text = stringResource(R.string.accounts_balances_note),
            style = KanakkuType.caption,
            color = KanakkuTheme.colors.ink2,
            modifier = Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 16.dp),
        )
    }
}

/**
 * "₹14,661.90 owed across 3 cards": the amount in ink and semibold, with a full-size ₹ because
 * it sits in running text, and the words in ink-2.
 */
@Composable
private fun OwedTotal(totalPaise: Long, cardCount: Int, modifier: Modifier = Modifier) {
    val colors = KanakkuTheme.colors
    val hidden = KanakkuTheme.hideAmounts
    val money = formatMoney(totalPaise, hidden = hidden)
    val words = pluralStringResource(R.plurals.accounts_owed_across, cardCount, cardCount)
    val spokenAmount = if (hidden) stringResource(R.string.amount_hidden) else money.text
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = colors.ink, fontWeight = FontWeight.SemiBold)) {
                append(money.sign + RUPEE + money.rupees)
                withStyle(SpanStyle(color = colors.ink2, fontWeight = FontWeight.Normal)) {
                    append(money.paise)
                }
            }
            append(" ")
            append(words)
        },
        // 16/22 regular, the same as Home's pace line.
        style = KanakkuType.paceLine,
        color = colors.ink2,
        modifier = modifier.clearAndSetSemantics { contentDescription = "$spokenAmount $words" },
    )
}

/**
 * A card's first fact, about its last bill: "₹4,310 due 21 Nov, 2 days overdue" in red, "Last
 * bill ₹21,540, paid 18 Nov", or "Awaiting statement on 28 Nov".
 */
@Composable
@ReadOnlyComposable
private fun billFact(card: CardAccountItem): StatusText = when (val bill = card.lastBill) {
    // LastBill is a sealed interface, so this `when` must cover each kind; the compiler checks.
    is LastBill.Due -> {
        val amount = inlineMoney(bill.amountPaise)
        val dueOn = bill.dueOn
        val days = card.daysOverdue?.toInt()
        when {
            // No due date in the SMS and no due day on the card.
            dueOn == null || days == null -> StatusText(
                text = stringResource(R.string.card_due_no_date, amount),
                glyph = KanakkuGlyphs.Clock,
            )
            days > 0 -> StatusText(
                text = stringResource(
                    R.string.card_due_overdue,
                    amount,
                    shortDate(dueOn),
                    pluralStringResource(R.plurals.days_overdue, days, days),
                ),
                glyph = KanakkuGlyphs.Alert,
                danger = true,
            )
            days == 0 -> StatusText(
                text = stringResource(R.string.card_due_today, amount),
                glyph = KanakkuGlyphs.Clock,
            )
            else -> StatusText(
                text = stringResource(R.string.card_due_on, amount, shortDate(dueOn)),
                glyph = KanakkuGlyphs.Clock,
            )
        }
    }
    is LastBill.Paid -> StatusText(
        text = stringResource(
            R.string.card_last_bill_paid,
            inlineMoney(bill.amountPaise),
            shortDate(bill.paidOn),
        ),
        glyph = KanakkuGlyphs.Check,
    )
    LastBill.Awaiting -> StatusText(
        text = card.nextStatementOn?.let { stringResource(R.string.card_awaiting_statement, shortDate(it)) }
            ?: stringResource(R.string.card_awaiting_statement_no_date),
        glyph = KanakkuGlyphs.Clock,
    )
}

/**
 * A card's spend since its last statement: "Unbilled ₹5,439.50, statement on 3 Dec", or with a
 * foreign amount, "Unbilled ₹0 and USD 15.00 not in ₹ yet".
 */
@Composable
@ReadOnlyComposable
private fun unbilledFact(card: CardAccountItem): StatusText {
    val unbilled = inlineMoney(card.unbilledPaise)
    val foreign = card.unbilledForeign
    val text = if (foreign != null) {
        stringResource(
            R.string.card_unbilled_with_foreign,
            unbilled,
            formatForeign(foreign.currencyCode, foreign.minorUnits, KanakkuTheme.hideAmounts),
        )
    } else {
        card.nextStatementOn?.let { stringResource(R.string.card_unbilled, unbilled, shortDate(it)) }
            ?: stringResource(R.string.card_unbilled_no_date, unbilled)
    }
    return StatusText(text = text, glyph = KanakkuGlyphs.Calendar)
}

@KanakkuScreenPreviews
@Composable
private fun AccountsScreenPreview() {
    KanakkuTheme {
        AccountsScreen(
            state = buildAccountsUiState(
                cards = SampleCards,
                bankAccounts = SampleBankAccounts,
                today = LocalDate.of(2026, 11, 23),
            ),
            onSelectTab = {},
            onOpenCard = {},
            onMarkPaid = {},
            onOpenBankAccount = {},
        )
    }
}
