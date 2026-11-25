package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.Category
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.ui.format.fullDate
import io.github.hisham1404.kanakku.ui.format.monthName
import io.github.hisham1404.kanakku.ui.format.shortDateTime
import io.github.hisham1404.kanakku.ui.format.timeOfDay

/** Whether a transaction counts in its month's spend, and whether you can change that. */
sealed interface SpendCounting {

    /**
     * Spend, a fee, cash or a refund in rupees: the switch shows [counted] (it is in the month's
     * spend), and you can flip it.
     */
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
 * @property canChangeCategory true for the kinds that get a category: spends, refunds, fees and
 * cash withdrawals. The other kinds get none (Income, Self-transfer and so on show the kind), so
 * there is nothing to choose.
 * @property categories what "Change" offers (see [pickableCategories]).
 * @property offersSpendActions true when "Mark as transfer" and "Split" are offered: for money
 * that went out as spend (see [isMoneySpent]).
 * @property canRemember true when a new category can come with "Always put X in Y", as in Review
 * (decision 22): the payee is known. A payee with no UPI ID and no merchant key teaches nothing.
 */
data class TransactionDetailUiState(
    val transaction: LedgerTransaction,
    val dateTimeText: String,
    val monthName: String,
    val counting: SpendCounting,
    val smsTimeText: String?,
    val canChangeCategory: Boolean,
    val categories: List<Category>,
    val offersSpendActions: Boolean,
    val canRemember: Boolean = false,
)

/** Builds [TransactionDetailUiState] for [transaction], with the category list [categories]. */
fun buildTransactionDetailUiState(
    transaction: LedgerTransaction,
    categories: List<Category>,
): TransactionDetailUiState {
    val counting = when {
        !canCountAsSpend(transaction.kind) -> SpendCounting.NotSpend
        transaction.amountPaise == null -> SpendCounting.NoRupeeAmount
        else -> SpendCounting.YourChoice(counted = transaction.counting.countsInSpend)
    }
    val date = transaction.dateTime.toLocalDate()
    return TransactionDetailUiState(
        transaction = transaction,
        dateTimeText = "${fullDate(date)}, ${timeOfDay(transaction.dateTime.toLocalTime())}",
        monthName = monthName(date),
        counting = counting,
        smsTimeText = transaction.sms?.let { shortDateTime(it.receivedAt) },
        canChangeCategory = Categories.isCategorised(transaction.kind),
        categories = pickableCategories(categories),
        offersSpendActions = isMoneySpent(transaction.kind),
        canRemember = transaction.payeeKey != null,
    )
}

/**
 * True for money that went out as spend: spends, fees and cash withdrawals. Only these can be
 * marked as a transfer or split; a refund, income and the kinds that are never spend cannot.
 */
fun isMoneySpent(kind: Kind): Boolean = when (kind) {
    Kind.SPEND, Kind.FEE, Kind.CASH_WITHDRAWAL -> true
    Kind.REFUND, Kind.INCOME, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT -> false
}

/**
 * True for the kinds that can count as spend: spends, fees, cash withdrawals and the refunds that
 * take spend down. Income, self-transfers, card bills and investments never do (CLAUDE.md rule 6).
 * `when` names every kind, so a new kind must choose here (decision 6).
 */
fun canCountAsSpend(kind: Kind): Boolean = when (kind) {
    Kind.SPEND, Kind.FEE, Kind.CASH_WITHDRAWAL, Kind.REFUND -> true
    Kind.INCOME, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT -> false
}

/**
 * The categories you can pick for a payment, in the order of [categories], for the "All
 * categories" sheet. Cash is left out: only cash withdrawals use it, and their kind gives it.
 */
fun pickableCategories(categories: List<Category>): List<Category> =
    categories.filter { it.key != Categories.CASH }
