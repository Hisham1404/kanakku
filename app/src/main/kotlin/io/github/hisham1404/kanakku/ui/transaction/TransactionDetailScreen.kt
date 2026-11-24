package io.github.hisham1404.kanakku.ui.transaction

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.components.ActionRow
import io.github.hisham1404.kanakku.ui.components.CategoryPickerSheet
import io.github.hisham1404.kanakku.ui.components.DetailAmount
import io.github.hisham1404.kanakku.ui.components.GlyphTile
import io.github.hisham1404.kanakku.ui.components.Hairline
import io.github.hisham1404.kanakku.ui.components.KanakkuIconButton
import io.github.hisham1404.kanakku.ui.components.KanakkuScreen
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.KanakkuSwitch
import io.github.hisham1404.kanakku.ui.components.KanakkuTextButton
import io.github.hisham1404.kanakku.ui.components.OriginalSmsWell
import io.github.hisham1404.kanakku.ui.components.PushedTopBar
import io.github.hisham1404.kanakku.ui.components.SectionHeading
import io.github.hisham1404.kanakku.ui.components.negativeMargin
import io.github.hisham1404.kanakku.ui.format.formatForeign
import io.github.hisham1404.kanakku.ui.format.shortDate
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.icons.glyph
import io.github.hisham1404.kanakku.ui.model.Category
import io.github.hisham1404.kanakku.ui.model.CategoryReason
import io.github.hisham1404.kanakku.ui.model.LedgerTransaction
import io.github.hisham1404.kanakku.ui.model.SampleTransactions
import io.github.hisham1404.kanakku.ui.model.SpendCounting
import io.github.hisham1404.kanakku.ui.model.TransactionDetailUiState
import io.github.hisham1404.kanakku.ui.model.TransactionKind
import io.github.hisham1404.kanakku.ui.model.buildTransactionDetailUiState
import io.github.hisham1404.kanakku.ui.model.displayAmount
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType
import java.time.YearMonth

/** The 40 dp glyph slot plus the 14 dp gap: where the category block's words start. */
private val BlockTextStart = KanakkuSizes.tile + KanakkuSizes.tileGap

/**
 * One transaction as the navigation shows it: it reads [TransactionDetailViewModel] and hands
 * the state and the events to the stateless [TransactionDetailScreen].
 */
@Composable
fun TransactionDetailRoute(
    viewModel: TransactionDetailViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // collectAsStateWithLifecycle turns the StateFlow into Compose state; `by` reads its value.
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TransactionDetailScreen(
        state = state,
        onBack = onBack,
        onSetCounted = viewModel::setCountedInSpend,
        onChangeCategory = viewModel::changeCategory,
        // The menu and these three actions have no design yet, so they do nothing for now.
        onMoreOptions = {},
        onMarkAsTransfer = {},
        onSplit = {},
        onAddNote = {},
        modifier = modifier,
    )
}

/**
 * One transaction (the TransactionDetail boards): what, how much, when and from where; its
 * category and the reason it was chosen; whether it counts in the month's spend; the original
 * SMS it was read from; and actions on it.
 *
 * Stateless apart from whether the category sheet is open: the caller owns the data.
 *
 * @param state the transaction, or null while the ledger loads (only the top bar shows).
 * @param onSetCounted the "Counted in November spend" switch.
 * @param onChangeCategory a category picked from the sheet that "Change" opens.
 */
@Composable
fun TransactionDetailScreen(
    state: TransactionDetailUiState?,
    onBack: () -> Unit,
    onSetCounted: (Boolean) -> Unit,
    onChangeCategory: (Category) -> Unit,
    onMoreOptions: () -> Unit,
    onMarkAsTransfer: () -> Unit,
    onSplit: () -> Unit,
    onAddNote: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Whether the category sheet is open. rememberSaveable keeps it when the phone turns.
    var choosingCategory by rememberSaveable { mutableStateOf(false) }
    KanakkuScreen(
        modifier = modifier,
        topBar = {
            PushedTopBar(title = null, onNavigate = onBack) {
                KanakkuIconButton(
                    glyph = KanakkuGlyphs.MoreVertical,
                    contentDescription = stringResource(R.string.cd_more_options),
                    onClick = onMoreOptions,
                    modifier = Modifier.padding(end = 4.dp),
                )
            }
        },
    ) { padding ->
        if (state != null) {
            DetailContent(
                state = state,
                padding = padding,
                onSetCounted = onSetCounted,
                onChangeCategory = { choosingCategory = true },
                onMarkAsTransfer = onMarkAsTransfer,
                onSplit = onSplit,
                onAddNote = onAddNote,
            )
        }
    }
    if (choosingCategory && state != null) {
        CategoryPickerSheet(
            selected = state.transaction.category,
            onPick = onChangeCategory,
            onDismissRequest = { choosingCategory = false },
        )
    }
}

