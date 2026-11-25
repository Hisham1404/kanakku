package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.Category
import io.github.hisham1404.kanakku.parser.categories.cleanMerchant
import io.github.hisham1404.kanakku.parser.ledger.counts
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.LedgerEntry
import io.github.hisham1404.kanakku.parser.ledger.LedgerRow
import io.github.hisham1404.kanakku.parser.ledger.LeftOut
import io.github.hisham1404.kanakku.parser.ledger.ReviewReason
import io.github.hisham1404.kanakku.parser.ledger.leftOut
import io.github.hisham1404.kanakku.parser.ledger.showsInLists
import io.github.hisham1404.kanakku.parser.ledger.spendPaise
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

// The ledger as the screens read it. Plain Kotlin, with no Android, Compose or Room types: the
// parser's own types (Kind, Category, ReviewReason) are used as they are, so the screens and the
// ledger rules never disagree (decisions 6 and 36). FakeLedgerSource fills these with the design's
// invented data, and the database will fill them later. Money is always a Long count of paise
// (CLAUDE.md rule 2).

// A data class is a plain value holder: Kotlin writes equals, hashCode and toString for it.
/**
 * An amount that an SMS gave only in another currency, such as "USD 15.00".
 *
 * @property minorUnits hundredths of the currency (cents for USD).
 */
data class ForeignMoney(val currencyCode: String, val minorUnits: Long)

/**
 * Whether a transaction counts, and what it adds to spend (decision 40). The ledger works it out
 * with the parser's own rules ([counting]), so every screen and every sum agrees with them.
 *
 * @property leftOut why it counts nowhere (not in spend, in no sum and not in the review inbox),
 * or null when it counts.
 * @property showsInLists false for a sure duplicate the pipeline set aside and for a row kept set
 * aside: lists leave those out. A row you left out, or whose card or account is not added, still
 * shows, muted, with [leftOut]'s reason.
 * @property spendPaise what it adds to the month's spend: its amount, minus its amount for a
 * refund, or 0. Every spend sum adds these up.
 * @property leftOutByYouPaise what it would add to spend had you not left it out
 * ([LeftOut.BY_YOU]), for Insights' "Left out by you"; 0 for every other row.
 * @property notSpendPaise what it adds to Insights' "Not counted in spend" ([notSpendPaise]): the
 * amount of income, a transfer between your accounts, a card bill or an investment, counted once
 * per pair; 0 for every other row.
 */
data class Counting(
    val leftOut: LeftOut?,
    val showsInLists: Boolean,
    val spendPaise: Long,
    val leftOutByYouPaise: Long,
    val notSpendPaise: Long = 0,
) {
    /** True when the row counts anywhere. */
    val counts: Boolean get() = leftOut == null

    /**
     * True when the row changes the month's spend: what the Spend filter shows and the
     * "Counted in November spend" switch says. A cash withdrawal while "Count cash withdrawals as
     * spending" is off counts, but not in spend.
     */
    val countsInSpend: Boolean get() = spendPaise != 0L
}

/**
 * [Counting] for [row], by the parser's rules for what counts and what lists show (decision 40):
 * [leftOut], [showsInLists] and [spendPaise] from `parser/ledger/Counting.kt`.
 *
 * @param linked the row [row] is linked to ([LedgerEntry.linkedId]), if any: a refund's spend
 * depends on it.
 * @param countCashWithdrawals the setting "Count cash withdrawals as spending".
 */
fun counting(row: LedgerRow, linked: LedgerRow?, countCashWithdrawals: Boolean): Counting {
    val why = leftOut(row)
    val byYou = if (why == LeftOut.BY_YOU) {
        // What it adds once your "not counted" is taken away again: 0 if it would not count anyway.
        spendPaise(row.copy(byHand = row.byHand.copy(counted = null)), linked, countCashWithdrawals)
    } else {
        0L
    }
    return Counting(
        leftOut = why,
        showsInLists = showsInLists(row),
        spendPaise = spendPaise(row, linked, countCashWithdrawals),
        leftOutByYouPaise = byYou,
        notSpendPaise = notSpendPaise(row, linked),
    )
}

/**
 * What [row] adds to Insights' "Not counted in spend" (decision 40): its amount for income, a
 * transfer between your accounts, a card bill payment or an investment, while it counts; 0 for
 * every other row, and for an amount with no rupee value ([TxnHint.INR_AMOUNT_MISSING]).
 *
 * Both sides of a transfer or a card bill are rows, linked to each other, and the money moved
 * once. So the side that received it, a credit linked to a debit of the same kind, adds nothing
 * while that debit adds the amount. When the debit counts nowhere, such as one from an account
 * that is not added, the credit adds it instead.
 *
 * @param linked the row [row] is linked to ([LedgerEntry.linkedId]), if any.
 */
