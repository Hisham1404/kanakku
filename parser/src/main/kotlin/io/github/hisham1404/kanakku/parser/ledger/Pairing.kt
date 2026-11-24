package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.TxnHint
import java.time.Duration
import java.time.temporal.ChronoUnit

/** What two linked rows are. */
enum class PairType {
    /** Money out of one of your bank accounts and into another. Both rows become [Kind.SELF_TRANSFER]. */
    TRANSFER,

    /** A bank debit and the credit card credit it paid. Both rows become [Kind.CARD_PAYMENT]. */
    CARD_BILL,

    /** An ATM withdrawal and the reversal that gave the money back, on one account. Each row keeps its kind. */
    ATM_REVERSAL,

    /**
     * A payment that failed and the money that came back for it with the same reference, on one
     * account, such as a card bill payment that did not go through. Each row keeps its kind.
     */
    REVERSAL,
}

/** How sure a pair is. */
enum class PairStrength {
    /** Shown by evidence, such as the same reference on both sides. The app links the rows. */
    STRONG,

    /** A guess from amount and time alone. The app links the rows and sends the pair to the review inbox. */
    WEAK,
}

/**
 * Two rows that are the two sides of one movement of money. [entry] is the row [findPair] was
 * asked about and [match] the candidate it chose.
 */
data class EntryPair(
    val entry: LedgerEntry,
    val match: LedgerEntry,
    val type: PairType,
    val strength: PairStrength,
    val reason: String,
) {
    /** The kind both rows take once linked, or null for the two reversals, where each keeps its own. */
    val kind: Kind?
        get() = when (type) {
            PairType.TRANSFER -> Kind.SELF_TRANSFER
            PairType.CARD_BILL -> Kind.CARD_PAYMENT
            PairType.ATM_REVERSAL, PairType.REVERSAL -> null
        }

    /**
     * Both rows linked to each other, with the pair's [kind] when it has one: first [entry], then
     * [match], for the app to save. `copy` makes a new row with only the named fields changed,
     * because a data class row is never changed in place.
     */
    fun linked(): Pair<LedgerEntry, LedgerEntry> = Pair(
        entry.copy(linkedId = match.id, kind = kind ?: entry.kind),
        match.copy(linkedId = entry.id, kind = kind ?: match.kind),
    )
}

/** How far apart the two sides of a transfer may arrive. */
private val TRANSFER_WINDOW = Duration.ofHours(2)

/** The same for NEFT and IMPS, which can take longer to land. */
private val SLOW_TRANSFER_WINDOW = Duration.ofHours(24)

/** A transfer with no evidence must land this close to count, and is only a weak pair. */
private val WEAK_TRANSFER_WINDOW = Duration.ofMinutes(30)

/** How far apart a card bill payment and the card's credit may arrive. */
private val CARD_BILL_WINDOW = Duration.ofDays(3)

/** How long after a withdrawal an ATM reversal may come. */
private val ATM_REVERSAL_WINDOW = Duration.ofDays(7)

/**
 * How many calendar days after a failed payment's date its money may come back, whatever the time
 * of day. slice promises 5 to 7 days, but a bank can take weeks. The money back must carry the
 * payment's reference, so a long window cannot pair the wrong rows.
 */
private const val REVERSAL_DAYS = 30L

/** Channels that can take hours to land, so a transfer through them gets [SLOW_TRANSFER_WINDOW]. */
private val SLOW_CHANNELS = setOf(Channel.NEFT, Channel.IMPS)

/** Kinds a debit can have and still be one side of a transfer or card bill payment. */
private val SENDING_KINDS = setOf(Kind.SPEND, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT)

/** Kinds a credit can have and still be one side of a transfer or card bill payment. */
private val RECEIVING_KINDS = setOf(Kind.INCOME, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT)

