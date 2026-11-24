package io.github.hisham1404.kanakku.ui.model

import org.junit.Test
import kotlin.test.assertEquals

/** The cash sheet's number pad: what each key does, and the paise it adds up to. */
class TypedAmountTest {

    // Presses the keys in [keys] in turn: digits, "." for the point and "<" for delete.
    private fun type(keys: String): TypedAmount =
        keys.fold(TypedAmount()) { amount, key ->
            when (key) {
                '.' -> amount.typePoint()
                '<' -> amount.deleteLast()
                else -> amount.typeDigit(key.digitToInt())
            }
        }

    @Test
    fun theBoardsTwoHundredAndForty() {
        val amount = type("240")
        assertEquals("240", amount.display)
        assertEquals(24_000L, amount.paise)
    }

    @Test
    fun nothingTypedIsZero() {
        assertEquals("0", TypedAmount().display)
        assertEquals(0L, TypedAmount().paise)
    }

    @Test
    fun paiseShowAsTyped() {
        assertEquals("1,234.5", type("1234.5").display)
        assertEquals(1_23_450L, type("1234.5").paise)
        assertEquals("1,234.", type("1234.").display)
        assertEquals(1_23_400L, type("1234.").paise)
        assertEquals(1_23_405L, type("1234.05").paise)
    }

    @Test
    fun aPointOnItsOwnStartsWithZero() {
        assertEquals("0.", type(".").display)
        assertEquals(50L, type(".5").paise)
    }

    @Test
    fun onlyTwoDigitsAfterThePointAndOnePoint() {
        assertEquals("1.23", type("1.234").display)
        assertEquals("1.23", type("1..23").display)
    }

    @Test
    fun aLeadingZeroIsReplaced() {
        assertEquals("5", type("05").display)
        assertEquals("0", type("00").display)
    }

    @Test
    fun atMostSevenRupeeDigits() {
        val amount = type("999999999")
        assertEquals("99,99,999", amount.display)
        // ₹99,99,999 is 99,99,99,900 paise.
        assertEquals(99_99_99_900L, amount.paise)
    }

    @Test
    fun deleteRemovesTheLastKey() {
        assertEquals("24", type("240<").display)
        assertEquals("12", type("12.<").display)
        assertEquals("0", type("5<").display)
        assertEquals("0", type("<").display)
    }

    @Test
    fun saveNeedsAnAmountAboveZero() {
        assertEquals(false, QuickAddUiState().canSave)
        assertEquals(false, QuickAddUiState(amount = type("0.0")).canSave)
        assertEquals(true, QuickAddUiState(amount = type("240")).canSave)
        assertEquals(false, QuickAddUiState(amount = type("240"), saving = true).canSave)
    }
}
