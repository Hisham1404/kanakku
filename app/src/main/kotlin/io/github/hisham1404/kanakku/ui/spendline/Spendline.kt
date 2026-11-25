package io.github.hisham1404.kanakku.ui.spendline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.components.KanakkuPreviews
import io.github.hisham1404.kanakku.ui.components.PreviewSurface
import io.github.hisham1404.kanakku.ui.components.inlineMoney
import io.github.hisham1404.kanakku.ui.format.formatMoney
import io.github.hisham1404.kanakku.ui.model.SampleSpendline
import io.github.hisham1404.kanakku.ui.model.SpendlineData
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * The two chart sizes (design kit 7), in dp from the chart's top: where ₹0's baseline sits and
 * where the date labels' baseline sits. The scale's top is 12 dp down on both.
 *
 * @property showsPreviousTotal Home names last month's total at the top right ("October
 * ₹54,880"); Insights leaves that to [SpendlineLegend].
 */
enum class SpendlineSize(
    val height: Dp,
    val baseline: Dp,
    val labelBaseline: Dp,
    val showsPreviousTotal: Boolean,
) {
    Home(height = 164.dp, baseline = 140.dp, labelBaseline = 160.dp, showsPreviousTotal = true),
    Insights(height = 220.dp, baseline = 192.dp, labelBaseline = 212.dp, showsPreviousTotal = false),
}

private val ScaleTop = 12.dp

/**
 * The spendline (design kit 7): this month's running spend as a bold ink step line up to
 * today's marigold dot, over last month's whole line in thin ink-3, with three date labels.
 * It spans the width between the gutters; each day gets 1/31 of it (12 dp at the boards' width).
 *
 * @param contentDescription the chart in one sentence for screen readers, built by the screen:
 * "Spendline: ₹43,842 spent by today, 23 November, ₹757 less than by 23 October. October ended
 * at ₹54,880." While amounts are hidden the chart says "Spendline: amounts hidden" instead.
 */
@Composable
fun Spendline(
    data: SpendlineData,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: SpendlineSize = SpendlineSize.Home,
) {
    val colors = KanakkuTheme.colors
    val hidden = KanakkuTheme.hideAmounts
    val spoken = if (hidden) stringResource(R.string.spendline_hidden) else contentDescription
    val todayLabel = stringResource(R.string.spendline_today)
    val startLabel = "1 ${data.monthShortName}"
    val endLabel = "${data.daysInMonth} ${data.monthShortName}"
    val previousTotal = data.previousMonthPaise.lastOrNull()
    // While amounts are hidden the label names the month alone ("October"), as on HomeHidden.
    val previousLabel = previousTotal?.let { total ->
        if (hidden) {
            data.previousMonthName
        } else {
            "${data.previousMonthName} " + formatMoney(total, wholeRupees = true).text
        }
    }
    // remember keeps the value across redraws, and works it out again only when data changes.
    val scaleTop = remember(data) {
        SpendlineGeometry.scaleTopPaise(data.currentMonthPaise, data.previousMonthPaise)
    }
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = KanakkuType.caption
    val todayStyle = KanakkuType.caption.copy(fontWeight = FontWeight.SemiBold)
    // Inside the Canvas, "size" means the canvas's own size, so the chart size gets another name.
    val chart = size

    // A Canvas is a blank area to draw on, like an HTML canvas, but redrawn by Compose.
    // Modifiers apply in order, like CSS rules: full width, the gutters, then the chart's height.
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .height(size.height)
            .clearAndSetSemantics { this.contentDescription = spoken },
    ) {
        val dayWidth = this.size.width / SpendlineGeometry.DAY_SLOTS
        val baseY = chart.baseline.toPx()
        val scale = ChartScale(base = baseY, top = ScaleTop.toPx(), maxPaise = scaleTop)

        // ₹0's baseline: a 1 dp line whose top edge is the baseline.
        val lineY = baseY + 0.5.dp.toPx()
        drawLine(colors.line, Offset(0f, lineY), Offset(this.size.width, lineY), 1.dp.toPx())

        // Last month, thin and quiet.
        drawStepLine(
            points = SpendlineGeometry.stepPoints(data.previousMonthPaise, dayWidth, scale),
            color = colors.ink3,
            stroke = Stroke(width = 1.25.dp.toPx(), join = StrokeJoin.Round),
        )

        // A past month is over: no today's dot, no guide and no "Today" label (decision 17).
        val today = if (data.endsToday) SpendlineGeometry.todayPoint(data.currentMonthPaise, dayWidth, scale) else null
        // The dashed guide from just under today's dot down to the baseline. A dot on or near
        // the baseline (nothing spent yet, or refunds ahead of spend) has no room for one.
        if (today != null && today.y + 8.dp.toPx() < baseY) {
            drawLine(
                color = colors.ink3,
                start = Offset(today.x, today.y + 8.dp.toPx()),
                end = Offset(today.x, baseY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())),
            )
        }

        // This month, bold, up to today.
        drawStepLine(
            points = SpendlineGeometry.stepPoints(data.currentMonthPaise, dayWidth, scale),
            color = colors.ink,
            stroke = Stroke(width = 2.5.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round),
        )

        if (today != null) {
            val center = Offset(today.x, today.y)
            drawCircle(colors.accent, radius = 6.dp.toPx(), center = center)
            drawCircle(colors.accentRing, radius = 6.dp.toPx(), center = center, style = Stroke(2.dp.toPx()))
        }

        // Labels. SVG places text by its baseline, so each is moved up by its own baseline.
        val labelY = chart.labelBaseline.toPx()
        val start = textMeasurer.measure(startLabel, labelStyle)
        val end = textMeasurer.measure(endLabel, labelStyle)
        val endLeft = data.daysInMonth * dayWidth - end.size.width
        var showStart = true
        var showEnd = true
        if (today != null) {
            val todayText = textMeasurer.measure(todayLabel, todayStyle)
            val todayWidth = todayText.size.width.toFloat()
            val todayLeft = (today.x - todayWidth / 2).coerceIn(0f, this.size.width - todayWidth)
            // Near the start or the end of the month, "Today" would overlap a date: drop that date.
            val gap = 8.dp.toPx()
            showStart = start.size.width + gap <= todayLeft
            showEnd = todayLeft + todayWidth + gap <= endLeft
            drawLabel(todayText, colors.ink, todayLeft, labelY)
        }
        if (showStart) drawLabel(start, colors.ink2, 0f, labelY)
        if (showEnd) drawLabel(end, colors.ink2, endLeft, labelY)

        if (chart.showsPreviousTotal && previousLabel != null) {
            drawEndAnchoredLabel(
                textMeasurer = textMeasurer,
                text = previousLabel,
                style = labelStyle,
                color = colors.ink2,
                right = this.size.width,
                baseline = ScaleTop.toPx(),
            )
        }
    }
}

