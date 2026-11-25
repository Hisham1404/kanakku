package io.github.hisham1404.kanakku.ui.quickadd

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.ui.components.ChipRow
import io.github.hisham1404.kanakku.ui.components.KanakkuChip
import io.github.hisham1404.kanakku.ui.components.KanakkuPreviews
import io.github.hisham1404.kanakku.ui.components.NumberPad
import io.github.hisham1404.kanakku.ui.components.PreviewSurface
import io.github.hisham1404.kanakku.ui.components.PrimaryButton
import io.github.hisham1404.kanakku.ui.components.SheetHandle
import io.github.hisham1404.kanakku.ui.components.SheetTitle
import io.github.hisham1404.kanakku.ui.components.negativeMargin
import io.github.hisham1404.kanakku.ui.format.RUPEE
import io.github.hisham1404.kanakku.ui.icons.glyph
import io.github.hisham1404.kanakku.ui.model.QuickAddUiState
import io.github.hisham1404.kanakku.ui.model.TypedAmount
import io.github.hisham1404.kanakku.ui.model.cashChips
import io.github.hisham1404.kanakku.ui.navigation.LocalCloseSheet
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * The cash sheet as the navigation shows it, inside its bottom sheet: it reads
 * [QuickAddViewModel], hands the state and the keys to the stateless [QuickAddContent], and
 * closes the sheet once the spend is saved.
 */
@Composable
fun QuickAddRoute(
    viewModel: QuickAddViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saveFailed by viewModel.saveFailed.collectAsStateWithLifecycle()
    // The sheet's own close: it slides the sheet down, then removes its route.
    val closeSheet = LocalCloseSheet.current
    // LaunchedEffect runs its block when `state.saved` changes, after the screen has drawn: a
    // side effect kept out of drawing, like useEffect in React.
    LaunchedEffect(state.saved) {
        if (state.saved) closeSheet()
    }
    QuickAddContent(
        state = state,
        onDigit = viewModel::typeDigit,
        onPoint = viewModel::typePoint,
        onDelete = viewModel::deleteLast,
        onSelectCategory = viewModel::selectCategory,
        onSave = {
            // A new try takes the last failure's line away.
            viewModel.clearSaveFailed()
            viewModel.save()
        },
        modifier = modifier,
        saveFailed = saveFailed,
    )
}

/**
 * Adding a cash spend in about five seconds (the QuickAdd board): the title, the amount being
 * typed with a caret, the category chips in one row that scrolls sideways, where the cash came
 * from, the number pad and Save. No note field: it would crowd the sheet.
 *
 * It is the content of a bottom sheet, which already gives it the gutters and the handle. A sheet
 * has no room for a message bar, so a spend that could not be saved says so in a line above Save,
 * and the amount and the category stay as typed (decision 41).
 *
 * @param saveFailed true after Save failed, until Save is tapped again.
 */
@Composable
fun QuickAddContent(
    state: QuickAddUiState,
    onDigit: (Int) -> Unit,
    onPoint: () -> Unit,
    onDelete: () -> Unit,
    onSelectCategory: (categoryKey: String) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    saveFailed: Boolean = false,
) {
    Column(modifier) {
        SheetTitle(stringResource(R.string.quick_add_title))
        TypedAmountLine(amount = state.amount, modifier = Modifier.padding(top = 8.dp))
        // The chips run to both edges of the sheet, past its gutters, and scroll sideways.
        // Chips take 8 dp more above and below than they show, so 8 dp here keeps the board's 16.
        val groupLabel = stringResource(R.string.category_group)
        ChipRow(
            modifier = Modifier
                .padding(top = 8.dp)
                .negativeMargin(horizontal = 20.dp)
                .semantics { contentDescription = groupLabel },
        ) {
            state.chips.forEach { category ->
                KanakkuChip(
                    label = category.name,
                    selected = category.key == state.categoryKey,
                    onClick = { onSelectCategory(category.key) },
                    glyph = category.glyph,
                )
            }
        }
        Text(
            text = stringResource(R.string.quick_add_from_cash),
            style = KanakkuType.secondary,
            color = KanakkuTheme.colors.ink2,
            modifier = Modifier.padding(top = 8.dp),
        )
        NumberPad(
            onDigit = onDigit,
            onDecimalPoint = onPoint,
            onDelete = onDelete,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (saveFailed) {
            Text(
                text = stringResource(R.string.save_failed),
                style = KanakkuType.secondary,
                color = KanakkuTheme.colors.ink,
                // A screen reader says the line as soon as it shows.
                modifier = Modifier
                    .padding(top = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        PrimaryButton(
            text = stringResource(R.string.quick_add_save),
            onClick = onSave,
            enabled = state.canSave,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

/**
 * The amount as typed, in amount-l with the small raised ₹ and a 2 dp ink caret after it. It
 * shows the keys exactly as pressed ("1,234.5"), so it does not go through the money formatter,
 * and it stays visible while amounts are hidden: you are typing it.
 */
@Composable
private fun TypedAmountLine(amount: TypedAmount, modifier: Modifier = Modifier) {
    val colors = KanakkuTheme.colors
    val spoken = stringResource(R.string.cd_amount, "$RUPEE${amount.display}")
    Row(
        modifier = modifier.clearAndSetSemantics {
            contentDescription = spoken
            // Screen readers say the new amount after each key.
            liveRegion = LiveRegionMode.Polite
        },
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = RUPEE,
            style = KanakkuType.amountLargeRupee,
            color = colors.ink,
            modifier = Modifier.padding(top = 5.dp, end = 3.dp),
        )
        Text(text = amount.display, style = KanakkuType.amountLarge, color = colors.ink)
        Box(
            Modifier
                .padding(start = 3.dp, top = 6.dp)
                .size(width = 2.dp, height = 36.dp)
                .background(colors.ink),
        )
    }
}

// A sheet only appears over a running screen, so the preview shows what goes inside one. A
// preview has no gesture area, so the sheet would keep its 16 dp minimum under the content.
@KanakkuPreviews
@Composable
private fun QuickAddPreview() {
    PreviewSurface {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            SheetHandle(Modifier.align(Alignment.CenterHorizontally))
            QuickAddContent(
                state = QuickAddUiState(amount = TypedAmount("240"), chips = cashChips(Categories.DEFAULT)),
                onDigit = {},
                onPoint = {},
                onDelete = {},
                onSelectCategory = {},
                onSave = {},
            )
        }
    }
}
