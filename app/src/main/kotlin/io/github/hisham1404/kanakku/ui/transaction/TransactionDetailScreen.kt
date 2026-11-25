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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.Category
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.ui.components.ActionRow
import io.github.hisham1404.kanakku.ui.components.CategoryChipGrid
import io.github.hisham1404.kanakku.ui.components.CheckboxRow
import io.github.hisham1404.kanakku.ui.components.DetailAmount
import io.github.hisham1404.kanakku.ui.components.GlyphTile
import io.github.hisham1404.kanakku.ui.components.Hairline
import io.github.hisham1404.kanakku.ui.components.KanakkuBottomSheet
import io.github.hisham1404.kanakku.ui.components.KanakkuIconButton
import io.github.hisham1404.kanakku.ui.components.KanakkuScreen
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.KanakkuSnackbarHost
import io.github.hisham1404.kanakku.ui.components.KanakkuSwitch
import io.github.hisham1404.kanakku.ui.components.KanakkuTextButton
import io.github.hisham1404.kanakku.ui.components.LoadingState
import io.github.hisham1404.kanakku.ui.components.OriginalSmsWell
import io.github.hisham1404.kanakku.ui.components.PrimaryButton
import io.github.hisham1404.kanakku.ui.components.PushedTopBar
import io.github.hisham1404.kanakku.ui.components.SaveFailedMessage
import io.github.hisham1404.kanakku.ui.components.SectionHeading
import io.github.hisham1404.kanakku.ui.components.SheetTitle
import io.github.hisham1404.kanakku.ui.components.categoryText
import io.github.hisham1404.kanakku.ui.components.negativeMargin
import io.github.hisham1404.kanakku.ui.format.formatForeign
import io.github.hisham1404.kanakku.ui.format.shortDate
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.icons.glyph
import io.github.hisham1404.kanakku.ui.model.CategoryReason
import io.github.hisham1404.kanakku.ui.model.LedgerTransaction
import io.github.hisham1404.kanakku.ui.model.SampleTransactions
import io.github.hisham1404.kanakku.ui.model.SpendCounting
import io.github.hisham1404.kanakku.ui.model.TransactionDetailUiState
import io.github.hisham1404.kanakku.ui.model.buildTransactionDetailUiState
import io.github.hisham1404.kanakku.ui.model.categoryLabel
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
    val saveFailed by viewModel.saveFailed.collectAsStateWithLifecycle()
    // The queue of short messages at the bottom; remember keeps it between redraws.
    val snackbarHostState = remember { SnackbarHostState() }
    SaveFailedMessage(saveFailed, snackbarHostState, onShown = viewModel::clearSaveFailed)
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
        snackbarHost = { KanakkuSnackbarHost(snackbarHostState) },
    )
}

/**
 * One transaction (the TransactionDetail boards): what, how much, when and from where; its
 * category and the reason it was chosen; whether it counts in the month's spend; the original
 * SMS it was read from; and actions on it.
 *
 * Stateless apart from whether the category sheet is open: the caller owns the data.
 *
 * @param state the transaction, or null while the ledger loads (the top bar and a quiet
 * "Loading" show).
 * @param onSetCounted the "Counted in November spend" switch.
 * @param onChangeCategory a category saved from the sheet that "Change" opens, and whether to
 * always put this merchant there ("Always put X in Y", decision 22).
 * @param snackbarHost where short messages show, such as a change that could not be saved.
 */
@Composable
fun TransactionDetailScreen(
    state: TransactionDetailUiState?,
    onBack: () -> Unit,
    onSetCounted: (Boolean) -> Unit,
    onChangeCategory: (category: Category, always: Boolean) -> Unit,
    onMoreOptions: () -> Unit,
    onMarkAsTransfer: () -> Unit,
    onSplit: () -> Unit,
    onAddNote: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
) {
    // Whether the category sheet is open. rememberSaveable keeps it when the phone turns.
    var choosingCategory by rememberSaveable { mutableStateOf(false) }
    KanakkuScreen(
        modifier = modifier,
        snackbarHost = snackbarHost,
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
        } else {
            LoadingState(Modifier.padding(padding))
        }
    }
    if (choosingCategory && state != null) {
        ChangeCategorySheet(
            merchant = state.transaction.title,
            categories = state.categories,
            current = state.transaction.category,
            canRemember = state.canRemember,
            onSave = onChangeCategory,
            onDismissRequest = { choosingCategory = false },
        )
    }
}

/**
 * The sheet "Change" opens (decision 22): pick a category, then Save. With a merchant to
 * remember, "Always put X in Y" shows under the chips, as on Review: ticked, every payment to
 * this merchant goes there from now on. A tap on a chip only picks it, so the box can be ticked
 * before saving.
 *
 * @param current the transaction's category now, picked when the sheet opens.
 */
