package io.github.hisham1404.kanakku.ui.spendline

import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The spendline's geometry against the design kit's exact SVG paths (section 7), drawn from the
 * data sheet's invented November and October totals.
 */
class SpendlineGeometryTest {

    private val november = rupees(
        18649, 19933, 20079, 22079, 23258, 23823, 26169, 28968, 31968, 32810, 32959, 33171,
        33171, 34670, 34670, 35058, 35558, 34259, 34259, 35815, 37518, 41770, 43842,
    )
    private val october = rupees(
        18000, 18640, 18640, 19950, 22150, 22150, 23130, 25580, 28580, 29000, 29000, 30640,
        31400, 31400, 34290, 34820, 36000, 36000, 40120, 40810, 42260, 42260, 44600, 45460,
        48470, 48470, 49740, 50280, 52480, 53460, 54880,
    )

    // At the boards' 372 dp chart width each of the 31 day slots is 12 dp.
    private val dayWidth = 12f
    private val homeScale = ChartScale(base = 140f, top = 12f, maxPaise = 6_000_000)
    private val insightsScale = ChartScale(base = 192f, top = 12f, maxPaise = 6_000_000)

    @Test
    fun scaleTopIsSixtyThousandRupeesForTheSampleMonths() {
        assertEquals(6_000_000L, SpendlineGeometry.scaleTopPaise(november, october))
    }

    @Test
    fun homeNovemberMatchesTheKit() {
        assertMatches(HOME_NOVEMBER, SpendlineGeometry.stepPoints(november, dayWidth, homeScale))
    }

    @Test
    fun homeOctoberMatchesTheKit() {
        assertMatches(HOME_OCTOBER, SpendlineGeometry.stepPoints(october, dayWidth, homeScale))
    }

    @Test
    fun insightsNovemberMatchesTheKit() {
        assertMatches(INSIGHTS_NOVEMBER, SpendlineGeometry.stepPoints(november, dayWidth, insightsScale))
    }

    @Test
    fun insightsOctoberMatchesTheKit() {
        assertMatches(INSIGHTS_OCTOBER, SpendlineGeometry.stepPoints(october, dayWidth, insightsScale))
    }

    @Test
    fun todaysDotSitsAtTheEndOfThisMonthsLine() {
        val home = SpendlineGeometry.todayPoint(november, dayWidth, homeScale)!!
        assertClose(276f, home.x)
        assertClose(46.5f, home.y)
        val insights = SpendlineGeometry.todayPoint(november, dayWidth, insightsScale)!!
        assertClose(276f, insights.x)
        assertClose(60.5f, insights.y)
        assertNull(SpendlineGeometry.todayPoint(emptyList(), dayWidth, homeScale))
    }

    @Test
    fun anEmptyMonthDrawsNothing() {
        assertTrue(SpendlineGeometry.stepPoints(emptyList(), dayWidth, homeScale).isEmpty())
    }

    @Test
    fun oneDayIsAFlatStep() {
        val points = SpendlineGeometry.stepPoints(listOf(3_000_000L), dayWidth, homeScale)
        assertEquals(listOf(ChartPoint(0f, 76f), ChartPoint(12f, 76f)), points)
    }

    @Test
    fun aMonthThatStartsWithARefundStaysOnTheBaseline() {
        // Day 1 holds only a ₹200 refund, so the running total starts at −₹200; day 2 adds
        // ₹700 of spend, which brings it to ₹500. The scale tops out at its ₹1,000 minimum.
        val month = listOf(-20_000L, 50_000L)
        val scale = ChartScale(
            base = 140f,
            top = 12f,
            maxPaise = SpendlineGeometry.scaleTopPaise(month, emptyList()),
        )
        assertEquals(
            listOf(ChartPoint(0f, 140f), ChartPoint(12f, 140f), ChartPoint(12f, 76f), ChartPoint(24f, 76f)),
            SpendlineGeometry.stepPoints(month, dayWidth, scale),
        )
        // While the month is still below ₹0, today's dot sits on the baseline too.
        assertEquals(ChartPoint(12f, 140f), SpendlineGeometry.todayPoint(listOf(-20_000L), dayWidth, scale))
    }

    @Test
    fun niceCeilingRoundsUpToARoundFigure() {
        assertEquals(6_000_000L, SpendlineGeometry.niceCeiling(5_488_000))
        assertEquals(6_000_000L, SpendlineGeometry.niceCeiling(6_000_000))
        assertEquals(15_000_000L, SpendlineGeometry.niceCeiling(14_000_000))
        assertEquals(10_000_000L, SpendlineGeometry.niceCeiling(8_000_001))
        assertEquals(250_000L, SpendlineGeometry.niceCeiling(200_001))
    }

