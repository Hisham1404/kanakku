package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.ui.format.fullDate
import io.github.hisham1404.kanakku.ui.format.monthName
import io.github.hisham1404.kanakku.ui.format.shortDateTime
import io.github.hisham1404.kanakku.ui.format.timeOfDay

/** Whether a transaction counts in its month's spend, and whether you can change that. */
sealed interface SpendCounting {

    /** Spend or a refund in rupees: the switch shows [counted], and you can flip it. */
    data class YourChoice(val counted: Boolean) : SpendCounting

    /** Money that is never spend, such as income or a self-transfer: its kind says why. */
    data object NotSpend : SpendCounting

    /** The SMS gave the amount only in another currency, so nothing in rupees can count yet. */
    data object NoRupeeAmount : SpendCounting
}

/**
 * Everything the transaction screen shows (the TransactionDetail board).
 *
 * @property dateTimeText "Saturday 21 November, 8:42 pm".
 * @property monthName the transaction's month, for "Counted in November spend".
 * @property smsTimeText when its SMS came, "21 Nov, 8:42 pm", or null when it has no SMS.
 * @property canChangeCategory true for spend and refunds. The other kinds take their category
 * from the kind (Income, Self-transfer and so on), so there is nothing to choose.
 */
data class TransactionDetailUiState(
    val transaction: LedgerTransaction,
    val dateTimeText: String,
    val monthName: String,
    val counting: SpendCounting,
    val smsTimeText: String?,
    val canChangeCategory: Boolean,
)

/** Builds [TransactionDetailUiState] for [transaction]. */
fun buildTransactionDetailUiState(transaction: LedgerTransaction): TransactionDetailUiState {
    val isSpendKind = transaction.kind == TransactionKind.Spend ||
        transaction.kind == TransactionKind.Refund
    val counting = when {
        !isSpendKind -> SpendCounting.NotSpend
        transaction.amountPaise == null -> SpendCounting.NoRupeeAmount
        else -> SpendCounting.YourChoice(counted = !transaction.excludedFromSpend)
    }
    val date = transaction.dateTime.toLocalDate()
    return TransactionDetailUiState(
        transaction = transaction,
        dateTimeText = "${fullDate(date)}, ${timeOfDay(transaction.dateTime.toLocalTime())}",
        monthName = monthName(date),
        counting = counting,
        smsTimeText = transaction.sms?.let { shortDateTime(it.receivedAt) },
        canChangeCategory = isSpendKind,
    )
}

/**
 * The categories you can pick for spend, in the order the "All categories" sheet lists them.
 * The kinds' own labels (Income, Self-transfer, Card bill, Refund, Investment) are left out, so
 * a pick can never disagree with the kind, and so is Cash, which only cash withdrawals use.
 */
val SpendCategories: List<Category> = listOf(
    Category.FoodAndDrinks,
    Category.Groceries,
    Category.Shopping,
    Category.Transport,
    Category.Fuel,
    Category.Bills,
    Category.Subscriptions,
    Category.Entertainment,
    Category.Health,
    Category.PersonalCare,
    Category.Rent,
    Category.People,
    Category.Fees,
    Category.Other,
)