@Composable
private fun ChangeCategorySheet(
    merchant: String,
    categories: List<Category>,
    current: Category?,
    canRemember: Boolean,
    onSave: (category: Category, always: Boolean) -> Unit,
    onDismissRequest: () -> Unit,
) {
    // What is picked and ticked lives only while the sheet is open. rememberSaveable keeps both
    // when the phone turns; it saves the category's key, a plain string.
    var pickedKey by rememberSaveable { mutableStateOf(current?.key) }
    var always by rememberSaveable { mutableStateOf(false) }
    val picked = categories.firstOrNull { it.key == pickedKey }
    KanakkuBottomSheet(onDismissRequest = onDismissRequest) { close ->
        SheetTitle(stringResource(R.string.category_sheet_title))
        CategoryChipGrid(
            categories = categories,
            selected = picked,
            onSelect = { pickedKey = it.key },
            modifier = Modifier.padding(top = 4.dp),
        )
        if (canRemember && picked != null) {
            CheckboxRow(
                text = stringResource(R.string.review_always_put, merchant, picked.name),
                checked = always,
                onCheckedChange = { always = it },
                // The row brings its own 20 dp gutter; the sheet has one already.
                modifier = Modifier
                    .padding(top = 4.dp)
                    .negativeMargin(horizontal = 20.dp),
            )
        }
        PrimaryButton(
            text = stringResource(R.string.detail_save_category),
            onClick = {
                if (picked != null) {
                    onSave(picked, always)
                    close()
                }
            },
            // Nothing to save until the category or the box changes.
            enabled = picked != null && (picked.key != current?.key || always),
            modifier = Modifier.padding(top = 12.dp),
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
            // Marking as a transfer and splitting only make sense for money that went out as spend.
            val isSpend = state.offersSpendActions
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
        GlyphTile(glyph = transaction.categoryLabel.glyph, large = true)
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
                KanakkuIcon(transaction.categoryLabel.glyph, size = 20.dp, tint = colors.ink)
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = categoryText(transaction.categoryLabel),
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
                val reason = reasonText(transaction)
                if (reason.isNotEmpty()) {
                    Text(
                        text = reason,
                        style = KanakkuType.body,
                        color = colors.ink2,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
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

/**
 * Why the category was chosen, in plain words: the heart of "show the working". A kind that gets
 * no category has no category reason, so it says why it has its kind, in the ledger's words.
 */
@Composable
private fun reasonText(transaction: LedgerTransaction): String {
    val title = transaction.title
    val category = categoryText(transaction.categoryLabel)
    // A `when` over a sealed interface must cover every reason; the compiler checks.
    return when (val reason = transaction.reason) {
        null -> transaction.kindReason
        is CategoryReason.YourRule -> stringResource(R.string.reason_your_rule, reason.rule)
        is CategoryReason.YourEarlierChoice -> {
            val chosenOn = reason.chosenOn
            val lastMonth = YearMonth.from(transaction.dateTime).minusMonths(1)
            when {
                chosenOn == null -> stringResource(R.string.reason_your_choice, title, category)
                YearMonth.from(chosenOn) == lastMonth ->
                    stringResource(R.string.reason_your_choice_last_month, title, category)
                else -> stringResource(R.string.reason_your_choice_on, title, category, shortDate(chosenOn))
            }
        }
        CategoryReason.MerchantList -> stringResource(R.string.reason_merchant_list, title, category)
        is CategoryReason.SimilarName ->
            stringResource(R.string.reason_similar_name, category, reason.percent)
        is CategoryReason.ModelGuess -> stringResource(R.string.reason_model_guess, reason.percent)
        CategoryReason.PaymentToPerson -> stringResource(R.string.reason_payment_to_person)
        CategoryReason.NoMatch -> stringResource(R.string.reason_no_match)
        CategoryReason.ChosenByYou -> stringResource(R.string.reason_chosen_by_you)
        // Only a fee and a cash withdrawal take their category from their kind.
        CategoryReason.ByKind -> when (transaction.kind) {
            Kind.FEE -> stringResource(R.string.reason_kind_fee, category)
            Kind.CASH_WITHDRAWAL -> stringResource(R.string.reason_kind_cash, category)
            Kind.SPEND, Kind.REFUND, Kind.INCOME, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT ->
                stringResource(R.string.reason_kind_other)
        }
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
        Kind.INCOME -> stringResource(R.string.kind_income)
        Kind.SELF_TRANSFER -> if (linked != null) {
            stringResource(R.string.kind_self_transfer_to, linked)
        } else {
            stringResource(R.string.kind_self_transfer)
        }
        Kind.CARD_PAYMENT -> if (linked != null) {
            stringResource(R.string.kind_card_bill_for, linked)
        } else {
            stringResource(R.string.kind_card_bill)
        }
        Kind.INVESTMENT -> stringResource(R.string.kind_investment)
        // The kinds that can count as spend have the switch instead of this line.
        Kind.SPEND, Kind.FEE, Kind.CASH_WITHDRAWAL, Kind.REFUND -> ""
    }
}

/** Riverside Cafe, the board's example. */
@KanakkuScreenPreviews
@Composable
private fun TransactionDetailPreview() {
    KanakkuTheme {
        TransactionDetailScreen(
            state = buildTransactionDetailUiState(SampleTransactions.single { it.id == 7L }, Categories.DEFAULT),
            onBack = {},
            onSetCounted = {},
            onChangeCategory = { _, _ -> },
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
            state = buildTransactionDetailUiState(SampleTransactions.single { it.id == 16L }, Categories.DEFAULT),
            onBack = {},
            onSetCounted = {},
            onChangeCategory = { _, _ -> },
            onMoreOptions = {},
            onMarkAsTransfer = {},
            onSplit = {},
            onAddNote = {},
        )
    }
}