/** Draws a step line through [points]. */
private fun DrawScope.drawStepLine(points: List<ChartPoint>, color: Color, stroke: Stroke) {
    if (points.isEmpty()) return
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
    }
    drawPath(path = path, color = color, style = stroke)
}

/** Draws measured text with its left edge at [left] and its baseline at [baseline]. */
private fun DrawScope.drawLabel(text: TextLayoutResult, color: Color, left: Float, baseline: Float) {
    drawText(text, color = color, topLeft = Offset(left, baseline - text.firstBaseline))
}

/** Draws [text] so it ends at [right], like SVG's `text-anchor: end`. */
private fun DrawScope.drawEndAnchoredLabel(
    textMeasurer: TextMeasurer,
    text: String,
    style: TextStyle,
    color: Color,
    right: Float,
    baseline: Float,
) {
    val measured = textMeasurer.measure(text, style)
    drawLabel(measured, color, right - measured.size.width, baseline)
}

/**
 * The key under the Insights spendline (design kit 7): a short swatch for each line and its
 * words, 20 dp apart. "November so far ₹43,842" (the amount in ink, semibold) by a solid ink
 * swatch; "October ₹54,880" by a thin ink-3 one. Place it 16 dp under the chart.
 *
 * @param currentLabel "November so far".
 * @param previousLabel "October".
 */
@Composable
fun SpendlineLegend(
    currentLabel: String,
    currentPaise: Long,
    previousLabel: String,
    previousPaise: Long,
    modifier: Modifier = Modifier,
) {
    val colors = KanakkuTheme.colors
    val currentAmount = inlineMoney(currentPaise, wholeRupees = true)
    val previousAmount = inlineMoney(previousPaise, wholeRupees = true)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        LegendItem(swatchHeight = 2.5.dp, swatchColor = colors.ink, roundedSwatch = true) {
            Text(
                text = buildAnnotatedString {
                    append("$currentLabel ")
                    withStyle(SpanStyle(color = colors.ink, fontWeight = FontWeight.SemiBold)) {
                        append(currentAmount)
                    }
                },
                style = KanakkuType.caption,
                color = colors.ink2,
            )
        }
        LegendItem(swatchHeight = 1.25.dp, swatchColor = colors.ink3, roundedSwatch = false) {
            Text(
                text = "$previousLabel $previousAmount",
                style = KanakkuType.caption,
                color = colors.ink2,
            )
        }
    }
}

@Composable
private fun LegendItem(
    swatchHeight: Dp,
    swatchColor: Color,
    roundedSwatch: Boolean,
    label: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(width = 16.dp, height = swatchHeight)
                .clip(if (roundedSwatch) RoundedCornerShape(2.dp) else RoundedCornerShape(0.dp))
                .background(swatchColor),
        )
        label()
    }
}

@KanakkuPreviews
@Composable
private fun SpendlineHomePreview() {
    PreviewSurface {
        Spendline(
            data = SampleSpendline,
            contentDescription = "Spendline: ₹43,842 spent by today, 23 November, " +
                "₹757 less than by 23 October. October ended at ₹54,880.",
            modifier = Modifier.padding(vertical = 16.dp),
        )
    }
}

@KanakkuPreviews
@Composable
private fun SpendlineInsightsPreview() {
    PreviewSurface {
        Column(Modifier.padding(vertical = 16.dp)) {
            Spendline(
                data = SampleSpendline,
                contentDescription = "Spendline: ₹43,842 spent by today, 23 November.",
                size = SpendlineSize.Insights,
            )
            SpendlineLegend(
                currentLabel = "November so far",
                currentPaise = 4_384_200,
                previousLabel = "October",
                previousPaise = 5_488_000,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

@KanakkuPreviews
@Composable
private fun SpendlineHiddenPreview() {
    PreviewSurface(hideAmounts = true) {
        Spendline(
            data = SampleSpendline,
            contentDescription = "",
            modifier = Modifier.padding(vertical = 16.dp),
        )
    }
}
