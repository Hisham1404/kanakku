package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.parser.categories.Category
import io.github.hisham1404.kanakku.ui.icons.glyph

/**
 * Category chips that wrap onto more rows (Review, design kit 6.9). Each chip carries its
 * category's glyph, and the selected one a check. They pick one category, so they are radio
 * buttons to screen readers.
 *
 * Chips take 48 dp of height for touch but show 32, so the rows overlap by 8 dp of empty touch
 * area, which leaves the boards' 8 dp between the pills. Place the grid 8 dp higher than the
 * board's margin says, as with any chips.
 *
 * A chip is selected when its category has the same key as [selected] (decision 13).
 *
 * @param maxPerRow the most chips in one row: Review puts three in each of its two rows.
 * @param trailing anything after the chips in the last row, such as a "More" chip.
 */
@Composable
fun CategoryChipGrid(
    categories: List<Category>,
    selected: Category?,
    onSelect: (Category) -> Unit,
    modifier: Modifier = Modifier,
    maxPerRow: Int = Int.MAX_VALUE,
    trailing: @Composable FlowRowScope.() -> Unit = {},
) {
    val groupLabel = stringResource(R.string.category_group)
    // FlowRow lays its children out in a row and wraps them onto new rows, like flex-wrap: wrap.
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .semantics { contentDescription = groupLabel },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy((-8).dp),
        maxItemsInEachRow = maxPerRow,
    ) {
        categories.forEach { category ->
            KanakkuChip(
                label = category.name,
                selected = category.key == selected?.key,
                onClick = { onSelect(category) },
                glyph = category.glyph,
            )
        }
        trailing()
    }
}

/**
 * The [categories] you can pick in a bottom sheet, for Review's "More" and the transaction
 * screen's "Change". Picking one closes the sheet and reports it through [onPick]. Show it while
 * a state flag is true, and set the flag false in [onDismissRequest].
 *
 * @param categories what to offer, in order: the screen's state gives them (see
 * `pickableCategories`).
 */
@Composable
fun CategoryPickerSheet(
    categories: List<Category>,
    selected: Category?,
    onPick: (Category) -> Unit,
    onDismissRequest: () -> Unit,
) {
    KanakkuBottomSheet(onDismissRequest = onDismissRequest) { close ->
        SheetTitle(stringResource(R.string.category_sheet_title))
        CategoryChipGrid(
            categories = categories,
            selected = selected,
            onSelect = { category ->
                onPick(category)
                close()
            },
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