/**
 * Finds the other side of [entry] among [candidates], recent rows the app passes in, when both
 * sides are your own accounts. Returns null when nothing pairs. The candidates must reach back
 * further than the longest window below, a reversal's 30 calendar days, which can span a little
 * over 31 days by the clock.
 *
 * Both rows must go opposite ways, have equal amounts, and be neither linked already nor excluded.
 * Two rows on one account pair only as a reversal (the last two rules). Otherwise, in order:
 *
 * - Strong: the same non-blank reference on both sides (UPI references are shared between banks).
 *   A bank debit with a credit card credit is a card bill; anything else a transfer.
 * - Card bill: a bank debit and a credit card credit that is a card payment or has the bill-payment
 *   hint, received within 3 days of each other. Strong when the bank debit names the card by its
 *   digits, or when it is already a card payment, because its payee named a card bill, and names
 *   no account. Weak otherwise, as when it names an account the card has no digits on file to
 *   compare with. A debit whose payee names a card issuer, such as slice, never pairs with another
 *   issuer's card.
 * - Transfer: two bank accounts within 2 hours (24 hours when either side came by NEFT or IMPS).
 *   Strong when your own name or UPI ID is on both sides, or a side's counterparty is the other
 *   account's digits. Weak when your name or UPI ID is on one side only: rule f of [resolveKind]
 *   makes money from your own name a self-transfer even from an account Kanakku does not track,
 *   which says nothing about where the other side's money went. With no sign at all, weak within
 *   30 minutes. Your name with an initial is no sign, as it could be a relative's.
 * - ATM reversal, on one account: money back from an ATM (a refund with the reversal hint whose
 *   channel or narration says ATM, or one with the ATM-withdrawal hint) and a cash withdrawal of
 *   the same amount up to 7 days earlier. Strong.
 * - Reversal, on one account: a refund with the reversal hint and a debit with the same reference,
 *   such as a card bill payment that failed, dated up to 30 calendar days earlier whatever the time
 *   of day. Strong. Each row keeps its kind, and [spendline] takes nothing off for money back of a
 *   payment that never counted.
 *
 * Two safety checks apply to the card bill and transfer rules: a side whose counterparty is an
 * account number that is not the other side's account rules the pair out, and so does cash paid in
 * at a branch or machine, which came from no account. Two more apply to transfers: two UPI rows
 * with different references are two payments, as UPI gives both sides of one payment the same
 * reference; and a side that names someone else, by a name or a UPI ID that is not yours, paid or
 * was paid by them, not your other account. One word is enough, such as a shop's name, but the
 * remark a narration carries, such as the "Rent" of ICICI's "INF*INFT*<reference>*Rent*", is not
 * a name.
 *
 * Of several candidates, a strong pair wins, then a weak one with your name or UPI ID on one side,
 * then any other weak one; between equals, the closest in time. The app saves [EntryPair.linked],
 * so a row is never paired twice.
 */
fun findPair(entry: LedgerEntry, candidates: List<LedgerEntry>, context: LedgerContext): EntryPair? {
    if (!isFree(entry)) return null
    return candidates
        .filter { it.id != entry.id && isFree(it) }
        .mapNotNull { pairOf(entry, it, context) }
        .minWithOrNull(compareBy<EntryPair>({ rank(it, context) }, { apart(it.entry, it.match) }, { it.match.id }))
}

/** How good a candidate pair is, lower first: strong, then weak with your name on one side, then any other weak pair. */
private fun rank(pair: EntryPair, context: LedgerContext): Int = when {
    pair.strength == PairStrength.STRONG -> 0
    namesYou(pair.entry, context) || namesYou(pair.match, context) -> 1
    else -> 2
}

/** True when a row may still be paired: in an account, not linked, not excluded, with an amount. */
private fun isFree(e: LedgerEntry): Boolean =
    e.accountId != null && e.linkedId == null && !e.excluded && e.amountPaise > 0

private fun apart(a: LedgerEntry, b: LedgerEntry): Duration = Duration.between(a.receivedAt, b.receivedAt).abs()