@Composable
private fun DetailContent(
    state: TransactionDetailUiState,
    padding: PaddingValues,
    onSetCounted: (Boolean) -> Unit,
    onChangeCategory: () -> Unit,
    onMarkAsTransfer: () -> Unit,
    onSplit: () -> Unit,
    onAddNote: () -> Unit,
) {
    val transaction = state.transaction
    // verticalScroll lets the column scroll when it is taller than the screen, like
    // overflow-y: auto. The bottom padding sits inside the scroll, so the last row can rise
    // above the gesture area.
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = padding.calculateTopPadding())
            .verticalScroll(rememberScrollState())
            .padding(bottom = padding.calculateBottomPadding() + 16.dp),
    ) {
        Header(state)
        CategoryBlock(
            state = state,
            onSetCounted = onSetCounted,
            onChangeCategory = onChangeCategory,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp),
        )
        SectionHeading(
            text = stringResource(R.string.original_sms),
            modifier = Modifier.padding(top = 20.dp),
        )
        OriginalSmsWell(
            sms = transaction.sms,
            timeText = state.smsTimeText,
            modifier = Modifier.padding(top = 12.dp),
        )
        Column(Modifier.padding(top = 8.dp)) {
            // Marking as a transfer and splitting only make sense for spend.
            val isSpend = transaction.kind == TransactionKind.Spend
            if (isSpend) {
                ActionRow(
                    glyph = KanakkuGlyphs.Transfer,
                    text = stringResource(R.string.detail_mark_as_transfer),
                    onClick = onMarkAsTransfer,
                )
                ActionRow(
                    glyph = KanakkuGlyphs.Split,
                    text = stringResource(R.string.detail_split),
                    onClick = onSplit,
                    showDivider = true,
                )
            }
            ActionRow(
                glyph = KanakkuGlyphs.Plus,
                text = stringResource(R.string.detail_add_note),
                onClick = onAddNote,
                showDivider = isSpend,
            )
        }
    }
}