fun notSpendPaise(row: LedgerRow, linked: LedgerRow?): Long {
    val entry = row.entry
    if (!counts(row) || TxnHint.INR_AMOUNT_MISSING in entry.hints) return 0
    val notSpend = when (entry.kind) {
        Kind.INCOME, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT -> true
        Kind.SPEND, Kind.REFUND, Kind.FEE, Kind.CASH_WITHDRAWAL -> false
    }
    if (!notSpend) return 0
    val debitSideAddsIt = entry.direction == Direction.CREDIT &&
        linked != null &&
        linked.entry.direction == Direction.DEBIT &&
        linked.entry.kind == entry.kind &&
        notSpendPaise(linked, linked = null) != 0L
    return if (debitSideAddsIt) 0 else entry.amountPaise
}

/**
 * One transaction. Amounts, dates, accounts, direction and kind come from the SMS parser and the
 * ledger rules, never from a model (CLAUDE.md rule 3).
 *
 * @property dateTime when it happened. The date is the parser's transaction date
 * ([LedgerEntry.date], the `txn_date` column), which months, days and the month query go by; only
 * the time of day comes from when its SMS arrived (see [rowDateTime]).
 * @property title the merchant, person or UPI ID, as the rows show it.
 * @property kind what it is (decision 36). It decides whether it can count as spend (CLAUDE.md rule
 * 6: not everything is spending) and whether it gets a category.
 * @property category its category, with the name you see, or null: for a kind that gets no
 * category ([Categories.isCategorised]), or a payment no layer could place yet. [categoryLabel]
 * says which.
 * @property amountPaise the amount in paise, or null when the SMS gave only a [foreign] amount.
 * @property accountLabel the account's short label: "ICICI ••7302", "slice card ••6064".
 * @property counting whether it counts, why not, whether lists show it and what it adds to spend
 * (decision 40).
 * @property kindReason why it has its kind, in the parser's plain words: "Cash withdrawn at an
 * ATM".
 * @property reason why it has its category: the categoriser layer that decided. Null for a kind
 * that gets no category.
 * @property review why it waits in the review inbox, or nothing.
 * @property payeeKey the payee its category question is about, so Review can ask once per merchant
 * (decision 18; see [payeeKey]). Null when it names no payee: then it is a question of its own.
 * @property foreign the amount in another currency, for an SMS with no rupee amount. Nothing
 * stores it yet: the transactions table keeps no foreign amount.
 * @property accountName the account's full name, where a screen names it: "ICICI Bank Credit Card
 * ••5518". Without one, the short label stands in.
 * @property channel how the money moved, when the SMS says so: UPI, IMPS, NEFT, an ATM.
 * @property sms the SMS it was read from (CLAUDE.md rule 4), or null for a cash spend you added.
 * @property linkedAccountLabel for a self-transfer or a card bill, the account on the other side
 * (the two sides that `linked_txn_id` joins, CLAUDE.md rule 6): "SBI ••2649".
 */
data class LedgerTransaction(
    val id: Long,
    val dateTime: LocalDateTime,
    val title: String,
    val kind: Kind,
    val category: Category?,
    val amountPaise: Long?,
    val accountLabel: String,
    val counting: Counting,
    val kindReason: String = "",
    val reason: CategoryReason? = null,
    val review: Set<ReviewReason> = emptySet(),
    val payeeKey: String? = null,
    val foreign: ForeignMoney? = null,
    // A default value may use an earlier parameter, so the label stands in for a missing name.
    val accountName: String = accountLabel,
    val channel: PaymentChannel? = null,
    val sms: OriginalSms? = null,
    val linkedAccountLabel: String? = null,
) {
    /** True while it waits in the review inbox, for any [review] reason (the needs_review column). */
    val needsReview: Boolean get() = review.isNotEmpty()

    // A data class prints every property in toString(). This one prints no name, amount, digits or
    // SMS, so a stray log line cannot leak them.
    override fun toString() = "LedgerTransaction(id=$id, kind=$kind, review=$review)"
}

/**
 * When a ledger row happened, as the screens show it: the parser's transaction date, which months
 * and days go by, at the time of day its SMS arrived (for a cash spend, when you entered it).
 */
fun rowDateTime(entry: LedgerEntry): LocalDateTime =
    LocalDateTime.of(entry.date, entry.receivedAt.atZone(IST).toLocalTime())

/**
 * The payee a transaction's category question is about, so Review can ask once per merchant and
 * one answer files every row of it (decision 18): the cleaned merchant key, or else the UPI ID.
 * It cleans the payee as the ledger does when it learns your answer (`cleanMerchant` on the
 * counterparty, UPI ID and channel, as in LedgerRepository.setCategory), and groups as the private
 * ledger report counts the questions.
 *
 * Null when the SMS names no payee at all. Such a row is a question of its own, never part of a
 * group: rows with no payee have nothing in common.
 */
