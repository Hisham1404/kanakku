package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.Category
import io.github.hisham1404.kanakku.ui.format.groupIndian

/** The most whole-rupee digits the cash sheet takes: up to ₹99,99,999. */
const val MAX_CASH_RUPEE_DIGITS = 7

/**
 * An amount being typed on the cash sheet's number pad, kept as the keys pressed ("240",
 * "1234.5"), so a point or a zero just typed still shows. It turns into paise with whole-number
 * maths only, never Float or Double (CLAUDE.md rule 2).
 *
 * Each key returns a new TypedAmount instead of changing this one, like an immutable update
 * in a web state store.
 *
 * @property keys the digits and point typed so far: at most [MAX_CASH_RUPEE_DIGITS] digits
 * before the point and two after it.
 */
data class TypedAmount(val keys: String = "") {

    private val hasPoint: Boolean get() = '.' in keys
    private val rupeeDigits: String get() = keys.substringBefore('.')
    private val paiseDigits: String get() = if (hasPoint) keys.substringAfter('.') else ""

    /** Adds [digit] (0 to 9), unless the amount is already as long as it may be. */
    fun typeDigit(digit: Int): TypedAmount {
        require(digit in 0..9) { "A key is one digit" }
        return when {
            hasPoint -> if (paiseDigits.length < 2) TypedAmount("$keys$digit") else this
            // A leading zero is replaced, so "0" then "5" is ₹5, not ₹05.
            keys == "0" -> TypedAmount("$digit")
            keys.length >= MAX_CASH_RUPEE_DIGITS -> this
            else -> TypedAmount("$keys$digit")
        }
    }

    /** Adds the decimal point, once; on its own it becomes "0.". */
    fun typePoint(): TypedAmount = when {
        hasPoint -> this
        keys.isEmpty() -> TypedAmount("0.")
        else -> TypedAmount("$keys.")
    }

    /** Removes the last key typed. */
    fun deleteLast(): TypedAmount = TypedAmount(keys.dropLast(1))

    /** The amount in paise: "1234.5" is 1,23,450 paise. Nothing typed is 0. */
    val paise: Long
        get() {
            val rupees = rupeeDigits.toLongOrNull() ?: 0L
            val paise = paiseDigits.padEnd(2, '0').toLong()
            return rupees * 100 + paise
        }

    /**
     * What the sheet shows, without the ₹: "1,234.5" with Indian grouping, the point and the
     * paise exactly as typed so far, and "0" before anything is typed.
     */
    val display: String
        get() {
            val rupees = groupIndian(rupeeDigits.ifEmpty { "0" })
            return if (hasPoint) "$rupees.$paiseDigits" else rupees
        }
}

/** The categories on the cash sheet, by key, in the board's order; Food and dining starts selected. */
val CashCategoryKeys: List<String> = listOf(
    Categories.FOOD,
    Categories.TRANSPORT,
    Categories.GROCERIES,
    Categories.PEOPLE,
    Categories.OTHER,
)

/**
 * The cash sheet's chips: [CashCategoryKeys] as the category list [categories] names them, in the
 * board's order. A key the list does not have is left out.
 */
fun cashChips(categories: List<Category>): List<Category> =
    CashCategoryKeys.mapNotNull { key -> categories.firstOrNull { it.key == key } }

/**
 * Everything the cash sheet shows.
 *
 * @property categoryKey the chosen category's key (decision 13): the spend is saved under it.
 * @property chips the category chips (see [cashChips]).
 * @property saving true while the spend is being added, so a second tap on Save adds nothing.
 * @property saved true once it is in the ledger: the sheet then closes itself.
 */
data class QuickAddUiState(
    val amount: TypedAmount = TypedAmount(),
    val categoryKey: String = CashCategoryKeys.first(),
    val chips: List<Category> = emptyList(),
    val saving: Boolean = false,
    val saved: Boolean = false,
) {
    /** Save needs an amount above zero, once. */
    val canSave: Boolean get() = amount.paise > 0 && !saving && !saved
}