/** The 56 dp tile, the merchant, the amount, and when and from which account. */
@Composable
private fun Header(state: TransactionDetailUiState) {
    val transaction = state.transaction
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp)) {
        GlyphTile(glyph = transaction.category.glyph, large = true)
        Text(
            text = transaction.title,
            style = KanakkuType.headline,
            color = KanakkuTheme.colors.ink,
            modifier = Modifier
                .padding(top = 16.dp)
                .semantics { heading() },
        )
        DetailAmount(amount = transaction.displayAmount(), modifier = Modifier.padding(top = 4.dp))
        Text(
            text = "${state.dateTimeText}\n${transaction.accountName}",
            style = KanakkuType.body,
            color = KanakkuTheme.colors.ink2,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/**
 * The block between two hairlines: the category with "Change" and the reason it was chosen,
 * then whether it counts in the month's spend.
 */
@Composable
private fun CategoryBlock(
    state: TransactionDetailUiState,
    onSetCounted: (Boolean) -> Unit,
    onChangeCategory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KanakkuTheme.colors
    val transaction = state.transaction
    Column(modifier.fillMaxWidth()) {
        Hairline(start = 0.dp, end = 0.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
        ) {
            // The glyph sits in a 40 dp slot, centred on the category's first line.
            Box(Modifier.size(width = KanakkuSizes.tile, height = 22.dp), contentAlignment = Alignment.Center) {
                KanakkuIcon(transaction.category.glyph, size = 20.dp, tint = colors.ink)
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = transaction.category.label,
                        style = KanakkuType.rowTitle,
                        color = colors.ink,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.canChangeCategory) {
                        // A 48 dp button on a 22 dp line: it spills 13 dp above and below, and
                        // 12 dp to the right so its word ends at the gutter, as on the board.
                        KanakkuTextButton(
                            text = stringResource(R.string.detail_change),
                            onClick = onChangeCategory,
                            contentDescription = stringResource(R.string.cd_change_category),
                            modifier = Modifier.negativeMargin(horizontal = 12.dp, vertical = 13.dp),
                        )
                    }
                }
                Text(
                    text = reasonText(transaction),
                    style = KanakkuType.body,
                    color = colors.ink2,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        CountingRow(state = state, onSetCounted = onSetCounted)
        Hairline(start = 0.dp, end = 0.dp)
    }
}

/**
 * "Counted in November spend" with its switch for spend and refunds; for other money, why it
 * is not counted. An inset hairline sits above it, in line with the words.
 */
@Composable
private fun CountingRow(state: TransactionDetailUiState, onSetCounted: (Boolean) -> Unit) {
    val colors = KanakkuTheme.colors
    Box(Modifier.fillMaxWidth()) {
        when (val counting = state.counting) {
            is SpendCounting.YourChoice -> Row(
                // The whole row is the switch: a tap anywhere on it flips it.
                modifier = Modifier
                    .fillMaxWidth()
                    .height(KanakkuSizes.rowOneLine)
                    .toggleable(
                        value = counting.counted,
                        role = Role.Switch,
                        onValueChange = onSetCounted,
                    )
                    .padding(start = BlockTextStart),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
            ) {
                Text(
                    text = stringResource(R.string.detail_counted_in, state.monthName),
                    style = KanakkuType.rowTitle,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                KanakkuSwitch(checked = counting.counted, onCheckedChange = null)
            }
            SpendCounting.NotSpend, SpendCounting.NoRupeeAmount -> Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = KanakkuSizes.rowTwoLine)
                    .padding(start = BlockTextStart, top = 12.dp, bottom = 12.dp),
            ) {
                Text(
                    text = stringResource(R.string.detail_not_counted_in, state.monthName),
                    style = KanakkuType.rowTitle,
                    color = colors.ink,
                )
                Text(
                    text = notCountedText(state),
                    style = KanakkuType.secondary,
                    color = colors.ink2,
                )
            }
        }
        Hairline(Modifier.align(Alignment.TopStart), start = BlockTextStart, end = 0.dp)
    }
}

/** Why the category was chosen, in plain words: the heart of "show the working". */
@Composable
private fun reasonText(transaction: LedgerTransaction): String {
    val title = transaction.title
    val category = transaction.category.label
    // A `when` over a sealed interface must cover every reason; the compiler checks.
    return when (val reason = transaction.reason) {
        is CategoryReason.YourRule -> stringResource(R.string.reason_your_rule, reason.rule)
        is CategoryReason.YourEarlierChoice -> {
            val lastMonth = YearMonth.from(transaction.dateTime).minusMonths(1)
            if (YearMonth.from(reason.chosenOn) == lastMonth) {
                stringResource(R.string.reason_your_choice_last_month, title, category)
            } else {
                stringResource(R.string.reason_your_choice_on, title, category, shortDate(reason.chosenOn))
            }
        }
        CategoryReason.MerchantList -> stringResource(R.string.reason_merchant_list, title, category)
        is CategoryReason.SimilarName ->
            stringResource(R.string.reason_similar_name, category, reason.percent)
        is CategoryReason.ModelGuess -> stringResource(R.string.reason_model_guess, reason.percent)
        CategoryReason.PaymentToPerson -> stringResource(R.string.reason_payment_to_person)
        CategoryReason.NoMatch -> stringResource(R.string.reason_no_match)
        CategoryReason.ChosenByYou -> stringResource(R.string.reason_chosen_by_you)
    }
}

/** Why money that is not spend is left out: its kind, or a missing rupee amount. */
@Composable
private fun notCountedText(state: TransactionDetailUiState): String {
    val transaction = state.transaction
    val foreign = transaction.foreign
    if (state.counting == SpendCounting.NoRupeeAmount && foreign != null) {
        val amount = formatForeign(foreign.currencyCode, foreign.minorUnits, KanakkuTheme.hideAmounts)
        return stringResource(R.string.kind_no_rupee_amount, amount)
    }
    val linked = transaction.linkedAccountLabel
    return when (transaction.kind) {
        TransactionKind.Income -> stringResource(R.string.kind_income)
        TransactionKind.SelfTransfer -> if (linked != null) {
            stringResource(R.string.kind_self_transfer_to, linked)
        } else {
            stringResource(R.string.kind_self_transfer)
        }
        TransactionKind.CardBill -> if (linked != null) {
            stringResource(R.string.kind_card_bill_for, linked)
        } else {
            stringResource(R.string.kind_card_bill)
        }
        TransactionKind.Investment -> stringResource(R.string.kind_investment)
        // Spend and refunds have the switch instead of this line.
        TransactionKind.Spend, TransactionKind.Refund -> ""
    }
}

/** Riverside Cafe, the board's example. */
@KanakkuScreenPreviews
@Composable
private fun TransactionDetailPreview() {
    KanakkuTheme {
        TransactionDetailScreen(
            state = buildTransactionDetailUiState(SampleTransactions.single { it.id == 7L }),
            onBack = {},
            onSetCounted = {},
            onChangeCategory = {},
            onMoreOptions = {},
            onMarkAsTransfer = {},
            onSplit = {},
            onAddNote = {},
        )
    }
}

/** A self-transfer: not counted, and why. */
@KanakkuScreenPreviews
@Composable
private fun TransactionDetailTransferPreview() {
    KanakkuTheme {
        TransactionDetailScreen(
            state = buildTransactionDetailUiState(SampleTransactions.single { it.id == 16L }),
            onBack = {},
            onSetCounted = {},
            onChangeCategory = {},
            onMoreOptions = {},
            onMarkAsTransfer = {},
            onSplit = {},
            onAddNote = {},
        )
    }
}