fun payeeKey(counterparty: String?, vpa: String?, channel: Channel?): String? {
    val merchant = cleanMerchant(counterparty, vpa, channel)
    return merchant.key ?: merchant.upiId
}

/**
 * What a transaction's category line says (decision 36). The words for [Uncategorised] and for
 * each kind live in strings.xml; a category's name is data, from the category list.
 *
 * A sealed interface is a closed set of cases, like a TypeScript union: a `when` over it must
 * handle every case, and the compiler checks that.
 */
sealed interface CategoryLabel {
    /** A category, by its name: "Groceries". */
    data class Named(val category: Category) : CategoryLabel

    /** A spend or a refund that no layer could place yet: "Uncategorised". */
    data object Uncategorised : CategoryLabel

    /** A kind that gets no category, by its own name: "Income", "Self-transfer". */
    data class OfKind(val kind: Kind) : CategoryLabel
}

/**
 * The category line for a row of [kind] in [category]: the category when it has one; otherwise
 * "Uncategorised" for a kind that gets a category, and the kind's own name for one that does not.
 */
fun categoryLabel(kind: Kind, category: Category?): CategoryLabel = when {
    category != null -> CategoryLabel.Named(category)
    Categories.isCategorised(kind) -> CategoryLabel.Uncategorised
    else -> CategoryLabel.OfKind(kind)
}

// Extension properties and functions add members to a class from outside it, read like fields:
// transaction.categoryLabel.

/** This transaction's category line (see [categoryLabel]). */
val LedgerTransaction.categoryLabel: CategoryLabel
    get() = categoryLabel(kind, category)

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
) {
    // Like RawMessageEntity, it prints no sender or body, so a stray log line cannot leak the SMS.
    override fun toString() = "OriginalSms(templateName=$templateName, templateVersion=$templateVersion)"
}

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

    /**
     * The last bill is waiting to be paid by [dueOn]: the bill's own due date, or the card's due
     * day when its SMS gives none (decision 26). Null when neither is known.
     */
    data class Due(val amountPaise: Long, val dueOn: LocalDate?) : LastBill
}

/**
 * A credit card.
 *
 * @property shortLabel the label in rows: "ICICI card ••5518".
 * @property fullName the name where a screen names the card itself: "ICICI Bank Credit Card ••5518".
 * @property owedPaise everything the card owes now: an unpaid bill plus what is not billed yet.
 * @property unbilledPaise rupee spend since the last statement.
 * @property nextStatementOn the day the next statement comes, from the card's statement day; null
 *   while you have not given one.
 * @property unbilledForeign spend since the last statement that has no rupee amount yet.
 */
data class CardAccount(
    val id: Long,
    val shortLabel: String,
    val fullName: String,
    val owedPaise: Long,
    val lastBill: LastBill,
    val unbilledPaise: Long,
    val nextStatementOn: LocalDate?,
    val unbilledForeign: ForeignMoney? = null,
)

/**
 * A bank account, with the balance its bank's latest SMS gave. Both are null until an SMS gives
 * one: a balance is never made up (CLAUDE.md rule 3).
 */
data class BankAccount(
    val id: Long,
    val fullName: String,
    val balancePaise: Long?,
    val balanceAsOf: LocalDateTime?,
)

/** The month the transaction falls in: the month of its transaction date. */
val LedgerTransaction.month: YearMonth
    get() = YearMonth.from(dateTime)

/**
 * How a row shows the amount (design kit 5): money out, money in, not spend, or foreign. A row
 * that does not count looks like the other money that is not spend.
 */
fun LedgerTransaction.displayAmount(): DisplayAmount {
    val foreignAmount = foreign
    if (amountPaise == null && foreignAmount != null) {
        return DisplayAmount.Foreign(foreignAmount.currencyCode, foreignAmount.minorUnits)
    }
    val style = if (!counting.counts) {
        AmountKind.NotSpend
    } else {
        // `when` names every kind, so a new kind must choose its look here (decision 6).
        when (kind) {
            Kind.SPEND, Kind.FEE -> AmountKind.Out
            // Cash is spend only while "Count cash withdrawals as spending" is on, or you counted it.
            Kind.CASH_WITHDRAWAL -> if (counting.countsInSpend) AmountKind.Out else AmountKind.NotSpend
            Kind.REFUND, Kind.INCOME -> AmountKind.In
            Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT -> AmountKind.NotSpend
        }
    }
    return DisplayAmount.Rupees(amountPaise ?: 0, style)
}

/**
 * The running spend for each day of [month], from day 1 to [lastDay]: entry 0 is the spend by the
 * end of day 1, entry 1 by the end of day 2, and so on. Refunds bring it down. Each day adds up
 * its transactions' [Counting.spendPaise].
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
            perDay[day - 1] += transaction.counting.spendPaise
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