private fun pairOf(entry: LedgerEntry, other: LedgerEntry, context: LedgerContext): EntryPair? {
    if (entry.amountPaise != other.amountPaise || entry.direction == other.direction) return null
    val debit = if (entry.direction == Direction.DEBIT) entry else other
    val credit = if (entry.direction == Direction.DEBIT) other else entry

    if (entry.accountId == other.accountId) {
        return when {
            isAtmReversalOf(credit, debit) ->
                EntryPair(entry, other, PairType.ATM_REVERSAL, PairStrength.STRONG, "Money back from an ATM for a withdrawal of the same amount")
            isReversalOf(credit, debit) ->
                EntryPair(entry, other, PairType.REVERSAL, PairStrength.STRONG, "Money back for a failed payment with the same reference")
            else -> null
        }
    }
    if (debit.kind !in SENDING_KINDS || !(credit.kind in RECEIVING_KINDS || isAssumedCardRefund(credit))) return null

    val bankToCard = debit.accountType == AccountType.BANK_ACCOUNT && credit.accountType == AccountType.CREDIT_CARD
    if (sameReference(debit, credit)) {
        val type = if (bankToCard) PairType.CARD_BILL else PairType.TRANSFER
        return EntryPair(entry, other, type, PairStrength.STRONG, "Both sides carry the same reference")
    }
    if (rulesOut(debit, credit, context)) return null

    val gap = apart(debit, credit)
    if (bankToCard) {
        val billPaid = credit.kind == Kind.CARD_PAYMENT || TxnHint.CARD_BILL_PAYMENT in credit.hints
        if (!billPaid || gap > CARD_BILL_WINDOW) return null
        // A payee that names a card issuer, such as slice, paid that issuer's card, not another's.
        val issuers = issuersNamed(debit.counterparty, debit.vpa)
        val cardBank = context.account(credit.accountId)?.bank ?: credit.bank
        if (issuers.isNotEmpty() && cardBank != null && cardBank !in issuers) return null
        val strong = EntryPair(entry, other, PairType.CARD_BILL, PairStrength.STRONG, "A card bill payment and the card's credit for the same amount")
        return when {
            namesAccount(debit, credit, context) == true -> strong
            // The debit names an account by its digits, but the card has none on file to compare.
            namesSomeAccount(debit) -> EntryPair(
                entry, other, PairType.CARD_BILL, PairStrength.WEAK,
                "The card received a payment of the same amount within 3 days, but its digits are not on file to compare " +
                    "with the account the bank side names, so check it",
            )
            debit.kind == Kind.CARD_PAYMENT -> strong
            else -> EntryPair(
                entry, other, PairType.CARD_BILL, PairStrength.WEAK,
                "The card received a payment of the same amount within 3 days, but the bank side does not name a card, so check it",
            )
        }
    }
    val bothBank = debit.accountType == AccountType.BANK_ACCOUNT && credit.accountType == AccountType.BANK_ACCOUNT
    if (!bothBank || debit.kind == Kind.CARD_PAYMENT || credit.kind == Kind.CARD_PAYMENT) return null
    // UPI gives both sides of one payment the same reference, so different ones mean two payments.
    // (The same reference was checked above.)
    if (debit.channel == Channel.UPI && credit.channel == Channel.UPI && reference(debit) != null && reference(credit) != null) return null
    if (namesSomeoneElse(debit, context) || namesSomeoneElse(credit, context)) return null
    val window = if (debit.channel in SLOW_CHANNELS || credit.channel in SLOW_CHANNELS) SLOW_TRANSFER_WINDOW else TRANSFER_WINDOW
    if (gap > window) return null
    val debitNamesYou = namesYou(debit, context)
    val creditNamesYou = namesYou(credit, context)
    return when {
        debitNamesYou && creditNamesYou ->
            EntryPair(entry, other, PairType.TRANSFER, PairStrength.STRONG, "Your own name or UPI ID is on both sides")
        namesAccount(debit, credit, context) == true || namesAccount(credit, debit, context) == true ->
            EntryPair(entry, other, PairType.TRANSFER, PairStrength.STRONG, "One side names the other account by its digits")
        debitNamesYou || creditNamesYou -> EntryPair(
            entry, other, PairType.TRANSFER, PairStrength.WEAK,
            "Your own name or UPI ID is on one side only. Money in your own name can come from an account Kanakku does " +
                "not track, so check it",
        )
        gap <= WEAK_TRANSFER_WINDOW -> EntryPair(
            entry, other, PairType.TRANSFER, PairStrength.WEAK,
            "The same amount left one of your accounts and reached another within 30 minutes, with no other sign, so check it",
        )
        else -> null
    }
}

/** The row's reference without spaces around it, or null when it has none. */
private fun reference(e: LedgerEntry): String? = e.reference?.trim()?.takeIf { it.isNotEmpty() }

/** True when both rows carry the same non-blank reference, ignoring case. */
private fun sameReference(a: LedgerEntry, b: LedgerEntry): Boolean {
    val ra = reference(a) ?: return false
    val rb = reference(b) ?: return false
    return ra.equals(rb, ignoreCase = true)
}

/** A credit card credit that rule i only assumed to be a refund: it carries no refund, reversal or cashback hint. */
private fun isAssumedCardRefund(e: LedgerEntry): Boolean =
    e.kind == Kind.REFUND && e.accountType == AccountType.CREDIT_CARD &&
        TxnHint.REFUND !in e.hints && TxnHint.REVERSAL !in e.hints && TxnHint.CASHBACK !in e.hints

/**
 * True when the rows cannot be one movement whatever the time: one names another account by its
 * digits, or the credit is cash paid in, which came from no account.
 */
private fun rulesOut(debit: LedgerEntry, credit: LedgerEntry, context: LedgerContext): Boolean =
    credit.channel == Channel.CASH_DEPOSIT || pointsElsewhere(debit, credit, context) || pointsElsewhere(credit, debit, context)

/**
 * True when [side]'s counterparty is an account number that is not [other]'s account: its digits
 * do not match [other]'s, or [other]'s are not known and the digits match another of your accounts.
 */
private fun pointsElsewhere(side: LedgerEntry, other: LedgerEntry, context: LedgerContext): Boolean =
    when (namesAccount(side, other, context)) {
        true -> false
        false -> true
        null -> namesAnotherAccount(side, other, context)
    }

/**
 * Whether [side]'s counterparty, when it is an account number, is [other]'s account: true when the
 * digits match, false when they do not, and null when [side] names no account or [other]'s digits
 * are unknown.
 */
