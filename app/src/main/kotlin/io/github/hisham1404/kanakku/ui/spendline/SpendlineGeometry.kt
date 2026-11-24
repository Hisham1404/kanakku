package io.github.hisham1404.kanakku.ui.spendline

// Plain Kotlin with no Android or Compose imports, so the chart's geometry can be unit tested
// against the design kit's own numbers (section 7). Amounts stay Long paise; only the final
// positions on screen are Floats, because they are drawing coordinates, not money.

// A data class is a plain value holder: Kotlin writes equals, hashCode and toString for it.
/** A point on the chart: x to the right and y down from the chart's top left, as in SVG. */
data class ChartPoint(val x: Float, val y: Float)

/**
 * The chart's vertical scale: ₹0 sits at [base] and [maxPaise] at [top], with a straight line
 * between. On Home's chart (in dp) base is 140 and top is 12; on Insights' base is 192.
 */
data class ChartScale(val base: Float, val top: Float, val maxPaise: Long) {
    /**
     * The y for an amount: y = base − amount × (base − top) ÷ maxPaise. A total below ₹0, such
     * as a month that starts with a refund, sits on the baseline instead of dropping into the
     * date labels under it; the words above the chart still say the true amount.
     */
    fun y(paise: Long): Float {
        // coerceAtLeast(0) turns anything below 0 into 0, like Math.max(paise, 0).
        val drawn = paise.coerceAtLeast(0)
        return base - (drawn.toFloat() / maxPaise.toFloat()) * (base - top)
    }
}

// An object is a single shared instance: call its functions as SpendlineGeometry.stepPoints(...).
/** The spendline's shape, as numbers. [Spendline] draws it. */
object SpendlineGeometry {
    /** Day slots across the chart, one per day of the longest month: 12 dp each at 372 dp. */
    const val DAY_SLOTS = 31

    /** The smallest scale top, ₹1,000, so a quiet start to a month does not fill the chart. */
    const val MIN_SCALE_PAISE = 100_000L

    // Round figures for the top of the scale, in tenths of a power of ten: 1, 1.5, 2, 2.5 ...
    private val NICE_TENTHS = longArrayOf(10, 15, 20, 25, 30, 40, 50, 60, 80, 100)

    /**
     * The step line through one month's cumulative daily totals: flat across each day, then
     * straight up (or down, after a refund) to the next day's total. It starts at day 1's total
     * with no riser from ₹0, and ends at the right edge of the last day given.
     *
     * The same shape as the kit's paths "M0 y0 H12 V y1 H24 V y2 ... H(12 × days)".
     *
     * @param cumulativePaise running totals, day 1 first.
     * @param dayWidth the width of one day's slot (12 at the boards' 372 dp chart).
     */
    fun stepPoints(
        cumulativePaise: List<Long>,
        dayWidth: Float,
        scale: ChartScale,
    ): List<ChartPoint> {
        if (cumulativePaise.isEmpty()) return emptyList()
        val points = mutableListOf<ChartPoint>()
        var y = scale.y(cumulativePaise[0])
        points += ChartPoint(0f, y)
        for (day in 1 until cumulativePaise.size) {
            val x = day * dayWidth
            points += ChartPoint(x, y) // across the day before
            y = scale.y(cumulativePaise[day])
            points += ChartPoint(x, y) // then up or down to this day's total
        }
        points += ChartPoint(cumulativePaise.size * dayWidth, y)
        return points
    }

    /** Where today's dot goes: the end of this month's line. Null before there is any data. */
    fun todayPoint(cumulativePaise: List<Long>, dayWidth: Float, scale: ChartScale): ChartPoint? {
        if (cumulativePaise.isEmpty()) return null
        return ChartPoint(cumulativePaise.size * dayWidth, scale.y(cumulativePaise.last()))
    }

    /**
     * The top of the scale for both lines: the largest total on either, rounded up to a round
     * figure. The data sheet's October ends at ₹54,880, so its scale tops out at ₹60,000.
     */
    fun scaleTopPaise(current: List<Long>, previous: List<Long>): Long =
        niceCeiling(maxOf(current.maxOrNull() ?: 0L, previous.maxOrNull() ?: 0L))

    /**
     * Rounds [paise] up to the next round figure: 1, 1.5, 2, 2.5, 3, 4, 5, 6 or 8 times a power of
     * ten. ₹54,880 becomes ₹60,000 and ₹1,40,000 becomes ₹1,50,000. Never below [MIN_SCALE_PAISE].
     */
    fun niceCeiling(paise: Long): Long {
        if (paise <= MIN_SCALE_PAISE) return MIN_SCALE_PAISE
        // The largest power of ten that is not more than paise.
        var magnitude = 1L
        while (magnitude <= paise / 10) magnitude *= 10
        for (tenths in NICE_TENTHS) {
            val candidate = magnitude * tenths / 10
            if (candidate >= paise) return candidate
        }
        return magnitude * 10
    }
}
