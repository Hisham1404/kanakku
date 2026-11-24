package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.format.HIDDEN_HERO_DIGITS
import io.github.hisham1404.kanakku.ui.format.LocalHideAmounts
import io.github.hisham1404.kanakku.ui.format.MoneyText
import io.github.hisham1404.kanakku.ui.format.RUPEE
import io.github.hisham1404.kanakku.ui.format.formatForeign
import io.github.hisham1404.kanakku.ui.format.formatMoney
import io.github.hisham1404.kanakku.ui.model.AmountKind
import io.github.hisham1404.kanakku.ui.model.DisplayAmount
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

// Every amount on screen is drawn by a function in this file, from a Long count of paise, through
// the one formatter (formatMoney). Each reads the hide-amounts switch itself, so screens pass plain
// paise and never decide how an amount looks.

/**
 * Formats [paise] for running text, with a full-size ₹: "Last bill ₹21,540, paid 18 Nov" or the
 * Home chart's "October ₹54,880". While amounts are hidden it gives "₹••••".
 */
@Composable
@ReadOnlyComposable
fun inlineMoney(paise: Long, plus: Boolean = false, wholeRupees: Boolean = false): String =
    formatMoney(
        paise = paise,
        plus = plus,
        wholeRupees = wholeRupees,
        // .current reads the switch that KanakkuTheme provides (a CompositionLocal, like React context).
        hidden = LocalHideAmounts.current,
    ).text

/** What a screen reader says for an amount: the amount itself, or "amount hidden". */
@Composable
@ReadOnlyComposable
private fun spokenAmount(money: MoneyText, hidden: Boolean): String =
    if (hidden) stringResource(R.string.amount_hidden) else money.text

/**
 * The small raised ₹ before a row amount or a day total (design kit 5). It shares the digits'
 * baseline, is drawn 2 dp higher (like CSS `vertical-align: 2px`) and leaves 1 dp before the
 * digits. The lift is a drawing offset, so it never moves the line's baseline.
 */
@Composable
private fun RowScope.RaisedRupee(style: TextStyle, color: Color) {
    Text(
        text = RUPEE,
        style = style,
        color = color,
        // Modifiers apply in order, left to right, like CSS rules: size, then shape, then fill, and so on.
        modifier = Modifier
            .alignByBaseline()
            .padding(end = 1.dp)
            .graphicsLayer { translationY = -2.dp.toPx() },
    )
}

/** The rupees, then the paise (if any) in weight 400 and [paiseColor]: "1,385" + ".50". */
private fun digitsWithPaise(money: MoneyText, paiseColor: Color): AnnotatedString =
    buildAnnotatedString {
        append(money.rupees)
        if (money.paise.isNotEmpty()) {
            withStyle(SpanStyle(fontWeight = FontWeight.Normal, color = paiseColor)) {
                append(money.paise)
            }
        }
    }

/**
 * A rupee amount on the right of a row: 16/22, tabular digits, small raised ₹ (design kit 5).
 *
 * - [AmountKind.Out]: no sign, ink, weight 600.
 * - [AmountKind.In]: "+" before the ₹, ink. Never green.
 * - [AmountKind.NotSpend]: ink-2 at weight 500.
 */
@Composable
fun RowAmount(
    paise: Long,
    modifier: Modifier = Modifier,
    kind: AmountKind = AmountKind.Out,
) {
    val colors = KanakkuTheme.colors
    val hidden = KanakkuTheme.hideAmounts
    val money = formatMoney(paise, plus = kind == AmountKind.In, hidden = hidden)
    val muted = kind == AmountKind.NotSpend
    val style = if (muted) KanakkuType.rowAmountMuted else KanakkuType.rowAmount
    val color = if (muted) colors.ink2 else colors.ink
    val spoken = spokenAmount(money, hidden)

    // clearAndSetSemantics replaces what the pieces would say with one clear sentence.
    Row(modifier.clearAndSetSemantics { contentDescription = spoken }) {
        if (money.sign.isNotEmpty()) {
            Text(money.sign, style = style, color = color, modifier = Modifier.alignByBaseline())
        }
        RaisedRupee(KanakkuType.rowRupee.copy(fontWeight = style.fontWeight), color)
        Text(
            text = digitsWithPaise(money, colors.ink2),
            style = style,
            color = color,
            modifier = Modifier.alignByBaseline(),
        )
    }
}

