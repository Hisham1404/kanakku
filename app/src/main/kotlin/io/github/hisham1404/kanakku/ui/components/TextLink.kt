package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * The quiet text link: an 18 dp glyph and 15/20 ink-2 words, underlined in ink-3 4 dp under the
 * baseline (design kit 6.12). Home uses it for "6 messages Kanakku couldn’t read".
 *
 * Its 48 dp row is the tap target, and it is only as wide as its words.
 */
@Composable
fun QuietTextLink(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glyph: ImageVector = KanakkuGlyphs.Sms,
) {
    val colors = KanakkuTheme.colors
    // The text's measured layout, kept so the underline can be drawn under the words. It is
    // state, so a new layout redraws the line.
    // `by` lets the code read and write the state like a plain variable.
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    // Modifiers apply in order, left to right, like CSS rules: size, then shape, then fill, and so on.
    Row(
        modifier = modifier
            .padding(horizontal = 20.dp)
            .heightIn(min = KanakkuSizes.touchTarget)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KanakkuIcon(glyph, size = 18.dp, tint = colors.ink2)
        Text(
            text = text,
            style = KanakkuType.textLink,
            color = colors.ink2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { layout = it },
            modifier = Modifier.drawBehind {
                val result = layout ?: return@drawBehind
                // Like CSS text-underline-offset 4px with a 1px line: the line's top edge sits
                // 4 dp under the baseline, so its centre is 4.5 dp under it.
                val y = result.getLineBaseline(0) + 4.5.dp.toPx()
                drawLine(
                    color = colors.ink3,
                    start = Offset(result.getLineLeft(0), y),
                    end = Offset(result.getLineRight(0), y),
                    strokeWidth = 1.dp.toPx(),
                )
            },
        )
    }
}

@KanakkuPreviews
@Composable
private fun QuietTextLinkPreview() {
    PreviewSurface {
        QuietTextLink(
            text = "6 messages Kanakku couldn’t read",
            onClick = {},
            modifier = Modifier.padding(vertical = 16.dp),
        )
    }
}
