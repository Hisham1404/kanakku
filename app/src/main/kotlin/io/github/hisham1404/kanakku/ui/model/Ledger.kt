package io.github.hisham1404.kanakku.ui.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

// The ledger as the screens read it. Plain Kotlin, with no Android, Compose or Room types:
// FakeLedgerSource fills these with the design's invented data, and the database will fill
// them later. Money is always a Long count of paise (CLAUDE.md rule 2).

// An enum class is a fixed list of values, like a TypeScript string union.
/**
 * What a transaction is. It decides whether the money counts as spend (CLAUDE.md rule 6: not
 * everything is spending).
 */
enum class TransactionKind {
    /** Money out that counts as spend, bank fees and cash withdrawals included. */
    Spend,

    /** Money back from a shop. It lowers the month's spend. */
    Refund,

    /** Money in, such as a salary. Never spend. */
    Income,

    /** Money moved between your own accounts. Not spend. */
    SelfTransfer,

    /** Paying a card's bill. Not spend: the card's purchases counted when they happened. */
    CardBill,

    /** Money put into investments. Not spend. */
    Investment,
}

// A data class is a plain value holder: Kotlin writes equals, hashCode and toString for it.
/**
 * An amount that an SMS gave only in another currency, such as "USD 15.00".
 *
 * @property minorUnits hundredths of the currency (cents for USD).
 */
data class ForeignMoney(val currencyCode: String, val minorUnits: Long)

/**
 * One transaction. Amounts, dates, accounts and direction come from the SMS parser, never from a
 * model (CLAUDE.md rule 3).
 *
 * @property title the merchant, person or UPI ID, as the rows show it.
 * @property amountPaise the amount in paise, or null when the SMS gave only a [foreign] amount.
 * @property accountLabel the account's short label: "ICICI ••7302", "slice card ••6064".
 * @property foreign the amount in another currency, for an SMS with no rupee amount.
 * @property needsReview true while its category waits in the review inbox.
 * @property accountName the account's full name, where a screen names it: "ICICI Bank Credit
 * Card ••5518". Without one, the short label stands in.
 * @property channel how the money moved, when the SMS says so: UPI, IMPS, NEFT, an ATM.
 * @property reason why it has its category: the categoriser layer that decided.
 * @property sms the SMS it was read from (CLAUDE.md rule 4), or null for a cash spend you added.
 * @property linkedAccountLabel for a self-transfer or a card bill, the account on the other side
 * (the two sides that `linked_txn_id` joins, CLAUDE.md rule 6): "SBI ••2649".
 * @property excludedFromSpend true when you turned off "Counted in November spend" for it.
 */
data class LedgerTransaction(
    val id: Long,
    val dateTime: LocalDateTime,
    val title: String,
    val category: Category,
    val kind: TransactionKind,
    val amountPaise: Long?,
    val accountLabel: String,
    val foreign: ForeignMoney? = null,
    val needsReview: Boolean = false,
    // A default value may use an earlier parameter, so the label stands in for a missing name.
    val accountName: String = accountLabel,
    val channel: PaymentChannel? = null,
    val reason: CategoryReason = CategoryReason.MerchantList,
    val sms: OriginalSms? = null,
    val linkedAccountLabel: String? = null,
    val excludedFromSpend: Boolean = false,
)

/** How the money moved, as the SMS says. Review shows it after the account: "ICICI ••7302, UPI". */
enum class PaymentChannel(val label: String) {
    Upi("UPI"),
    UpiAutopay("UPI autopay"),
    Imps("IMPS"),
    Neft("NEFT"),
    Atm("ATM"),
}

/**
 * The bank SMS a transaction was read from, kept as evidence (CLAUDE.md rule 4).
 *
 * @property sender the SMS sender ID: "VM-ICICIT".
 * @property body the message as it came, with account digits already masked by the bank.
 * @property templateName the template that read it: "ICICI card".
 * @property templateVersion that template's version, so old messages can be read again when a
 * template improves.
 */
data class OriginalSms(
    val sender: String,
    val receivedAt: LocalDateTime,
    val body: String,
    val templateName: String,
    val templateVersion: Int,
)

