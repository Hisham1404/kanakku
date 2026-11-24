package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/** A section heading at the gutter, 18/24 bold: "Card bills", "Bank accounts" (design kit 6.6). */
@Composable
fun SectionHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = KanakkuType.section,
        // Modifiers apply in order, like CSS rules. semantics { heading() } marks a heading for screen readers.
        modifier = modifier
            .padding(horizontal = 20.dp)
            .semantics { heading() },
    )
}

/**
 * The header over one day's rows: "Today", "Sat, 21 Nov" at 15/20 bold, with the day's total on
 * the right, both on one baseline (design kit 6.6). It is 40 dp tall: 16 above, 4 below.
 *
 * @param totalPaise the day's spend, or null to show the date alone (the "Not spend" filter).
 */
@Composable
fun DayHeader(
    title: String,
    modifier: Modifier = Modifier,
    totalPaise: Long? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 4.dp)
            .semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = KanakkuType.dayHeader,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .alignByBaseline(),
        )
        if (totalPaise != null) {
            DayTotal(paise = totalPaise, modifier = Modifier.alignByBaseline())
        }
    }
}

/**
 * A 1 dp hairline in the line colour, from [start] to [end] dp in from the screen's edges.
 *
 * Between rows of one list it starts at the text column, 74 (the default). Lines that frame a
 * block, and lines between rows with no tile (Settings), start at the gutter: pass 20.
 */
@Composable
fun Hairline(
    modifier: Modifier = Modifier,
    start: Dp = KanakkuSizes.textColumnStart,
    end: Dp = 20.dp,
) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = start, end = end)
            .height(KanakkuSizes.hairline)
            .background(KanakkuTheme.colors.line),
    )
}

@KanakkuPreviews
@Composable
private fun HeadingsPreview() {
    PreviewSurface {
        Column(Modifier.padding(vertical = 16.dp)) {
            SectionHeading("Card bills")
            DayHeader(title = "Today", totalPaise = 207_170)
            DayHeader(title = "Wed, 18 Nov", totalPaise = -129_900)
            DayHeader(title = "Thu, 19 Nov")
            Hairline(Modifier.padding(top = 16.dp))
            Hairline(Modifier.padding(top = 16.dp), start = 20.dp)
        }
    }
}
