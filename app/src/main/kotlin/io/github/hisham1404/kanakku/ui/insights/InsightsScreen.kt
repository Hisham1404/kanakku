package io.github.hisham1404.kanakku.ui.insights

import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.ui.components.KanakkuListRow
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.LoadingState
import io.github.hisham1404.kanakku.ui.components.MonthPicker
import io.github.hisham1404.kanakku.ui.components.MonthSheet
import io.github.hisham1404.kanakku.ui.components.RowAmount
import io.github.hisham1404.kanakku.ui.components.SectionHeading
import io.github.hisham1404.kanakku.ui.components.TabScreen
import io.github.hisham1404.kanakku.ui.components.TabTitleRow
import io.github.hisham1404.kanakku.ui.components.categoryText
import io.github.hisham1404.kanakku.ui.format.formatMoney
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.icons.glyph
import io.github.hisham1404.kanakku.ui.model.AmountKind
import io.github.hisham1404.kanakku.ui.model.CategorySpend
import io.github.hisham1404.kanakku.ui.model.InsightsUiState
import io.github.hisham1404.kanakku.ui.model.MainTab
import io.github.hisham1404.kanakku.ui.model.NotCountedKind
import io.github.hisham1404.kanakku.ui.model.NotCountedTotal
import io.github.hisham1404.kanakku.ui.model.SampleOctoberCumulative
import io.github.hisham1404.kanakku.ui.model.SampleTransactions
import io.github.hisham1404.kanakku.ui.model.buildInsightsUiState
import io.github.hisham1404.kanakku.ui.model.categoryBarWidth
import io.github.hisham1404.kanakku.ui.spendline.Spendline
import io.github.hisham1404.kanakku.ui.spendline.SpendlineLegend
import io.github.hisham1404.kanakku.ui.spendline.SpendlineSize
import io.github.hisham1404.kanakku.ui.spendline.spendlineDescription
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * The Insights tab as the navigation shows it: it reads [InsightsViewModel] and hands the state
 * and the events to the stateless [InsightsScreen].
 *
 * @param onOpenNotSpend opens the transactions that are not counted in spend.
 */
@Composable
fun InsightsRoute(
    viewModel: InsightsViewModel,
    onSelectTab: (MainTab) -> Unit,
    onOpenNotSpend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The StateFlow becomes Compose state; `by` reads its current value.
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val month by viewModel.month.collectAsStateWithLifecycle()
    val monthOptions by viewModel.monthOptions.collectAsStateWithLifecycle()
    // Whether the month sheet is open. rememberSaveable keeps it open when the phone turns.
    var choosingMonth by rememberSaveable { mutableStateOf(false) }
    InsightsScreen(
        state = state,
        monthName = month.label,
        onSelectTab = onSelectTab,
        onMonthClick = { choosingMonth = true },
        onToggleAllCategories = viewModel::toggleAllCategories,
        onOpenNotSpend = onOpenNotSpend,
        modifier = modifier,
    )
    if (choosingMonth) {
        MonthSheet(
            options = monthOptions,
            selected = month.month,
            onSelect = viewModel::chooseMonth,
            onDismissRequest = { choosingMonth = false },
        )
    }
}

/**
 * The Insights tab (the Insights board): this month's spendline against last month's, spend by
 * category with bars, and the money that moved but is not counted in spend.
 *
 * Stateless: it draws [state] and reports taps through the lambdas.
 *
 * @param state what to show, or null while the ledger loads (then a quiet "Loading").
 * @param monthName the name of the month shown, for the month control, known before [state]
 * arrives: this month's, or the one picked from the month sheet (decision 17).
 */
@Composable
fun InsightsScreen(
    state: InsightsUiState?,
    monthName: String,
    onSelectTab: (MainTab) -> Unit,
    onMonthClick: () -> Unit,
    onToggleAllCategories: () -> Unit,
    onOpenNotSpend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TabScreen(
        selectedTab = MainTab.Insights,
        onSelectTab = onSelectTab,
        modifier = modifier,
        topBar = {
            TabTitleRow(title = stringResource(R.string.tab_insights)) {
                MonthPicker(monthLabel = monthName, onClick = onMonthClick)
            }
        },
    ) { padding ->
        if (state != null) {
            InsightsContent(
                state = state,
                contentPadding = padding,
                onToggleAllCategories = onToggleAllCategories,
                onOpenNotSpend = onOpenNotSpend,
            )
        } else {
            LoadingState(Modifier.padding(padding))
        }
    }
}

