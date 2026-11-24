package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.model.DisplayAmount
import io.github.hisham1404.kanakku.ui.theme.KanakkuShapes
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

// A data class is a plain value holder; @Immutable promises Compose it never changes.
/**
 * One short fact line with a 16 dp icon before it: "Due 21 Nov, 2 days overdue",
 * "Unbilled, statement on 3 Dec". Build amounts inside [text] with [inlineMoney], so they hide
 * with the others.
 *
 * @param danger true for the overdue bill only: the text and icon turn red, weight 500.
 */
@Immutable
data class StatusText(
    val text: String,
    val glyph: ImageVector,
    val danger: Boolean = false,
)

/** A [StatusText] drawn as a line: 16 dp icon, 5 dp gap, 14/20 text (design kit 6.11). */
@Composable
fun StatusLine(status: StatusText, modifier: Modifier = Modifier) {
    val colors = KanakkuTheme.colors
    val color = if (status.danger) colors.danger else colors.ink2
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        KanakkuIcon(status.glyph, size = 16.dp, tint = color)
        Text(
            text = status.text,
            style = if (status.danger) {
                KanakkuType.secondary.copy(fontWeight = FontWeight.Medium)
            } else {
                KanakkuType.secondary
            },
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A card's bill on Home (design kit 6.11): card tile, card label, the status line, and on the
 * right the figure the status names (the overdue bill, the unbilled amount, or a foreign amount
 * with "not in ₹ yet").
 *
 * An overdue status (`status.danger`) puts the row on the red band, which steps 12 dp out into
 * the gutter while its content stays on the gutter; the tile turns page-coloured there.
 */
@Composable
fun CardBillRow(
    title: String,
    status: StatusText,
    amount: DisplayAmount,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KanakkuTheme.colors
    val overdue = status.danger
    // Modifiers apply in order, left to right, like CSS rules: size, then shape, then fill, and so on.
    val rowModifier = if (overdue) {
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(KanakkuShapes.well)
            .background(colors.dangerSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
    } else {
        modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clickable(onClick = onClick)
    }
    Row(
        modifier = rowModifier.heightIn(min = KanakkuSizes.billRow),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
    ) {
        GlyphTile(KanakkuGlyphs.Card, onBand = overdue)
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = KanakkuType.rowTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            StatusLine(status)
        }
        AmountColumn(amount = amount)
    }
}

/**
 * A card on the Accounts screen (design kit 6.11): three lines with the tile at the top. The
 * title line holds the card's name and what it owes now, with "owed" under the amount; the
 * [facts] follow as status lines ("Last bill ₹21,540, paid 18 Nov", then "Unbilled ...").
 *
 * @param showDivider draws the inset hairline above; every card after the first.
 */
@Composable
fun CardAccountRow(
    title: String,
    owedPaise: Long,
    facts: List<StatusText>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showDivider: Boolean = false,
) {
    Box(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
        ) {
            GlyphTile(KanakkuGlyphs.Card)
            CardTextColumn(title = title, owedPaise = owedPaise, facts = facts)
        }
        if (showDivider) {
            Hairline(Modifier.align(Alignment.TopStart))
        }
    }
}

/**
 * An overdue card on the Accounts screen, with an action on its red band (design kit 6.11): the
 * row, then [actionLabel] as an outlined button on the text column, and the band ends 12 dp
 * under it. Facts that are not overdue go under the band, in ink-2 at the text column.
 *
 * @param actionDescription the button's spoken name, which names the card: "Mark paid, slice
 * card ••6064".
 */
@Composable
fun OverdueCardBlock(
    title: String,
    owedPaise: Long,
    overdue: StatusText,
    onClick: () -> Unit,
    actionLabel: String,
    actionDescription: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    factsBelow: List<StatusText> = emptyList(),
) {
    val colors = KanakkuTheme.colors
    Column(modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .clip(KanakkuShapes.well)
                .background(colors.dangerSoft),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = KanakkuSizes.billRow)
                    .clickable(onClick = onClick)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
            ) {
                GlyphTile(KanakkuGlyphs.Card, onBand = true)
                CardTextColumn(title = title, owedPaise = owedPaise, facts = listOf(overdue))
            }
            KanakkuOutlinedButton(
                text = actionLabel,
                onClick = onAction,
                modifier = Modifier
                    .padding(start = 66.dp, bottom = 12.dp)
                    .semantics { contentDescription = actionDescription },
            )
        }
        factsBelow.forEach { fact ->
            StatusLine(
                status = fact,
                modifier = Modifier.padding(
                    start = KanakkuSizes.textColumnStart,
                    top = 8.dp,
                    end = 20.dp,
                ),
            )
        }
    }
}

/** The text column shared by the Accounts card rows: name and amount, then the facts. */
@Composable
private fun RowScope.CardTextColumn(
    title: String,
    owedPaise: Long,
    facts: List<StatusText>,
) {
    Column(Modifier.weight(1f)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = title,
                style = KanakkuType.rowTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            RowAmount(paise = owedPaise)
        }
        facts.forEachIndexed { index, fact ->
            if (index == 0) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusLine(fact, Modifier.weight(1f))
                    StatusNote(stringResource(R.string.owed))
                }
            } else {
                StatusLine(fact)
            }
        }
    }
}

@KanakkuPreviews
@Composable
private fun CardBillRowPreview() {
    PreviewSurface {
        Column(Modifier.padding(vertical = 8.dp)) {
            CardBillRow(
                title = "slice card ••6064",
                status = StatusText("Due 21 Nov, 2 days overdue", KanakkuGlyphs.Alert, danger = true),
                amount = DisplayAmount.Rupees(431_000),
                onClick = {},
            )
            CardBillRow(
                title = "ICICI card ••5518",
                status = StatusText("Unbilled, statement on 3 Dec", KanakkuGlyphs.Calendar),
                amount = DisplayAmount.Rupees(543_950),
                onClick = {},
            )
            CardBillRow(
                title = "Edge+ card ••9142",
                status = StatusText("Unbilled, statement on 28 Nov", KanakkuGlyphs.Calendar),
                amount = DisplayAmount.Foreign("USD", 1_500),
                onClick = {},
            )
        }
    }
}

@KanakkuPreviews
@Composable
private fun CardAccountRowsPreview() {
    PreviewSurface {
        Column(Modifier.padding(vertical = 8.dp)) {
            CardAccountRow(
                title = "ICICI Bank Credit Card ••5518",
                owedPaise = 543_950,
                facts = listOf(
                    StatusText("Last bill ${inlineMoney(2_154_000)}, paid 18 Nov", KanakkuGlyphs.Check),
                    StatusText(
                        "Unbilled ${inlineMoney(543_950)}, statement on 3 Dec",
                        KanakkuGlyphs.Calendar,
                    ),
                ),
                onClick = {},
            )
            OverdueCardBlock(
                title = "slice card ••6064",
                owedPaise = 922_240,
                overdue = StatusText(
                    "${inlineMoney(431_000)} due 21 Nov, 2 days overdue",
                    KanakkuGlyphs.Alert,
                    danger = true,
                ),
                onClick = {},
                actionLabel = "Mark paid",
                actionDescription = "Mark paid, slice card ••6064",
                onAction = {},
                factsBelow = listOf(
                    StatusText(
                        "Unbilled ${inlineMoney(491_240)}, statement on 5 Dec",
                        KanakkuGlyphs.Calendar,
                    ),
                ),
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}
