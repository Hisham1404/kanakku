package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.categoryGlyph
import io.github.hisham1404.kanakku.ui.icons.kindGlyph
import io.github.hisham1404.kanakku.ui.model.AmountKind
import io.github.hisham1404.kanakku.ui.model.DisplayAmount
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * One transaction in a list (design kit 6.8): glyph tile, merchant and "Category, account", and
 * the amount on the right with an optional status under it. The whole row is one tap target.
 *
 * This is stateless: it shows what it is given and reports taps through [onClick]. The screen
 * owns the data, so data flows one way, down into rows, and events flow back up.
 *
 * @param subtitle "Groceries, ICICI ••7302", with a comma, never a middle dot.
 * @param glyph the category line's glyph, usually `CategoryLabel.glyph`.
 * @param needsReview shows "Review" with a marigold dot under the amount.
 * @param muted for a row left out of the totals (decision 40): the title in ink-2 instead of ink.
 * Give it a muted [amount] and say why in [subtitle].
 * @param showDivider draws the inset hairline above the row; every row after a list's first.
 */
@Composable
fun TransactionRow(
    title: String,
    subtitle: String,
    glyph: ImageVector,
    amount: DisplayAmount,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    needsReview: Boolean = false,
    muted: Boolean = false,
    showDivider: Boolean = false,
) {
    Box(modifier.fillMaxWidth()) {
        // Modifiers apply in order, left to right, like CSS rules: size, then shape, then fill, and so on.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = KanakkuSizes.rowTwoLine)
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
        ) {
            GlyphTile(glyph)
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = KanakkuType.rowTitle,
                    color = if (muted) KanakkuTheme.colors.ink2 else KanakkuTheme.colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = KanakkuType.secondary,
                    color = KanakkuTheme.colors.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AmountColumn(amount = amount, needsReview = needsReview)
        }
        if (showDivider) {
            Hairline(Modifier.align(Alignment.TopStart))
        }
    }
}

@KanakkuPreviews
@Composable
private fun TransactionRowPreview() {
    PreviewSurface {
        Column {
            DayHeader(title = "Today", totalPaise = 207_170)
            // Invented UPI IDs end in @okexample, never a real bank's handle.
            TransactionRow(
                title = "nimbus.pay@okexample",
                subtitle = "Uncategorised, ICICI ••7302",
                glyph = KanakkuGlyphs.Uncategorised,
                amount = DisplayAmount.Rupees(115_000),
                onClick = {},
                needsReview = true,
            )
            TransactionRow(
                title = "SMS alert charges",
                subtitle = "Fees, SBI ••2649",
                glyph = categoryGlyph(Categories.FEES),
                amount = DisplayAmount.Rupees(1_770),
                onClick = {},
                showDivider = true,
            )
            TransactionRow(
                title = "Starline Advisory",
                subtitle = "Income, ICICI ••7302",
                glyph = kindGlyph(Kind.INCOME),
                amount = DisplayAmount.Rupees(18_500_000, AmountKind.In),
                onClick = {},
                showDivider = true,
            )
            TransactionRow(
                title = "To SBI ••2649",
                subtitle = "Self-transfer, ICICI ••7302",
                glyph = kindGlyph(Kind.SELF_TRANSFER),
                amount = DisplayAmount.Rupees(2_500_000, AmountKind.NotSpend),
                onClick = {},
                showDivider = true,
            )
            TransactionRow(
                title = "Figma",
                subtitle = "Subscriptions, Edge+ card ••9142",
                glyph = categoryGlyph(Categories.SUBSCRIPTIONS),
                amount = DisplayAmount.Foreign("USD", 1_500),
                onClick = {},
                showDivider = true,
            )
            // Left out of the totals (decision 40): muted, with the reason in place of the category.
            TransactionRow(
                title = "Hilltop Stores",
                subtitle = "Card or account not added, slice card ••6064",
                glyph = categoryGlyph(Categories.GROCERIES),
                amount = DisplayAmount.Rupees(42_000, AmountKind.NotSpend),
                onClick = {},
                muted = true,
                showDivider = true,
            )
        }
    }
}
