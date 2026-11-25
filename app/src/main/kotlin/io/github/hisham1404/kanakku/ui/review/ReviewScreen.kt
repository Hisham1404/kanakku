package io.github.hisham1404.kanakku.ui.review

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.Category
import io.github.hisham1404.kanakku.ui.components.CategoryChipGrid
import io.github.hisham1404.kanakku.ui.components.CategoryPickerSheet
import io.github.hisham1404.kanakku.ui.components.CheckboxRow
import io.github.hisham1404.kanakku.ui.components.DetailAmount
import io.github.hisham1404.kanakku.ui.components.EmptyState
import io.github.hisham1404.kanakku.ui.components.GlyphTile
import io.github.hisham1404.kanakku.ui.components.Hairline
import io.github.hisham1404.kanakku.ui.components.KanakkuScreen
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.KanakkuSnackbarHost
import io.github.hisham1404.kanakku.ui.components.KanakkuTextButton
import io.github.hisham1404.kanakku.ui.components.LoadingState
import io.github.hisham1404.kanakku.ui.components.MoreChip
import io.github.hisham1404.kanakku.ui.components.OriginalSmsWell
import io.github.hisham1404.kanakku.ui.components.PrimaryButton
import io.github.hisham1404.kanakku.ui.components.PushedTopBar
import io.github.hisham1404.kanakku.ui.components.SaveFailedMessage
import io.github.hisham1404.kanakku.ui.components.TopBarCaption
import io.github.hisham1404.kanakku.ui.components.TopBarNavigation
import io.github.hisham1404.kanakku.ui.components.categoryText
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.icons.glyph
import io.github.hisham1404.kanakku.ui.model.CategoryReason
import io.github.hisham1404.kanakku.ui.model.ReviewItem
import io.github.hisham1404.kanakku.ui.model.ReviewSession
import io.github.hisham1404.kanakku.ui.model.ReviewUiState
import io.github.hisham1404.kanakku.ui.model.SampleTransactions
import io.github.hisham1404.kanakku.ui.model.buildReviewUiState
import io.github.hisham1404.kanakku.ui.model.categoryLabel
import io.github.hisham1404.kanakku.ui.model.displayAmount
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType
import java.time.LocalDate

/**
 * The review inbox as the navigation shows it: it reads [ReviewViewModel] and hands the state
 * and the events to the stateless [ReviewScreen].
 */
@Composable
fun ReviewRoute(
    viewModel: ReviewViewModel,
    onClose: () -> Unit,
    onBackToHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saveFailed by viewModel.saveFailed.collectAsStateWithLifecycle()
    // The queue of short messages at the bottom; remember keeps it between redraws.
    val snackbarHostState = remember { SnackbarHostState() }
    SaveFailedMessage(saveFailed, snackbarHostState, onShown = viewModel::clearSaveFailed)
    ReviewScreen(
        state = state,
        onClose = onClose,
        onSelectCategory = viewModel::selectCategory,
        onRememberChange = viewModel::setRemember,
        onConfirm = viewModel::confirm,
        onSkip = viewModel::skip,
        onBackToHome = onBackToHome,
        modifier = modifier,
        snackbarHost = { KanakkuSnackbarHost(snackbarHostState) },
    )
}

/**
 * The review inbox, one question at a time (the Review board): the transaction, Kanakku's
 * suggestion and why, category chips, "Always put … in …", Confirm and "Skip for now", and the
 * original SMS folded away under them. When the pass ends it shows the ReviewDone board in
 * place: "All caught up", or "Done for now" when some were skipped.
 *
 * Every payment to one merchant is one question (decision 18): the newest shows, a line says how
 * many the answer files, and Confirm files them all. "Always" shows only when there is a
 * merchant to remember.
 *
 * Stateless apart from two open-or-closed flags (the category sheet, the SMS).
 *
 * @param state what to show, or null while the ledger loads (then a quiet "Loading").
 * @param snackbarHost where short messages show, such as a change that could not be saved.
 */