private fun namesAccount(side: LedgerEntry, other: LedgerEntry, context: LedgerContext): Boolean? {
    if (!namesSomeAccount(side)) return null
    val printed = accountDigitsIn(side.counterparty)
    val known = listOfNotNull(context.account(other.accountId)?.digits, other.accountDigits)
    if (known.isEmpty()) return null
    return printed.any { p -> known.any { digitsMatch(p, it) } }
}

/** True when the row's counterparty is an account number with digits to compare, such as "XXX001". */
private fun namesSomeAccount(e: LedgerEntry): Boolean =
    TxnHint.COUNTERPARTY_IS_ACCOUNT in e.hints && accountDigitsIn(e.counterparty).isNotEmpty()

/** True when [side]'s counterparty is the digits of one of your accounts other than [side]'s and [other]'s. */
private fun namesAnotherAccount(side: LedgerEntry, other: LedgerEntry, context: LedgerContext): Boolean {
    if (!namesSomeAccount(side)) return false
    val printed = accountDigitsIn(side.counterparty)
    return context.accounts.any { account ->
        account.id != side.accountId && account.id != other.accountId && printed.any { digitsMatch(it, account.digits) }
    }
}

/**
 * True when the row's other side is surely you: one of your UPI IDs, or one of your names in full,
 * also inside a UPI ID (see [SelfNames.matchParty]).
 */
private fun namesYou(e: LedgerEntry, context: LedgerContext): Boolean =
    context.isOwnVpa(e.vpa) ||
        context.isOwnVpa(e.counterparty?.takeIf { '@' in it }) ||
        SelfNames.matchParty(e.counterparty, e.vpa, context.selfNames) == NameMatch.SAME

/**
 * True when the row's other side may be you, though not surely: [namesYou], your name with an
 * initial, your UPI ID as SBI cuts it short, or the bank's word SELF.
 */
private fun mightBeYou(e: LedgerEntry, context: LedgerContext): Boolean =
    namesYou(e, context) ||
        SelfNames.matchParty(e.counterparty, e.vpa, context.selfNames) == NameMatch.INITIALS ||
        context.isCutOwnVpa(e.counterparty) ||
        SelfNames.isSelfWord(e.counterparty)

/**
 * True when the row's other side is someone who is not you: a UPI ID that is not one of yours, or
 * a name that is not one of yours, even of one word, such as a shop's (see
 * [SelfNames.namesSomeone]). An account number, the bank's word SELF, a narration of payment codes
 * and numbers, and the remark a narration carries, such as "House Rent", name no one.
 */
private fun namesSomeoneElse(e: LedgerEntry, context: LedgerContext): Boolean {
    if (mightBeYou(e, context) || TxnHint.COUNTERPARTY_IS_ACCOUNT in e.hints) return false
    val hasUpiId = !e.vpa.isNullOrBlank() || e.counterparty?.contains('@') == true
    return hasUpiId || SelfNames.namesSomeone(e.counterparty)
}

/** True when [credit] gives back the money of the cash withdrawal [debit], on the same account, up to 7 days later. */
private fun isAtmReversalOf(credit: LedgerEntry, debit: LedgerEntry): Boolean {
    if (debit.kind != Kind.CASH_WITHDRAWAL || !isAtmMoneyBack(credit)) return false
    if (debit.receivedAt.isAfter(credit.receivedAt)) return false
    return Duration.between(debit.receivedAt, credit.receivedAt) <= ATM_REVERSAL_WINDOW
}

/**
 * True when [credit] gives back the money of the failed payment [debit], on the same account: a
 * refund with the reversal hint and the debit's reference, arriving after it and dated at most 30
 * calendar days after it ([REVERSAL_DAYS]).
 */
private fun isReversalOf(credit: LedgerEntry, debit: LedgerEntry): Boolean {
    if (credit.kind != Kind.REFUND || TxnHint.REVERSAL !in credit.hints || !sameReference(debit, credit)) return false
    if (debit.receivedAt.isAfter(credit.receivedAt)) return false
    // Whole days between the two transaction dates, whatever the time: 21 Nov to 28 Nov is 7.
    return ChronoUnit.DAYS.between(debit.date, credit.date) in 0..REVERSAL_DAYS
}

/**
 * Money back from an ATM: a refund with the reversal hint whose channel is ATM or whose narration
 * says ATM ("REVERSE ATM WDL"), or a refund with the ATM-withdrawal hint, which rule b of
 * [resolveKind] takes as a reversal. [spendline] uses it too.
 */
internal fun isAtmMoneyBack(e: LedgerEntry): Boolean {
    if (e.kind != Kind.REFUND || e.direction != Direction.CREDIT) return false
    val saysAtm = e.channel == Channel.ATM || wordText(e.counterparty).contains(" ATM ")
    return (TxnHint.REVERSAL in e.hints && saysAtm) || TxnHint.ATM_WITHDRAWAL in e.hints
}
