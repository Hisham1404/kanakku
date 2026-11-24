package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.IST
import java.time.Instant
import java.time.LocalDate
import kotlin.math.abs

/**
 * A card bill that does not agree with the card's rows in the ledger, for the review inbox. It is
 * only a question for you: Kanakku never makes a transaction from a gap (CLAUDE.md rule 3).
 *
 * @property cardAccountId the card the bill is for.
 * @property billTotalPaise the total the bill asks for.
 * @property trackedPaise the card's net spending in the ledger between the previous bill and this one.
 * @property gapPaise [billTotalPaise] minus [trackedPaise]: above 0 when the bill is higher.
 * @property from the day the previous bill arrived. The period starts right after its SMS.
 * @property to the day this bill arrived. The period ends with its SMS.
 * @property reason plain words for the app to show.
 */
data class BillGap(
    val cardAccountId: Long,
    val billTotalPaise: Long,
    val trackedPaise: Long,
    val gapPaise: Long,
    val from: LocalDate,
    val to: LocalDate,
    val reason: String,
)

/** A bill and the ledger within this many paise of each other agree, so rounding never raises a review. */
private const val BILL_TOLERANCE_PAISE = 100L

/**
 * Compares a card bill with the card's spending in the ledger (template review note 4). A small
 * card charge whose only SMS was an OTP has no row, because OTPs are never stored, so the bill is
 * the one place it shows.
 *
 * [bill] is a [BankMessage.CardBill] for [card], such as Jupiter's "bill ... has been generated" or
 * slice's "is due" message. [previousBillAt] and [billAt] are when the previous bill's SMS and this
 * one's arrived. The period holds the rows whose SMS arrived after the previous bill's, up to and
 * including this one's. A bill is made before its SMS is sent, so a spend later on the previous
 * bill's day belongs to this bill, and a spend later on this bill's day to the next one.
 *
 * The card's net spending there is its [Kind.SPEND], [Kind.FEE] and [Kind.CASH_WITHDRAWAL] rows
 * and its [Kind.SELF_TRANSFER] debits, minus its [Kind.REFUND] rows, leaving out excluded rows. A
 * self-transfer debit is money moved out of the card, such as the derived card side of slice's
 * refund sweep (template review note 3): it raises what you owe, so a refund swept to savings
 * leaves the bill where it was.
 *
 * This assumes the previous bill was paid in full. An unpaid balance, interest or a late fee from
 * before shows up as a gap too, and the reason says so.
 *
 * Returns null when the bill has no total, or when the two agree within 100 paise.
 */
fun checkBillGap(
    bill: BankMessage.CardBill,
    card: Account,
    entries: List<LedgerEntry>,
    previousBillAt: Instant,
    billAt: Instant,
): BillGap? {
    require(card.type == AccountType.CREDIT_CARD) { "A card bill belongs to a credit card" }
    val total = bill.totalDuePaise ?: return null
    val tracked = entries
        .filter { it.accountId == card.id && !it.excluded && it.receivedAt.isAfter(previousBillAt) && !it.receivedAt.isAfter(billAt) }
        .sumOf { cardSpendingPaise(it) }
    val gap = total - tracked
    if (abs(gap) <= BILL_TOLERANCE_PAISE) return null

    val from = previousBillAt.atZone(IST).toLocalDate()
    val to = billAt.atZone(IST).toLocalDate()
    val period = "between the previous bill on ${day(from)} and this one on ${day(to)}"
    val reason = if (gap > 0) {
        // Refunds can push the card's net spending below zero, so it keeps its sign.
        "The bill is ${formatRupees(total)}, but the card's net spending in the ledger $period is " +
            "${signedRupees(tracked)}, so ${formatRupees(gap)} is not in the ledger. A charge whose only SMS was an OTP " +
            "has no row, because OTPs are never kept, so check the statement. This assumes the previous bill was paid " +
            "in full: an unpaid balance, interest or a late fee would also show as a gap."
    } else {
        "The bill is ${formatRupees(total)}, ${formatRupees(gap)} less than the card's net spending in the ledger $period " +
            "(${signedRupees(tracked)}). A spend may not be billed yet, or a refund or credit is missing from the ledger. " +
            "This assumes the previous bill was paid in full, with nothing paid ahead."
    }
    return BillGap(card.id, total, tracked, gap, from, to, reason)
}

/** How much one card row adds to the bill, by the rules of [checkBillGap]. */
private fun cardSpendingPaise(entry: LedgerEntry): Long = when (entry.kind) {
    Kind.SPEND, Kind.FEE, Kind.CASH_WITHDRAWAL -> entry.amountPaise
    Kind.REFUND -> -entry.amountPaise
    Kind.SELF_TRANSFER -> if (entry.direction == Direction.DEBIT) entry.amountPaise else 0
    Kind.INCOME, Kind.CARD_PAYMENT, Kind.INVESTMENT -> 0
}
