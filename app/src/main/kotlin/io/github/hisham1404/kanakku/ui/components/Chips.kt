package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.icons.glyph
import io.github.hisham1404.kanakku.ui.theme.KanakkuShapes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

// Touch targets: a chip is 32 dp tall on screen, but takes 48 dp of height in the layout (8 dp
// above and below), so it is easy to tap. Place a row of chips 8 dp higher than the board's
// margin says, and stack rows of chips with -8 dp between them to keep the boards' 8 dp gap.

/**
 * A filter or category chip (design kit 6.9): a 32 dp pill.
 *
 * Selected: peach with an 18 dp check before the label, which turns semibold. Unselected: inset,
 * with an optional 18 dp category [glyph] or a review dot before the label. A group of chips
 * picks one, so each chip is a radio button to screen readers; put them in a [ChipRow].
 *
 * Stateless: the screen keeps which chip is selected and changes it in [onClick] (state hoisting).
 *
 * @param reviewDot true for the "To review" chip.
 */
@Composable
fun KanakkuChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glyph: ImageVector? = null,
    reviewDot: Boolean = false,
) {
    val colors = KanakkuTheme.colors
    val startPadding = when {
        selected || glyph != null -> 10.dp
        reviewDot -> 12.dp
        else -> 14.dp
    }
    // Modifiers apply in order, left to right, like CSS rules: size, then shape, then fill, and so on.
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(32.dp)
            .clip(KanakkuShapes.pill)
            .background(if (selected) colors.accentSoft else colors.inset)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(start = startPadding, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when {
            selected -> KanakkuIcon(KanakkuGlyphs.Check, size = 18.dp, tint = colors.ink)
            glyph != null -> KanakkuIcon(glyph, size = 18.dp, tint = colors.ink)
            reviewDot -> ReviewDot()
        }
        Text(
            text = label,
            style = if (selected) KanakkuType.labelSelected else KanakkuType.label,
            color = colors.ink,
            maxLines = 1,
        )
    }
}

/**
 * The last chip of a category choice, which opens every category in a sheet: label, then an
 * 18 dp chevron down (Review, design kit 6.9). It is a plain button, not one of the radios.
 */
@Composable
fun MoreChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KanakkuTheme.colors
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(32.dp)
            .clip(KanakkuShapes.pill)
            .background(colors.inset)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 14.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text = label, style = KanakkuType.label, color = colors.ink, maxLines = 1)
        KanakkuIcon(KanakkuGlyphs.ChevronDown, size = 18.dp, tint = colors.ink)
    }
}

/**
 * A row of chips, 8 dp apart from the gutter, that scrolls sideways when the chips are wider
 * than the screen. It groups its chips, so screen readers know they pick one.
 */
@Composable
fun ChipRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@KanakkuPreviews
@Composable
private fun ChipsPreview() {
    PreviewSurface {
        Column {
            ChipRow {
                KanakkuChip(label = "All", selected = true, onClick = {})
                KanakkuChip(label = "Spend", selected = false, onClick = {})
                KanakkuChip(label = "Not spend", selected = false, onClick = {})
                KanakkuChip(label = "To review", selected = false, onClick = {}, reviewDot = true)
            }
            val groceries = Categories.DEFAULT.first { it.key == Categories.GROCERIES }
            val food = Categories.DEFAULT.first { it.key == Categories.FOOD }
            ChipRow {
                KanakkuChip(
                    label = groceries.name,
                    selected = true,
                    onClick = {},
                    glyph = groceries.glyph,
                )
                KanakkuChip(
                    label = food.name,
                    selected = false,
                    onClick = {},
                    glyph = food.glyph,
                )
                MoreChip(label = "More", onClick = {})
            }
        }
    }
}
