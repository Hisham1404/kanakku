package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.ui.format.relativeDateTime
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Everything the Accounts tab shows: cards with their bills, then bank accounts.
 *
 * @property totalOwedPaise what all the cards owe together.
 * @property cards the cards, the overdue ones first.
 */
data class AccountsUiState(
    val totalOwedPaise: Long,
    val cards: List<CardAccountItem>,
    val bankAccounts: List<BankAccountItem>,
)

/**
 * One card on Accounts.
 *
 * @property name the card's full name: "ICICI Bank Credit Card ••5518".
 * @property owedPaise what the card owes now: the right column.
 * @property daysOverdue how late the last bill is, when it is [LastBill.Due] with a due date:
 *   above 0 is overdue. Null otherwise.
 * @property unbilledForeign spend since the statement with no rupee amount yet ("USD 15.00").
 */
data class CardAccountItem(
    val cardId: Long,
    val name: String,
    val owedPaise: Long,
    val lastBill: LastBill,
    val daysOverdue: Long?,
    val unbilledPaise: Long,
    val unbilledForeign: ForeignMoney?,
    val nextStatementOn: LocalDate?,
) {
    /** True when the last bill is past its due date: the only red on the screen. */
    val isOverdue: Boolean get() = lastBill is LastBill.Due && (daysOverdue ?: 0) > 0
}

/**
 * One bank account on Accounts.
 *
 * @property balancePaise the balance its bank's latest SMS gave, or null when none has.
 * @property asOf when its bank's latest SMS gave the balance: "today, 9:14 am"; null with no balance.
 */
data class BankAccountItem(
    val accountId: Long,
    val name: String,
    val balancePaise: Long?,
    val asOf: String?,
)

/** Builds [AccountsUiState] as of [today]. */
fun buildAccountsUiState(
    cards: List<CardAccount>,
    bankAccounts: List<BankAccount>,
    today: LocalDate,
): AccountsUiState {
    val cardItems = cards.map { card ->
        val bill = card.lastBill
        CardAccountItem(
            cardId = card.id,
            name = card.fullName,
            owedPaise = card.owedPaise,
            lastBill = bill,
            daysOverdue = (bill as? LastBill.Due)?.dueOn?.let { ChronoUnit.DAYS.between(it, today) },
            unbilledPaise = card.unbilledPaise,
            unbilledForeign = card.unbilledForeign,
            nextStatementOn = card.nextStatementOn,
        )
    }
    return AccountsUiState(
        totalOwedPaise = cards.sumOf { it.owedPaise },
        // sortedBy keeps the cards' own order among equals, so this only lifts overdue ones.
        cards = cardItems.sortedBy { if (it.isOverdue) 0 else 1 },
        bankAccounts = bankAccounts.map { account ->
            BankAccountItem(
                accountId = account.id,
                name = account.fullName,
                balancePaise = account.balancePaise,
                asOf = account.balanceAsOf?.let { relativeDateTime(it, today) },
            )
        },
    )
}