/**
 * An amount the SMS gave only in another currency: "USD 15.00" in ink-2 at weight 500 (design
 * kit 5). It has no rupee value yet, so it counts nowhere. Hidden: "USD ••••".
 */
@Composable
fun ForeignAmount(
    currencyCode: String,
    minorUnits: Long,
    modifier: Modifier = Modifier,
) {
    val hidden = KanakkuTheme.hideAmounts
    val text = formatForeign(currencyCode, minorUnits, hidden = hidden)
    val spoken = if (hidden) stringResource(R.string.amount_hidden) else text
    Text(
        text = text,
        style = KanakkuType.rowAmountMuted,
        color = KanakkuTheme.colors.ink2,
        maxLines = 1,
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
    )
}

/**
 * A day's total in a day header: "₹2,071.70 spent", 14/20 ink-2, with an 11 dp raised ₹ (design
 * kit 5). A day whose refunds beat its spend shows a real minus: "−₹1,299 spent".
 *
 * @param suffix the word after the amount; "spent" unless given.
 */
@Composable
fun DayTotal(
    paise: Long,
    modifier: Modifier = Modifier,
    suffix: String = stringResource(R.string.day_total_suffix),
) {
    val colors = KanakkuTheme.colors
    val hidden = KanakkuTheme.hideAmounts
    val money = formatMoney(paise, hidden = hidden)
    val style = KanakkuType.dayTotal
    val spoken = if (hidden) stringResource(R.string.amount_hidden) else "${money.text} $suffix"
    val digits = buildAnnotatedString {
        append(money.rupees)
        if (money.paise.isNotEmpty()) {
            withStyle(SpanStyle(fontWeight = FontWeight.Normal)) { append(money.paise) }
        }
        append(" ")
        append(suffix)
    }
    Row(modifier.clearAndSetSemantics { contentDescription = spoken }) {
        if (money.sign.isNotEmpty()) {
            Text(money.sign, style = style, color = colors.ink2, modifier = Modifier.alignByBaseline())
        }
        RaisedRupee(KanakkuType.dayTotalRupee, colors.ink2)
        Text(digits, style = style, color = colors.ink2, modifier = Modifier.alignByBaseline())
    }
}

/**
 * The Home hero: "₹43,842" with the digits at 80/80 bold and a 44 dp ₹ at their top (design
 * kit 5). Whole rupees only, truncated, never rounded.
 *
 * Hidden: the ₹ plus "••••••" at 64 sp, lifted 13 dp so the dots and the ₹ share a centre line.
 * The screen wraps this in the link that opens the month's transactions and gives that link the
 * full spoken sentence.
 */
@Composable
fun HeroAmount(
    paise: Long,
    modifier: Modifier = Modifier,
) {
    val colors = KanakkuTheme.colors
    val hidden = KanakkuTheme.hideAmounts
    val money = formatMoney(paise, wholeRupees = true, hidden = hidden)
    val spoken = spokenAmount(money, hidden)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.Top,
    ) {
        if (money.sign.isNotEmpty()) {
            Text(money.sign, style = KanakkuType.display, color = colors.ink)
        }
        Text(
            text = RUPEE,
            style = KanakkuType.displayRupee,
            color = colors.ink,
            modifier = Modifier.padding(top = 6.dp, end = 4.dp),
        )
        if (hidden) {
            Text(
                text = HIDDEN_HERO_DIGITS,
                style = KanakkuType.display.copy(fontSize = 64.sp, letterSpacing = 0.04.em),
                color = colors.ink,
                modifier = Modifier.offset(y = (-13).dp),
            )
        } else {
            Text(money.rupees, style = KanakkuType.display, color = colors.ink)
        }
    }
}

/**
 * One big amount on a detail screen, a review card or the cash sheet: digits 44/48 bold with a
 * 24 dp ₹ at their top, and paise in weight 400 ink-2 (design kit 5).
 *
 * @param showCaret true while the number pad is typing into it (QuickAdd): a 2 x 36 dp ink bar
 * after the digits.
 * @param plus "+" before money that came in (income, a refund), as in the rows.
 */