/** The blocks, top to bottom, spaced as on the Insights board. */
@Composable
private fun InsightsContent(
    state: InsightsUiState,
    contentPadding: PaddingValues,
    onToggleAllCategories: () -> Unit,
    onOpenNotSpend: () -> Unit,
) {
    val monthSpend = state.monthSpend
    val previousTotal = monthSpend.previousMonthTotalPaise
    // Modifiers apply in order, like CSS rules: fill, scroll, then keep clear of the bars.
    // rememberScrollState keeps the scroll position across redraws.
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        if (previousTotal != null) {
            Text(
                text = stringResource(R.string.insights_compared_with, monthSpend.previousMonthName),
                style = KanakkuType.secondary,
                color = KanakkuTheme.colors.ink2,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
        Spendline(
            data = monthSpend.spendline,
            contentDescription = spendlineDescription(monthSpend),
            size = SpendlineSize.Insights,
            modifier = Modifier.padding(top = 12.dp),
        )
        if (previousTotal != null) {
            SpendlineLegend(
                // A past month is over: its whole spend, not "so far".
                currentLabel = if (monthSpend.isPast) {
                    monthSpend.monthName
                } else {
                    stringResource(R.string.insights_so_far, monthSpend.monthName)
                },
                currentPaise = monthSpend.spentPaise,
                previousLabel = monthSpend.previousMonthName,
                previousPaise = previousTotal,
                modifier = Modifier.padding(top = 16.dp),
            )
        }

        if (state.topCategories.isNotEmpty()) {
            SectionHeading(
                text = stringResource(R.string.insights_by_category),
                modifier = Modifier.padding(top = 20.dp),
            )
            Column(Modifier.padding(top = 4.dp)) {
                val shown = if (state.showAllCategories) {
                    state.topCategories + state.moreCategories
                } else {
                    state.topCategories
                }
                shown.forEach { spend ->
                    CategoryBarRow(spend = spend, largestPaise = state.largestCategoryPaise)
                }
                if (state.moreCategories.isNotEmpty()) {
                    MoreCategoriesRow(
                        count = state.moreCategories.size,
                        totalPaise = state.moreCategoriesPaise,
                        expanded = state.showAllCategories,
                        onClick = onToggleAllCategories,
                    )
                }
            }
        }

        if (state.notCounted.isNotEmpty()) {
            SectionHeading(
                text = stringResource(R.string.insights_not_counted),
                modifier = Modifier.padding(top = 20.dp),
            )
            Column(Modifier.padding(top = 4.dp)) {
                state.notCounted.forEachIndexed { index, total ->
                    NotCountedRow(
                        total = total,
                        onClick = onOpenNotSpend,
                        showDivider = index > 0,
                    )
                }
            }
        }
    }
}

/**
 * Room kept on the right of the longest bar for the amount: on the boards' 412 dp width the
 * longest bar is 288 dp (412 less two 20 dp gutters, less this).
 */
private val BarAmountRoom = 84.dp

/**
 * One category (the Insights board): a 48 dp row whose bar, behind the glyph and the label, is
 * as long as the category's spend against the biggest one, never shorter than its glyph slot.
 * The amount ends at the right gutter.
 */
@Composable
private fun CategoryBarRow(spend: CategorySpend, largestPaise: Long) {
    val colors = KanakkuTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            // One spoken item: "Rent, ₹18,000".
            .semantics(mergeDescendants = true) {}
            // drawBehind paints under the row's content, like a CSS background you draw yourself.
            // Sizes here are in pixels; the bar's width is worked out in whole pixels.
            .drawBehind {
                val gutter = 20.dp.toPx()
                val longest = (size.width - 2 * gutter - BarAmountRoom.toPx()).roundToInt()
                val width = categoryBarWidth(
                    maxWidth = longest,
                    minWidth = KanakkuSizes.tile.roundToPx(),
                    amountPaise = spend.amountPaise,
                    largestPaise = largestPaise,
                )
                drawRoundRect(
                    color = colors.bar,
                    topLeft = Offset(gutter, 4.dp.toPx()),
                    size = Size(width.toFloat(), KanakkuSizes.tile.toPx()),
                    cornerRadius = CornerRadius(12.dp.toPx()),
                )
            }
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
    ) {
        GlyphSlot(spend.label.glyph)
        Text(
            text = categoryText(spend.label),
            style = KanakkuType.rowTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        RowAmount(paise = spend.amountPaise)
    }
}

/**
 * The row under the top categories: "10 more" in ink-2 with their sum, which opens the full list
 * in place; once open it reads "Show fewer". It is a button that says whether it is open.
 */
@Composable
private fun MoreCategoriesRow(
    count: Int,
    totalPaise: Long,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val colors = KanakkuTheme.colors
    val spokenTotal = if (KanakkuTheme.hideAmounts) {
        stringResource(R.string.amount_hidden)
    } else {
        formatMoney(totalPaise).text
    }
    val spoken = if (expanded) {
        stringResource(R.string.insights_show_fewer_spoken)
    } else {
        stringResource(R.string.insights_more_spoken, count, spokenTotal)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            // clickable goes before clearAndSetSemantics, which would otherwise clear its action.
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                // Like aria-expanded: screen readers say whether the list is open or closed.
                if (expanded) {
                    collapse { onClick(); true }
                } else {
                    expand { onClick(); true }
                }
            }
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
    ) {
        GlyphSlot(
            glyph = KanakkuGlyphs.ChevronDown,
            tint = colors.ink2,
            // Turned over, the chevron points up while the list is open.
            modifier = if (expanded) Modifier.rotate(180f) else Modifier,
        )
        Text(
            text = if (expanded) {
                stringResource(R.string.insights_show_fewer)
            } else {
                stringResource(R.string.insights_more, count)
            },
            style = KanakkuType.rowTitle,
            color = colors.ink2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!expanded) {
            RowAmount(paise = totalPaise)
        }
    }
}

