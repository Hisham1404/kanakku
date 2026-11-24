package io.github.hisham1404.kanakku.ui.format

import org.junit.Test
import kotlin.test.assertEquals

/**
 * The money formatter against the design kit's rules (section 5). Every value below is invented
 * or from the design's data sheet.
 */
class MoneyFormatTest {

    @Test
    fun zeroShowsNoSignAndNoPaise() {
        assertEquals(MoneyText(sign = "", rupees = "0", paise = ""), formatMoney(0))
        assertEquals("₹0", formatMoney(0, plus = true).text)
    }

    @Test
    fun paiseShowOnlyWhenNotZero() {
        assertEquals("₹1,385.50", formatMoney(138_550).text)
        assertEquals("₹43,842", formatMoney(4_384_200).text)
        assertEquals("₹17.70", formatMoney(1_770).text)
        assertEquals(MoneyText(sign = "", rupees = "0", paise = ".05"), formatMoney(5))
        assertEquals("₹0.99", formatMoney(99).text)
    }

    @Test
    fun paiseAreKeptSeparateForTheirLighterStyle() {
        val money = formatMoney(138_550)
        assertEquals("1,385", money.rupees)
        assertEquals(".50", money.paise)
    }

    @Test
    fun groupsTheIndianWay() {
        assertEquals("₹999", formatMoney(99_900).text)
        assertEquals("₹1,000", formatMoney(100_000).text)
        assertEquals("₹99,999", formatMoney(9_999_900).text)
        assertEquals("₹1,00,000", formatMoney(10_000_000).text)
        assertEquals("₹1,85,000", formatMoney(18_500_000).text)
        assertEquals("₹1,24,560.40", formatMoney(12_456_040).text)
    }

    @Test
    fun groupsCrores() {
        assertEquals("₹1,00,00,000", formatMoney(1_000_000_000).text)
        assertEquals("₹12,34,56,789.01", formatMoney(123_456_789_01).text)
    }

    @Test
    fun negativesUseARealMinusSign() {
        assertEquals("−₹1,299", formatMoney(-129_900).text)
        assertEquals("−", formatMoney(-1).sign)
        assertEquals("−₹0.01", formatMoney(-1).text)
    }

    @Test
    fun moneyInGetsAPlus() {
        assertEquals("+₹1,85,000", formatMoney(18_500_000, plus = true).text)
        // A refund is money in too.
        assertEquals("+₹1,299", formatMoney(129_900, plus = true).text)
    }

    @Test
    fun negativeWinsOverPlus() {
        assertEquals("−₹50", formatMoney(-5_000, plus = true).text)
    }

    @Test
    fun heroTruncatesToWholeRupeesWithoutRounding() {
        assertEquals("₹43,842", formatMoney(4_384_260, wholeRupees = true).text)
        assertEquals("₹43,842", formatMoney(4_384_299, wholeRupees = true).text)
    }

    @Test
    fun wholeRupeesBelowOneRupeeShowsZeroWithoutASign() {
        assertEquals("₹0", formatMoney(-50, wholeRupees = true).text)
        assertEquals("₹0", formatMoney(99, plus = true, wholeRupees = true).text)
    }

    @Test
    fun hiddenReplacesTheDigitsAndKeepsTheSign() {
        assertEquals(MoneyText(sign = "", rupees = "••••", paise = ""), formatMoney(138_550, hidden = true))
        assertEquals("₹••••", formatMoney(4_384_260, wholeRupees = true, hidden = true).text)
        assertEquals("+₹••••", formatMoney(18_500_000, plus = true, hidden = true).text)
        assertEquals("−₹••••", formatMoney(-129_900, hidden = true).text)
    }

    @Test
    fun handlesTheSmallestLong() {
        // −9,223,372,036,854,775,808 paise has no positive twin in a Long; the text path copes.
        assertEquals("−₹92,23,37,20,36,85,47,758.08", formatMoney(Long.MIN_VALUE).text)
    }

    @Test
    fun foreignAmountsAlwaysShowTwoDecimals() {
        assertEquals("USD 15.00", formatForeign("USD", 1_500))
        assertEquals("USD 0.05", formatForeign("USD", 5))
        assertEquals("USD 1,234.56", formatForeign("USD", 123_456))
        assertEquals("USD ••••", formatForeign("USD", 1_500, hidden = true))
    }

    @Test
    fun groupIndianSplitsThreeThenPairs() {
        assertEquals("0", groupIndian("0"))
        assertEquals("123", groupIndian("123"))
        assertEquals("1,234", groupIndian("1234"))
        assertEquals("12,34,567", groupIndian("1234567"))
        assertEquals("2,00,000", groupIndian("200000"))
    }
}