@Composable
fun LargeAmount(
    paise: Long,
    modifier: Modifier = Modifier,
    showCaret: Boolean = false,
    plus: Boolean = false,
) {
    val colors = KanakkuTheme.colors
    val hidden = KanakkuTheme.hideAmounts
    val money = formatMoney(paise, plus = plus, hidden = hidden)
    val spoken = spokenAmount(money, hidden)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.Top,
    ) {
        if (money.sign.isNotEmpty()) {
            Text(money.sign, style = KanakkuType.amountLarge, color = colors.ink)
        }
        Text(
            text = RUPEE,
            style = KanakkuType.amountLargeRupee,
            color = colors.ink,
            modifier = Modifier.padding(top = 5.dp, end = 3.dp),
        )
        Text(digitsWithPaise(money, colors.ink2), style = KanakkuType.amountLarge, color = colors.ink)
        if (showCaret) {
            Box(
                Modifier
                    .padding(start = 3.dp, top = 6.dp)
                    .size(width = 2.dp, height = 36.dp)
                    .background(colors.ink),
            )
        }
    }
}

/**
 * A transaction's amount, large, on the transaction screen and Review: rupees as [LargeAmount]
 * ("+" for money in), or an amount the SMS gave only in another currency in ink-2 with "not in ₹
 * yet" under it (design kit 5).
 */
@Composable
fun DetailAmount(amount: DisplayAmount, modifier: Modifier = Modifier) {
    when (amount) {
        is DisplayAmount.Rupees -> LargeAmount(
            paise = amount.paise,
            plus = amount.kind == AmountKind.In,
            modifier = modifier,
        )
        is DisplayAmount.Foreign -> Column(modifier) {
            Text(
                text = formatForeign(amount.currencyCode, amount.minorUnits, KanakkuTheme.hideAmounts),
                style = KanakkuType.amountLarge,
                color = KanakkuTheme.colors.ink2,
            )
            StatusNote(stringResource(R.string.not_in_rupees_yet))
        }
    }
}

/** "Review" in ink after a review dot, under a row amount (design kit 6.8). */
@Composable
fun ReviewMarker(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        ReviewDot()
        Text(
            text = stringResource(R.string.review_marker),
            style = KanakkuType.status,
            color = KanakkuTheme.colors.ink,
        )
    }
}

/** A quiet note under a row amount, 13/20 ink-2: "not in ₹ yet", "owed" (design kit 6.8). */
@Composable
fun StatusNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = KanakkuType.statusMuted,
        color = KanakkuTheme.colors.ink2,
        maxLines = 1,
        modifier = modifier,
    )
}

/**
 * The right-hand column of a row (design kit 6.8): a 42 dp block, so the amount always sits on
 * the title's line and a status sits under it, on the second line.
 *
 * The status is "Review" when [needsReview]; otherwise "not in ₹ yet" for a foreign amount;
 * otherwise [note] (such as "owed") if given.
 */
@Composable
fun AmountColumn(
    amount: DisplayAmount,
    modifier: Modifier = Modifier,
    needsReview: Boolean = false,
    note: String? = null,
) {
    Column(
        modifier = modifier.heightIn(min = 42.dp),
        horizontalAlignment = Alignment.End,
    ) {
        // A `when` over a sealed interface must cover every case, and the compiler checks it.
        when (amount) {
            is DisplayAmount.Rupees -> RowAmount(amount.paise, kind = amount.kind)
            is DisplayAmount.Foreign -> ForeignAmount(amount.currencyCode, amount.minorUnits)
        }
        when {
            needsReview -> ReviewMarker()
            amount is DisplayAmount.Foreign -> StatusNote(stringResource(R.string.not_in_rupees_yet))
            note != null -> StatusNote(note)
        }
    }
}

@KanakkuPreviews
@Composable
private fun AmountsPreview() {
    PreviewSurface {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HeroAmount(paise = 4_384_260)
            LargeAmount(paise = 138_550)
            RowAmount(paise = 138_550)
            RowAmount(paise = 18_500_000, kind = AmountKind.In)
            RowAmount(paise = 2_500_000, kind = AmountKind.NotSpend)
            ForeignAmount(currencyCode = "USD", minorUnits = 1_500)
            DayTotal(paise = 207_170)
            DayTotal(paise = -129_900)
            AmountColumn(DisplayAmount.Rupees(74_000), needsReview = true)
        }
    }
}

@KanakkuPreviews
@Composable
private fun AmountsHiddenPreview() {
    PreviewSurface(hideAmounts = true) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HeroAmount(paise = 4_384_260)
            RowAmount(paise = 138_550)
            ForeignAmount(currencyCode = "USD", minorUnits = 1_500)
            DayTotal(paise = 207_170)
        }
    }
}