@Composable
fun ReviewScreen(
    state: ReviewUiState?,
    onClose: () -> Unit,
    onSelectCategory: (Category) -> Unit,
    onRememberChange: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onSkip: () -> Unit,
    onBackToHome: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
) {
    // Whether "More" has the category sheet open. rememberSaveable keeps it when the phone turns.
    var choosingCategory by rememberSaveable { mutableStateOf(false) }
    KanakkuScreen(
        modifier = modifier,
        snackbarHost = snackbarHost,
        topBar = {
            PushedTopBar(
                title = stringResource(R.string.review_title),
                onNavigate = onClose,
                navigation = TopBarNavigation.Close,
            ) {
                if (state is ReviewUiState.Reviewing) {
                    TopBarCaption(stringResource(R.string.review_position, state.position, state.total))
                }
            }
        },
    ) { padding ->
        when (state) {
            null -> LoadingState(Modifier.padding(padding))
            is ReviewUiState.Reviewing -> ReviewContent(
                state = state,
                padding = padding,
                onSelectCategory = onSelectCategory,
                onMore = { choosingCategory = true },
                onRememberChange = onRememberChange,
                onConfirm = onConfirm,
                onSkip = onSkip,
            )
            ReviewUiState.AllCaughtUp -> ReviewDone(
                title = stringResource(R.string.review_done_title),
                body = stringResource(R.string.review_done_body),
                padding = padding,
                onBackToHome = onBackToHome,
            )
            is ReviewUiState.LeftForLater -> ReviewDone(
                title = stringResource(R.string.review_later_title),
                body = pluralStringResource(R.plurals.review_later_body, state.skipped, state.skipped),
                padding = padding,
                onBackToHome = onBackToHome,
            )
        }
    }
    if (choosingCategory && state is ReviewUiState.Reviewing) {
        CategoryPickerSheet(
            categories = state.allCategories,
            selected = state.selected,
            onPick = onSelectCategory,
            onDismissRequest = { choosingCategory = false },
        )
    }
}