    @Test
    fun niceCeilingNeverGoesBelowOneThousandRupees() {
        assertEquals(100_000L, SpendlineGeometry.niceCeiling(0))
        assertEquals(100_000L, SpendlineGeometry.niceCeiling(-500))
        assertEquals(100_000L, SpendlineGeometry.niceCeiling(99_999))
    }

    private fun rupees(vararg values: Long): List<Long> = values.map { it * 100 }

    /** Compares points with a kit path such as "M0 100.2 H12 V97.5 ...", rounded to 0.1 dp. */
    private fun assertMatches(kitPath: String, points: List<ChartPoint>) {
        val expected = parsePath(kitPath)
        assertEquals(expected.size, points.size, "point count")
        expected.zip(points).forEachIndexed { index, (want, got) ->
            assertClose(want.x, got.x, "x of point $index")
            assertClose(want.y, got.y, "y of point $index")
        }
    }

    // The kit rounds to one decimal, so allow just over half of 0.1.
    private fun assertClose(expected: Float, actual: Float, message: String = "") {
        assertTrue(abs(expected - actual) <= 0.06f, "$message: expected $expected, got $actual")
    }

    /** Reads an SVG path made of one M, then H and V commands, into its corner points. */
    private fun parsePath(path: String): List<ChartPoint> {
        val tokens = path.split(" ")
        var x = tokens[0].removePrefix("M").toFloat()
        var y = tokens[1].toFloat()
        val points = mutableListOf(ChartPoint(x, y))
        for (token in tokens.drop(2)) {
            when (token.first()) {
                'H' -> x = token.drop(1).toFloat()
                'V' -> y = token.drop(1).toFloat()
                else -> error("Unexpected path command: $token")
            }
            points += ChartPoint(x, y)
        }
        return points
    }

    private companion object {
        const val HOME_NOVEMBER = "M0 100.2 H12 V97.5 H24 V97.2 H36 V92.9 H48 V90.4 H60 V89.2 " +
            "H72 V84.2 H84 V78.2 H96 V71.8 H108 V70 H120 V69.7 H132 V69.2 H144 V69.2 H156 V66 " +
            "H168 V66 H180 V65.2 H192 V64.1 H204 V66.9 H216 V66.9 H228 V63.6 H240 V60 H252 V50.9 " +
            "H264 V46.5 H276"

        const val HOME_OCTOBER = "M0 101.6 H12 V100.2 H24 V100.2 H36 V97.4 H48 V92.7 H60 V92.7 " +
            "H72 V90.7 H84 V85.4 H96 V79 H108 V78.1 H120 V78.1 H132 V74.6 H144 V73 H156 V73 " +
            "H168 V66.8 H180 V65.7 H192 V63.2 H204 V63.2 H216 V54.4 H228 V52.9 H240 V49.8 " +
            "H252 V49.8 H264 V44.9 H276 V43 H288 V36.6 H300 V36.6 H312 V33.9 H324 V32.7 H336 V28 " +
            "H348 V26 H360 V22.9 H372"

        const val INSIGHTS_NOVEMBER = "M0 136.1 H12 V132.2 H24 V131.8 H36 V125.8 H48 V122.2 " +
            "H60 V120.5 H72 V113.5 H84 V105.1 H96 V96.1 H108 V93.6 H120 V93.1 H132 V92.5 " +
            "H144 V92.5 H156 V88 H168 V88 H180 V86.8 H192 V85.3 H204 V89.2 H216 V89.2 H228 V84.6 " +
            "H240 V79.4 H252 V66.7 H264 V60.5 H276"

        const val INSIGHTS_OCTOBER = "M0 138 H12 V136.1 H24 V136.1 H36 V132.2 H48 V125.5 " +
            "H60 V125.5 H72 V122.6 H84 V115.3 H96 V106.3 H108 V105 H120 V105 H132 V100.1 " +
            "H144 V97.8 H156 V97.8 H168 V89.1 H180 V87.5 H192 V84 H204 V84 H216 V71.6 H228 V69.6 " +
            "H240 V65.2 H252 V65.2 H264 V58.2 H276 V55.6 H288 V46.6 H300 V46.6 H312 V42.8 " +
            "H324 V41.2 H336 V34.6 H348 V31.6 H360 V27.4 H372"
    }
}