/**
 * Where a card's last bill stands.
 *
 * A sealed interface is a closed set of cases, like a TypeScript union: a `when` over it must
 * handle every case, and the compiler checks that.
 */
sealed interface LastBill {
    /** No statement has come yet. A `data object` is a single value with a readable name. */
    data object Awaiting : LastBill

    /** The last bill was paid. */
    data class Paid(val amountPaise: Long, val paidOn: LocalDate) : LastBill

    /** The last bill is waiting to be paid by [dueOn]. */
    data class Due(val amountPaise: Long, val dueOn: LocalDate) : LastBill
}

/**
 * A credit card.
 *
 * @property shortLabel the label in rows: "ICICI card ••5518".
 * @property fullName the name where a screen names the card itself: "ICICI Bank Credit Card ••5518".
 * @property owedPaise everything the card owes now: an unpaid bill plus what is not billed yet.
 * @property unbilledPaise rupee spend since the last statement.
 * @property nextStatementOn the day the next statement comes.
 * @property unbilledForeign spend since the last statement that has no rupee amount yet.
 */
data class CardAccount(
    val id: Long,
    val shortLabel: String,
    val fullName: String,
    val owedPaise: Long,
    val lastBill: LastBill,
    val unbilledPaise: Long,
    val nextStatementOn: LocalDate,
    val unbilledForeign: ForeignMoney? = null,
)

/** A bank account, with the balance its bank's latest SMS gave. */
data class BankAccount(
    val id: Long,
    val fullName: String,
    val balancePaise: Long,
    val balanceAsOf: LocalDateTime,
)

// Extension properties and functions add members to a class from outside it, read like fields:
// transaction.countsAsSpend.

/**
 * True when the transaction counts in the month's spend: spend and refunds with a rupee amount,
 * unless you left it out. An amount still in another currency counts nowhere until it has a
 * rupee value.
 */
val LedgerTransaction.countsAsSpend: Boolean
    get() = amountPaise != null && !excludedFromSpend &&
        (kind == TransactionKind.Spend || kind == TransactionKind.Refund)

/** What the transaction adds to spend, in paise: its amount, less for a refund, else 0. */
val LedgerTransaction.spendPaise: Long
    get() {
        val amount = amountPaise ?: return 0
        if (excludedFromSpend) return 0
        return when (kind) {
            TransactionKind.Spend -> amount
            TransactionKind.Refund -> -amount
            TransactionKind.Income,
            TransactionKind.SelfTransfer,
            TransactionKind.CardBill,
            TransactionKind.Investment,
            -> 0
        }
    }

/** The month the transaction falls in. */
val LedgerTransaction.month: YearMonth
    get() = YearMonth.from(dateTime)

/** How a row shows the amount (design kit 5): money out, money in, not spend, or foreign. */
fun LedgerTransaction.displayAmount(): DisplayAmount {
    val foreignAmount = foreign
    if (amountPaise == null && foreignAmount != null) {
        return DisplayAmount.Foreign(foreignAmount.currencyCode, foreignAmount.minorUnits)
    }
    val style = when {
        // Left out of spend by you, so it looks like the other money that is not spend.
        excludedFromSpend -> AmountKind.NotSpend
        kind == TransactionKind.Spend -> AmountKind.Out
        kind == TransactionKind.Refund || kind == TransactionKind.Income -> AmountKind.In
        else -> AmountKind.NotSpend
    }
    return DisplayAmount.Rupees(amountPaise ?: 0, style)
}

/**
 * The running spend for each day of [month], from day 1 to [lastDay]: entry 0 is the spend by
 * the end of day 1, entry 1 by the end of day 2, and so on. Refunds bring it down.
 */
fun cumulativeSpend(
    transactions: List<LedgerTransaction>,
    month: YearMonth,
    lastDay: Int,
): List<Long> {
    val perDay = LongArray(lastDay)
    for (transaction in transactions) {
        val day = transaction.dateTime.dayOfMonth
        if (transaction.month == month && day <= lastDay) {
            perDay[day - 1] += transaction.spendPaise
        }
    }
    val running = ArrayList<Long>(lastDay)
    var total = 0L
    for (spend in perDay) {
        total += spend
        running += total
    }
    return running
}