@Composable
private fun ReviewContent(
    state: ReviewUiState.Reviewing,
    padding: PaddingValues,
    onSelectCategory: (Category) -> Unit,
    onMore: () -> Unit,
    onRememberChange: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onSkip: () -> Unit,
) {
    val item = state.item
    val transaction = item.transaction
    // The SMS row opens in place. Keyed on the transaction, so the next one starts closed.
    var smsOpen by rememberSaveable(transaction.id) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = padding.calculateTopPadding())
            .verticalScroll(rememberScrollState())
            .padding(bottom = padding.calculateBottomPadding() + 16.dp),
    ) {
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
                text = item.details,
                style = KanakkuType.body,
                color = KanakkuTheme.colors.ink2,
                modifier = Modifier.padding(top = 8.dp),
            )
            // More than one payment to this merchant: one answer files them all (decision 18).
            if (state.ids.size > 1) {
                Text(
                    text = pluralStringResource(
                        R.plurals.review_group_note,
                        state.ids.size,
                        state.ids.size,
                        transaction.title,
                    ),
                    style = KanakkuType.body,
                    color = KanakkuTheme.colors.ink2,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Suggestion(item, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp))
        // Chips take 8 dp more above than they show, so 8 dp here puts the pills 16 dp down.
        CategoryChipGrid(
            categories = state.chips,
            selected = state.selected,
            onSelect = onSelectCategory,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
            maxPerRow = 3,
        ) {
            MoreChip(label = stringResource(R.string.category_more), onClick = onMore)
        }
        val selected = state.selected
        // "Always" remembers a merchant or UPI ID; a row with neither has nothing to remember.
        if (selected != null && state.canRemember) {
            CheckboxRow(
                text = stringResource(R.string.review_always_put, transaction.title, selected.name),
                checked = state.remember,
                onCheckedChange = onRememberChange,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp)) {
            PrimaryButton(
                text = stringResource(R.string.review_confirm),
                onClick = onConfirm,
                enabled = state.canConfirm,
            )
            KanakkuTextButton(
                text = stringResource(R.string.review_skip),
                onClick = onSkip,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            )
        }
        SmsToggleRow(
            open = smsOpen,
            onToggle = { smsOpen = !smsOpen },
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp),
        )
        if (smsOpen) {
            OriginalSmsWell(
                sms = transaction.sms,
                timeText = item.smsTimeText,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

/** "Looks like Groceries" and why, under a hairline. */
@Composable
private fun Suggestion(item: ReviewItem, modifier: Modifier = Modifier) {
    val suggestion = item.suggestion
    val heading = if (suggestion != null) {
        stringResource(R.string.review_looks_like, suggestion.name)
    } else {
        stringResource(R.string.review_no_guess)
    }
    // `when` names every reason, so a new reason must choose its words here.
    val why = when (item.transaction.reason) {
        is CategoryReason.SimilarName ->
            stringResource(R.string.review_why_similar, categoryText(item.transaction.categoryLabel))
        is CategoryReason.ModelGuess -> stringResource(R.string.review_why_model)
        CategoryReason.PaymentToPerson -> stringResource(R.string.review_why_person)
        CategoryReason.NoMatch -> stringResource(R.string.review_why_no_match)
        is CategoryReason.YourRule, is CategoryReason.YourEarlierChoice, CategoryReason.MerchantList,
        CategoryReason.ChosenByYou, CategoryReason.ByKind, null,
        -> stringResource(R.string.review_why_other)
    }
    Column(modifier.fillMaxWidth()) {
        Hairline(start = 0.dp, end = 0.dp)
        Text(
            text = heading,
            style = KanakkuType.section,
            color = KanakkuTheme.colors.ink,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            text = why,
            style = KanakkuType.body,
            color = KanakkuTheme.colors.ink2,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** The folded "Original SMS" row between two hairlines; a tap opens or closes the SMS. */
@Composable
private fun SmsToggleRow(open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val colors = KanakkuTheme.colors
    val actionLabel = stringResource(if (open) R.string.review_hide_sms else R.string.review_show_sms)
    Column(modifier.fillMaxWidth()) {
        Hairline(start = 0.dp, end = 0.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 56 dp with the two hairlines.
                .height(54.dp)
                .clickable(onClickLabel = actionLabel, role = Role.Button, onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KanakkuIcon(KanakkuGlyphs.Sms, size = 20.dp, tint = colors.ink)
            Text(
                text = stringResource(R.string.original_sms),
                style = KanakkuType.rowTitle,
                color = colors.ink,
                modifier = Modifier.weight(1f),
            )
            // The chevron turns to point up while the SMS is open.
            KanakkuIcon(
                glyph = KanakkuGlyphs.ChevronDown,
                size = 20.dp,
                tint = colors.ink3,
                modifier = Modifier.rotate(if (open) 180f else 0f),
            )
        }
        Hairline(start = 0.dp, end = 0.dp)
    }
}

/**
 * The end of a pass (the ReviewDone board): centred check, words, and "Back to Home" pinned to
 * the bottom of the content area, which already ends right above the gesture area (design kit
 * 6.14). The centred block stops 64 dp above the button, as on the board.
 */
@Composable
private fun ReviewDone(
    title: String,
    body: String,
    padding: PaddingValues,
    onBackToHome: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(padding),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(bottom = 64.dp),
            contentAlignment = Alignment.Center,
        ) {
            EmptyState(glyph = KanakkuGlyphs.Check, title = title, body = body)
        }
        PrimaryButton(
            text = stringResource(R.string.review_back_home),
            onClick = onBackToHome,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}

/** The sample data's "today", 23 November 2026. */
private val PreviewToday: LocalDate = LocalDate.of(2026, 11, 23)

/** Hilltop Stores, "1 of 3", as on the Review board. */
@KanakkuScreenPreviews
@Composable
private fun ReviewPreview() {
    KanakkuTheme {
        ReviewScreen(
            state = buildReviewUiState(SampleTransactions, Categories.DEFAULT, ReviewSession(), PreviewToday),
            onClose = {},
            onSelectCategory = {},
            onRememberChange = {},
            onConfirm = {},
            onSkip = {},
            onBackToHome = {},
        )
    }
}

/** The ReviewDone board. */
@KanakkuScreenPreviews
@Composable
private fun ReviewDonePreview() {
    KanakkuTheme {
        ReviewScreen(
            state = ReviewUiState.AllCaughtUp,
            onClose = {},
            onSelectCategory = {},
            onRememberChange = {},
            onConfirm = {},
            onSkip = {},
            onBackToHome = {},
        )
    }
}