/** A 20 dp glyph centred in the 40 dp slot where a row's tile would be, with no tile behind it. */
@Composable
private fun GlyphSlot(
    glyph: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = KanakkuTheme.colors.ink,
) {
    Box(modifier.size(KanakkuSizes.tile), contentAlignment = Alignment.Center) {
        KanakkuIcon(glyph, size = 20.dp, tint = tint)
    }
}

/**
 * A "Not counted in spend" row: income in ink with a "+", the rest muted. Each opens the
 * transactions that are not counted in spend.
 */
@Composable
private fun NotCountedRow(total: NotCountedTotal, onClick: () -> Unit, showDivider: Boolean) {
    KanakkuListRow(
        title = stringResource(total.kind.label),
        onClick = onClick,
        leadingGlyph = total.kind.glyph,
        showDivider = showDivider,
        trailing = {
            RowAmount(
                paise = total.amountPaise,
                kind = if (total.kind == NotCountedKind.Income) AmountKind.In else AmountKind.NotSpend,
            )
        },
    )
}

// An extension property adds `label` to NotCountedKind from outside it, read like a field.
/** Each "Not counted in spend" row's words. */
@get:StringRes
private val NotCountedKind.label: Int
    get() = when (this) {
        NotCountedKind.Income -> R.string.not_counted_income
        NotCountedKind.SelfTransfers -> R.string.not_counted_self_transfers
        NotCountedKind.CardBills -> R.string.not_counted_card_bills
        NotCountedKind.Investments -> R.string.not_counted_investments
        NotCountedKind.LeftOut -> R.string.not_counted_left_out
    }

/** Each "Not counted in spend" row's glyph, the same as its kind's rows in Transactions. */
private val NotCountedKind.glyph: ImageVector
    get() = when (this) {
        NotCountedKind.Income -> KanakkuGlyphs.Income
        NotCountedKind.SelfTransfers -> KanakkuGlyphs.Transfer
        NotCountedKind.CardBills -> KanakkuGlyphs.Link
        NotCountedKind.Investments -> KanakkuGlyphs.Investment
        NotCountedKind.LeftOut -> KanakkuGlyphs.EyeOff
    }

/** Insights with the sample data, as of the data sheet's "today", 23 November 2026. */
private fun previewInsightsState(showAllCategories: Boolean): InsightsUiState =
    buildInsightsUiState(
        transactions = SampleTransactions,
        categories = Categories.DEFAULT,
        previousMonthCumulative = SampleOctoberCumulative,
        today = LocalDate.of(2026, 11, 23),
        showAllCategories = showAllCategories,
    )

@KanakkuScreenPreviews
@Composable
private fun InsightsScreenPreview() {
    KanakkuTheme {
        InsightsScreen(
            state = previewInsightsState(showAllCategories = false),
            monthName = "November",
            onSelectTab = {},
            onMonthClick = {},
            onToggleAllCategories = {},
            onOpenNotSpend = {},
        )
    }
}

/** The category list opened in place. */
@KanakkuScreenPreviews
@Composable
private fun InsightsAllCategoriesPreview() {
    KanakkuTheme {
        InsightsScreen(
            state = previewInsightsState(showAllCategories = true),
            monthName = "November",
            onSelectTab = {},
            onMonthClick = {},
            onToggleAllCategories = {},
            onOpenNotSpend = {},
        )
    }
}
