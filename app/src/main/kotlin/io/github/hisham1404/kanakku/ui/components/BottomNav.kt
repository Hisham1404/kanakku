package io.github.hisham1404.kanakku.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.model.MainTab
import io.github.hisham1404.kanakku.ui.theme.KanakkuShapes
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

// An extension property adds `label` to MainTab from outside it, read like a field: tab.label.
// @get:StringRes marks the Int as a string resource ID, so Android Studio checks its uses.
/** Each tab's label. */
@get:StringRes
private val MainTab.label: Int
    get() = when (this) {
        MainTab.Home -> R.string.tab_home
        MainTab.Transactions -> R.string.tab_transactions
        MainTab.Accounts -> R.string.tab_accounts
        MainTab.Insights -> R.string.tab_insights
    }

/** Each tab's glyph. Transactions never uses the receipt: that is the Bills category. */
private val MainTab.glyph: ImageVector
    get() = when (this) {
        MainTab.Home -> KanakkuGlyphs.Home
        MainTab.Transactions -> KanakkuGlyphs.Transactions
        MainTab.Accounts -> KanakkuGlyphs.Accounts
        MainTab.Insights -> KanakkuGlyphs.Insights
    }

/**
 * The bottom navigation on the four tab screens (design kit 6.5): 64 dp including its 1 dp top
 * line, with the page colour carried down under it through the gesture area.
 *
 * The selected tab gets the peach pill behind its icon, ink colour and a bold label; the others
 * are ink-2. Screen readers hear each item as a tab, and which one is selected.
 */
@Composable
fun KanakkuBottomNav(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KanakkuTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            // Modifiers apply in order: the page colour fills the whole bar, gesture area included,
            // then the padding keeps the items above the gesture area.
            .background(colors.page)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(KanakkuSizes.hairline)
                .background(colors.line),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(KanakkuSizes.navBar - KanakkuSizes.hairline)
                .selectableGroup(),
        ) {
            MainTab.entries.forEach { tab ->
                NavItem(
                    tab = tab,
                    selected = tab == selected,
                    onClick = { onSelect(tab) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun NavItem(
    tab: MainTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KanakkuTheme.colors
    val color = if (selected) colors.ink else colors.ink2
    // remember keeps one object across redraws. Sharing this source lets the press ripple show
    // on the pill around the icon while the whole item takes the tap.
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .fillMaxHeight()
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Box(
            modifier = Modifier
                .size(width = 64.dp, height = 32.dp)
                .clip(KanakkuShapes.pill)
                .background(if (selected) colors.accentSoft else Color.Transparent)
                .indication(interactionSource, ripple()),
            contentAlignment = Alignment.Center,
        ) {
            KanakkuIcon(tab.glyph, size = 24.dp, tint = color)
        }
        Text(
            text = stringResource(tab.label),
            style = if (selected) KanakkuType.navLabelSelected else KanakkuType.navLabel,
            color = color,
            maxLines = 1,
        )
    }
}

@KanakkuPreviews
@Composable
private fun BottomNavPreview() {
    PreviewSurface {
        KanakkuBottomNav(selected = MainTab.Home, onSelect = {})
    }
}
