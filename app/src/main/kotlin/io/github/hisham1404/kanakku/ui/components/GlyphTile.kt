package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.theme.KanakkuShapes
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme

/**
 * The square that holds a category or account glyph at the start of a row (design kit 6.7): 40 dp,
 * radius 12, inset fill, a 20 dp ink glyph. Rows use these, never logos or monogram letters.
 *
 * @param large the 56 dp tile (radius 16, 24 dp glyph) at the top of a detail or review screen.
 * @param onBand true on the overdue band, where the tile takes the page colour instead.
 * @param badge true to add the marigold review badge at the top right (Home's review row).
 */
@Composable
fun GlyphTile(
    glyph: ImageVector,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    onBand: Boolean = false,
    badge: Boolean = false,
) {
    val colors = KanakkuTheme.colors
    // Modifiers apply in order, left to right, like CSS rules: size, then shape, then fill, and so on.
    Box(modifier.size(if (large) KanakkuSizes.tileLarge else KanakkuSizes.tile)) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(if (large) KanakkuShapes.tileLarge else KanakkuShapes.tile)
                .background(if (onBand) colors.page else colors.inset),
            contentAlignment = Alignment.Center,
        ) {
            KanakkuIcon(glyph, size = if (large) 24.dp else 20.dp, tint = colors.ink)
        }
        if (badge) {
            // Hangs 3 dp past the tile's top right corner.
            ReviewBadge(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 3.dp, y = (-3).dp),
            )
        }
    }
}

/**
 * The marigold dot that marks something to review: before "Review" under a row amount, and on
 * the "To review" chip (design kit 6.8 and 6.9).
 *
 * Light: 8 dp with a 1.5 dp ink ring. Dark: 7 dp with no ring, as the dark boards draw it,
 * because a ring in the page colour would vanish on the page.
 */
@Composable
fun ReviewDot(modifier: Modifier = Modifier) {
    val colors = KanakkuTheme.colors
    if (colors.isDark) {
        Box(
            modifier
                .size(7.dp)
                .background(colors.accent, CircleShape),
        )
    } else {
        Box(
            modifier
                .size(8.dp)
                .background(colors.accent, CircleShape)
                .border(1.5.dp, colors.accentRing, CircleShape),
        )
    }
}

/**
 * The 10 dp review badge on a glyph tile (Home's review row, design kit 6.10). Its 1.5 dp ring is
 * ink in light and the page colour in dark, so it stands clear of the tile in both.
 */
@Composable
fun ReviewBadge(modifier: Modifier = Modifier) {
    val colors = KanakkuTheme.colors
    Box(
        modifier
            .size(10.dp)
            .background(colors.accent, CircleShape)
            .border(1.5.dp, colors.accentRing, CircleShape),
    )
}

@KanakkuPreviews
@Composable
private fun GlyphTilePreview() {
    PreviewSurface {
        Row(
            modifier = Modifier.padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlyphTile(KanakkuGlyphs.Groceries)
            GlyphTile(KanakkuGlyphs.Tag, badge = true)
            GlyphTile(KanakkuGlyphs.Food, large = true)
            ReviewDot()
            ReviewBadge()
        }
    }
}
