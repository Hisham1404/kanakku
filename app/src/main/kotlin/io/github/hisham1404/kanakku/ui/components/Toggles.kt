package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

private val CheckboxShape = RoundedCornerShape(4.dp)

/** How opaque a control that cannot be used right now is drawn (Material's disabled level). */
private const val DisabledAlpha = 0.38f

/**
 * A switch in Kanakku's colours (design kit 6.15): navy, never marigold. On: an ink track with
 * a page-coloured thumb. Off: a page-coloured track with an ink-3 border and thumb.
 *
 * On its own it needs a spoken name, [contentDescription] (TransactionDetail's "Counted in
 * November spend"). Inside a [SwitchRow], pass `onCheckedChange = null`: the row is the switch.
 */
@Composable
fun KanakkuSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val colors = KanakkuTheme.colors
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.then(
            if (contentDescription != null) {
                Modifier.semantics { this.contentDescription = contentDescription }
            } else {
                Modifier
            },
        ),
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.onInk,
            checkedTrackColor = colors.ink,
            checkedBorderColor = colors.ink,
            uncheckedThumbColor = colors.ink3,
            uncheckedTrackColor = colors.page,
            uncheckedBorderColor = colors.ink3,
        ),
    )
}

/**
 * A settings row that is one switch from edge to edge (design kit 6.15): its words name the
 * switch, and a tap anywhere on it flips it. 56 dp, or 64 dp with a [subtitle].
 *
 * Stateless: the screen holds [checked] and changes it in [onCheckedChange] (state hoisting).
 *
 * Rows with no tile have no text column to inset to, so [showDivider] draws the hairline from
 * the gutter (20 dp); use it on every row after the first.
 *
 * @param enabled false for a switch that cannot be changed now (no screen lock on the phone, for
 * the app lock): it is drawn faded and ignores taps. Say why in a line near it.
 */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    showDivider: Boolean = false,
    enabled: Boolean = true,
) {
    Box(modifier.fillMaxWidth()) {
        // Modifiers apply in order, left to right, like CSS rules: size, then shape, then fill, and so on.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(
                    min = if (subtitle == null) KanakkuSizes.rowOneLine else KanakkuSizes.rowTwoLine,
                )
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                )
                .alpha(if (enabled) 1f else DisabledAlpha)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
        ) {
            RowText(title = title, subtitle = subtitle, modifier = Modifier.weight(1f))
            KanakkuSwitch(checked = checked, onCheckedChange = null)
        }
        if (showDivider) {
            Hairline(Modifier.align(Alignment.TopStart), start = 20.dp)
        }
    }
}

/**
 * A checkbox's box: 18 dp, radius 4 (design kit 6.15). Checked: an ink fill with a 14 dp check.
 * Unchecked: a 2 dp ink-3 outline. It draws only the box; the row around it is the control.
 */
@Composable
fun KanakkuCheckbox(checked: Boolean, modifier: Modifier = Modifier) {
    val colors = KanakkuTheme.colors
    Box(
        modifier = modifier
            .size(18.dp)
            .clip(CheckboxShape)
            .then(
                if (checked) {
                    Modifier.background(colors.ink)
                } else {
                    Modifier.border(2.dp, colors.ink3, CheckboxShape)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            KanakkuIcon(KanakkuGlyphs.Check, size = 14.dp, tint = colors.onInk)
        }
    }
}

/**
 * A checkbox with its words, 48 dp tall, 16/24 regular (design kit 6.15): "Always put Hilltop
 * Stores in Groceries" on Review. The whole row is the checkbox.
 */
@Composable
fun CheckboxRow(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .heightIn(min = KanakkuSizes.touchTarget)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
    ) {
        KanakkuCheckbox(checked = checked)
        Text(text = text, style = KanakkuType.body, color = KanakkuTheme.colors.ink)
    }
}

/** A row's title (16/22 medium) and optional subtitle (14/20 ink-2), each kept to one line. */
@Composable
internal fun RowText(title: String, subtitle: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            text = title,
            style = KanakkuType.rowTitle,
            color = KanakkuTheme.colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = KanakkuType.secondary,
                color = KanakkuTheme.colors.ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * One choice of a set, such as a sheet's: a radio button and its words, 48 dp tall. The whole row
 * is the button. Put the rows in a Column with `Modifier.selectableGroup()`, so a screen reader
 * hears them as one set.
 */
@Composable
fun RadioRow(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = KanakkuSizes.touchTarget)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(
            selected = selected,
            // Null: the row handles the tap, so the button alone is not a second target.
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = KanakkuTheme.colors.ink,
                unselectedColor = KanakkuTheme.colors.ink3,
            ),
        )
        Text(text = text, style = KanakkuType.body, color = KanakkuTheme.colors.ink)
    }
}

@KanakkuPreviews
@Composable
private fun TogglesPreview() {
    PreviewSurface {
        Column(Modifier.padding(vertical = 8.dp)) {
            SwitchRow(title = "Lock when I open Kanakku", checked = true, onCheckedChange = {})
            SwitchRow(
                title = "Hide amounts until I tap",
                checked = false,
                onCheckedChange = {},
                showDivider = true,
            )
            SwitchRow(
                title = "App lock",
                subtitle = "Fingerprint",
                checked = true,
                onCheckedChange = {},
                showDivider = true,
            )
            CheckboxRow(
                text = "Always put Hilltop Stores in Groceries",
                checked = true,
                onCheckedChange = {},
            )
            CheckboxRow(text = "Unchecked", checked = false, onCheckedChange = {})
            KanakkuSwitch(
                checked = true,
                onCheckedChange = {},
                contentDescription = "Counted in November spend",
                modifier = Modifier.padding(start = 20.dp),
            )
        }
    }
}
