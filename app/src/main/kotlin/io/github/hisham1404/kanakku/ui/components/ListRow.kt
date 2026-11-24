package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * A plain list row that opens something: Settings items, bank accounts. A title (16/22
 * medium) and an optional subtitle, 56 dp tall or 64 with a subtitle, and a [trailing] slot
 * on the right (a chevron by default; an amount for a bank account).
 *
 * @param leadingGlyph a glyph tile at the start (bank accounts); rows without one are text only.
 * @param showDivider the hairline above the row: from the text column when there is a tile,
 * from the gutter when there is not (design kit 4).
 */
@Composable
fun KanakkuListRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingGlyph: ImageVector? = null,
    showDivider: Boolean = false,
    trailing: @Composable RowScope.() -> Unit = { RowChevron() },
) {
    Box(modifier.fillMaxWidth()) {
        // Modifiers apply in order, left to right, like CSS rules: size, then shape, then fill, and so on.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(
                    min = if (subtitle == null) KanakkuSizes.rowOneLine else KanakkuSizes.rowTwoLine,
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
        ) {
            if (leadingGlyph != null) GlyphTile(leadingGlyph)
            RowText(title = title, subtitle = subtitle, modifier = Modifier.weight(1f))
            trailing()
        }
        if (showDivider) {
            Hairline(
                modifier = Modifier.align(Alignment.TopStart),
                start = if (leadingGlyph != null) KanakkuSizes.textColumnStart else 20.dp,
            )
        }
    }
}

/** The 20 dp ink-3 chevron at the end of a row that opens another screen. */
@Composable
fun RowChevron(modifier: Modifier = Modifier) {
    KanakkuIcon(
        glyph = KanakkuGlyphs.ChevronRight,
        size = 20.dp,
        tint = KanakkuTheme.colors.ink3,
        modifier = modifier,
    )
}

/**
 * An action in a list, such as the actions on a transaction screen: a 20 dp glyph centred in a
 * 40 dp slot, then the words, 56 dp tall. Its hairline starts at the text column, like a row
 * with a tile (design kit 4).
 */
@Composable
fun ActionRow(
    glyph: ImageVector,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showDivider: Boolean = false,
) {
    Box(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = KanakkuSizes.rowOneLine)
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
        ) {
            Box(Modifier.width(KanakkuSizes.tile), contentAlignment = Alignment.Center) {
                KanakkuIcon(glyph, size = 20.dp, tint = KanakkuTheme.colors.ink)
            }
            Text(
                text = text,
                style = KanakkuType.rowTitle,
                color = KanakkuTheme.colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        if (showDivider) {
            Hairline(Modifier.align(Alignment.TopStart))
        }
    }
}

@KanakkuPreviews
@Composable
private fun ListRowsPreview() {
    PreviewSurface {
        Column(Modifier.padding(vertical = 8.dp)) {
            KanakkuListRow(title = "Export to CSV", onClick = {})
            KanakkuListRow(
                title = "Back up to a file",
                subtitle = "Encrypted. Last backup: never",
                onClick = {},
                showDivider = true,
            )
            KanakkuListRow(
                title = "Unknown messages",
                subtitle = "6",
                onClick = {},
                showDivider = true,
            )
            KanakkuListRow(
                title = "ICICI Bank Savings ••7302",
                subtitle = "As of today, 9:14 am",
                leadingGlyph = KanakkuGlyphs.Bank,
                onClick = {},
                trailing = { RowAmount(paise = 12_456_040) },
            )
            ActionRow(glyph = KanakkuGlyphs.Transfer, text = "Mark as transfer", onClick = {})
            ActionRow(glyph = KanakkuGlyphs.Split, text = "Split", onClick = {}, showDivider = true)
            ActionRow(glyph = KanakkuGlyphs.Plus, text = "Add a note", onClick = {}, showDivider = true)
        }
    }
}
