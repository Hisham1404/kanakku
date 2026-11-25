package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.CardBillWithDate
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.ui.model.LastBill
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * One statement of a card, as the bill rules read it.
 *
 * @property statementDate the statement date, when stored. Bills read from SMS have none yet.
 * @property billDate the day its SMS came, in India.
 * @property paidOn the day you marked it paid by hand, or null.
 */
data class CardBill(
    val id: Long,
    val statementDate: LocalDate?,
    val billDate: LocalDate?,
    val totalDuePaise: Long?,
    val dueDate: LocalDate?,
    val paidOn: LocalDate?,
)

/** A payment received on the card (its card side, kind CARD_PAYMENT), on [date]. */
data class CardPayment(val date: LocalDate, val amountPaise: Long)

/** Money that moves what the card will bill: a charge adds ([paise] above 0), a refund takes off. */
data class CardCharge(val date: LocalDate, val paise: Long)

/**
 * Where a card stands (decision 21).
 *
 * @property billId the latest bill's id, which "Mark paid" and its Undo change; null with no bill.
 * @property owedPaise what the card owes now: sums of amounts the parser read, never a made-up
 *   figure (see [cardStanding]).
 * @property unbilledPaise what was charged after the card's last statement, less refunds.
 */
data class CardStanding(
    val billId: Long?,
    val lastBill: LastBill,
    val owedPaise: Long,
    val unbilledPaise: Long,
    val nextStatementOn: LocalDate?,
)

/**
 * The latest bill: the one whose statement starts last (ties go to the later id). A bill with no
 * total due cannot be paid off, so it is not one.
 */
fun latestBill(bills: List<CardBill>, statementDay: Int?): CardBill? =
    bills.filter { it.totalDuePaise != null }
        .maxWithOrNull(compareBy<CardBill>({ statementStart(it, statementDay) ?: LocalDate.MIN }, { it.id }))

/**
 * The day a bill's statement was made: its stored statement date, or else the latest day on or
 * before its SMS that is the card's statement day, or else the day its SMS came. Null when the
 * bill has neither date.
 */
fun statementStart(bill: CardBill, statementDay: Int?): LocalDate? {
    bill.statementDate?.let { return it }
    val billDate = bill.billDate ?: return null
    return statementDay?.let { lastDayOnOrBefore(billDate, it) } ?: billDate
}

/**
 * Where the card stands on [today] (decision 21):
 * - A bill you marked paid is paid on the day you marked it.
 * - Otherwise the latest bill is paid once the payments dated on or after its statement date add up
 *   to at least its total due, on the day that sum was reached. A smaller sum leaves it due.
 * - A bill whose SMS gives no due date takes the card's due day: the first such day after its
 *   statement (decision 26). With neither, its due date is unknown (null).
 * - What the card owes is the latest bill, plus what was charged after its statement, less what
 *   was paid since; a bill you marked paid counts as paid in full. So a bill some statements old,
 *   whose later bills never came by SMS, still nets the payments made since. With no bill at all,
 *   nothing says what was billed and paid: the card owes its charges less its payments. Never
 *   below 0.
 * - What is not billed yet is what was charged after the card's last statement, less refunds, and
 *   never below 0. Statements come once a month, on the card's statement day, or with none set, on
 *   the day of the month the latest bill's statement was made. The last statement is the latest
 *   such day before [today], or the latest bill's statement when that is later. With neither, it is
 *   what the card owes when no bill came, and every charge when the only bill has no date.
 */
fun cardStanding(
    bills: List<CardBill>,
    payments: List<CardPayment>,
    charges: List<CardCharge>,
    statementDay: Int?,
    dueDay: Int?,
    today: LocalDate,
): CardStanding {
    val bill = latestBill(bills, statementDay)
    val start = bill?.let { statementStart(it, statementDay) }

    // A function inside a function: what was charged after [day], less refunds; every charge for null.
    fun chargedAfter(day: LocalDate?): Long = charges.filter { day == null || it.date.isAfter(day) }.sumOf { it.paise }

    // So a bill some months old, whose later bills never came by SMS, does not make every charge since
    // it look unbilled. On the statement day itself the new statement is still to come, so the last
    // one is looked for from yesterday.
    val cycleDay = statementDay ?: start?.dayOfMonth
    val lastStatement = listOfNotNull(start, cycleDay?.let { lastDayOnOrBefore(today.minusDays(1), it) }).maxOrNull()
    // The next statement is the card's statement day after the latest one, and not before today.
    val nextStatementOn = statementDay?.let { day ->
        val after = if (start != null && start.isAfter(today.minusDays(1))) start else today.minusDays(1)
        firstDayAfter(after, day)
    }
    if (bill == null) {
        val owed = maxOf(0L, chargedAfter(null) - payments.sumOf { it.amountPaise })
        val unbilled = if (lastStatement == null) owed else maxOf(0L, chargedAfter(lastStatement))
        return CardStanding(null, LastBill.Awaiting, owed, unbilled, nextStatementOn)
    }

    // `!!` says "this is not null here": latestBill only returns bills with a total due.
    val totalDue = bill.totalDuePaise!!
    val paidSince = if (start == null) emptyList() else payments.filter { !it.date.isBefore(start) }.sortedBy { it.date }
    var sum = 0L
    var reachedOn: LocalDate? = null
    for (payment in paidSince) {
        sum += payment.amountPaise
        if (sum >= totalDue) {
            reachedOn = payment.date
            break
        }
    }
    val paidOn = bill.paidOn ?: reachedOn
    val lastBill = if (paidOn != null) {
        LastBill.Paid(totalDue, paidOn)
    } else {
        LastBill.Due(totalDue, bill.dueDate ?: dueDay?.let { day -> (start ?: bill.billDate)?.let { firstDayAfter(it, day) } })
    }
    // A bill you marked paid was paid in full, even when no SMS on the card showed its payment.
    val paid = paidSince.sumOf { it.amountPaise }.let { if (bill.paidOn != null) maxOf(it, totalDue) else it }
    val owed = maxOf(0L, totalDue + chargedAfter(start) - paid)
    return CardStanding(bill.id, lastBill, owed, maxOf(0L, chargedAfter(lastStatement)), nextStatementOn)
}

/** [day] of [month], or the month's last day when the month is shorter (31 in a 30-day month). */
private fun dayIn(month: YearMonth, day: Int): LocalDate = month.atDay(minOf(day, month.lengthOfMonth()))

/** The latest date on or before [date] that falls on [day] of its month. */
fun lastDayOnOrBefore(date: LocalDate, day: Int): LocalDate {
    val thisMonth = dayIn(YearMonth.from(date), day)
    return if (!thisMonth.isAfter(date)) thisMonth else dayIn(YearMonth.from(date).minusMonths(1), day)
}

/** The first date after [date] that falls on [day] of its month. */
fun firstDayAfter(date: LocalDate, day: Int): LocalDate {
    val thisMonth = dayIn(YearMonth.from(date), day)
    return if (thisMonth.isAfter(date)) thisMonth else dayIn(YearMonth.from(date).plusMonths(1), day)
}

/** A stored statement as the bill rules read it, with the day its SMS came in India. */
fun CardBillWithDate.toCardBill() = CardBill(
    id = cycle.id,
    statementDate = cycle.statementDate,
    billDate = billReceivedAt?.let { Instant.ofEpochMilli(it).atZone(IST).toLocalDate() },
    totalDuePaise = cycle.totalDuePaise,
    dueDate = cycle.dueDate,
    paidOn = cycle.paidOn,
)
