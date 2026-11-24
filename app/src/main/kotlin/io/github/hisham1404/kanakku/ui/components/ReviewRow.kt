package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * Home's link to the review inbox (design kit 6.10): a tag tile with the marigold badge, "3 to
 * review" in semibold, who is waiting, and a chevron. Hairlines frame it at the gutter, above
 * and below; it is 64 dp tall in all.
 *
 * @param title the count, such as "3 to review".
 * @param subtitle who is waiting: "Tanvi Naidu, Hilltop Stores and 1 more".
 */
@Composable
fun HomeReviewRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KanakkuTheme.colors
    // Modifiers apply in order, left to right, like CSS rules: size, then shape, then fill, and so on.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clickable(onClick = onClick),
    ) {
        Hairline(start = 0.dp, end = 0.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = KanakkuSizes.rowTwoLine - KanakkuSizes.hairline * 2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
        ) {
            GlyphTile(KanakkuGlyphs.Tag, badge = true)
            Column(Modifier.weight(1f)) {
                Text(text = title, style = KanakkuType.rowTitleStrong, maxLines = 1)
                Text(
                    text = subtitle,
                    style = KanakkuType.secondary,
                    color = colors.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            KanakkuIcon(KanakkuGlyphs.ChevronRight, size = 20.dp, tint = colors.ink3)
        }
        Hairline(start = 0.dp, end = 0.dp)
    }
}

@KanakkuPreviews
@Composable
private fun HomeReviewRowPreview() {
    PreviewSurface {
        HomeReviewRow(
            title = "3 to review",
            subtitle = "Tanvi Naidu, Hilltop Stores and 1 more",
            onClick = {},
            modifier = Modifier.padding(vertical = 20.dp),
        )
    }
}
