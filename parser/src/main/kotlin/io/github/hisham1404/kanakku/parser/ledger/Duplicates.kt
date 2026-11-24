package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.ParsedTransaction
import io.github.hisham1404.kanakku.parser.TxnHint
import java.time.Duration

/**
 * A row that reports the same money as an earlier one. When [sure], the app marks the later row
 * excluded and keeps it, with its SMS, as evidence. When not, the row stays in the ledger and the
 * review inbox asks you whether it is the same payment.
 *
 * @property originalId the earlier row, which stays in the ledger.
 * @property reason plain words for the app to show.
 * @property sure false when nothing but the amount, account, payee and time ties the two together,
 *   so they could as well be two equal payments.
 */
data class DuplicateMatch(val originalId: Long, val reason: String, val sure: Boolean = true)

/** How close in time two alerts without references must arrive to be one payment. */
private val DUPLICATE_WINDOW = Duration.ofMinutes(10)

/**
 * Finds the row that [entry] repeats, among [others]: two alerts for one payment, or the same SMS
 * stored twice. Both must have the same bank, direction, amount and IST date, and either:
 *
 * - the same non-blank reference, ignoring case. Then the account digits may differ or be missing
 *   and the time of day does not matter: SBI's collect-request alert names no account, and SBI's
 *   ATM withdrawal and its failed-withdrawal alert carry the same ATM transaction number for one
 *   debit (template review notes 1 and 2); or
 * - no reference on either. Then they must be in the same account, arrive within 10 minutes of each
 *   other, and name the same counterparty (ignoring case and spaces), or one of them none. They
 *   must not print different balances or different available limits either: each alert prints
 *   what was left after its own payment, so two figures mean two payments, such as two equal ICICI
 *   card charges a few minutes apart. Such a match is [DuplicateMatch.sure] only when both print the
 *   same balance or the same limit, or arrived at the same moment, as the same SMS stored twice
 *   does. Otherwise, as with two equal slice card charges at one cinema, it goes to review. Neither
 *   may lack its rupee amount, as a foreign-currency alert does: every such row has amount 0.
 *
 * Only rows received before [entry] (or at the same moment with a smaller id) can be the original.
 * A sure match wins over one that is not, and among those the earliest wins. A derived row is never
 * a duplicate, but can be an original. Returns null when [entry] repeats nothing. When it finds a
 * sure one, [fillFromDuplicate] gives the original what only the duplicate knew.
 */
fun findDuplicate(entry: LedgerEntry, others: List<LedgerEntry>): DuplicateMatch? {
    if (entry.derived) return null
    val matches = others
        .filter { it.id != entry.id && isBefore(it, entry) }
        .sortedWith(compareBy<LedgerEntry>({ it.receivedAt }, { it.id }))
        .mapNotNull { sameMoney(entry, it) }
    // A copy of a later alert is surely that alert, even when an earlier one might be the same payment.
    return matches.firstOrNull { it.sure } ?: matches.firstOrNull()
}

/**
 * Finds the newer row that [entry] repeats, among [others], for an SMS that joins the ledger after
 * rows that arrived later than it: a missed alert that a catch-up scan stores late (decision 2).
 * [findDuplicate] looks only back, because in transaction-time order the later alert is the one
 * set aside. Here the later alert already counts, so [entry], the earlier one, is set aside
 * instead, and the money still counts once.
 *
 * The rules are those of [findDuplicate] with the roles turned round: only rows received after
 * [entry] (or at the same moment with a larger id) can be the original, and of those, a sure match
 * wins, then the earliest. A row set aside or derived is never the original here, since it is not
 * the row that counts. Returns null when [entry] repeats no newer row.
 */
fun findLaterDuplicate(entry: LedgerEntry, others: List<LedgerEntry>): DuplicateMatch? {
    if (entry.derived) return null
    val matches = others
        .filter { it.id != entry.id && !it.excluded && !it.derived && isBefore(entry, it) }
        .sortedWith(compareBy<LedgerEntry>({ it.receivedAt }, { it.id }))
        .mapNotNull { sameMoney(entry, it, originalIsLater = true) }
    return matches.firstOrNull { it.sure } ?: matches.firstOrNull()
}

/** True when [a] arrived before [b], or at the same moment with a smaller id. LedgerPipeline.rebuild uses it too. */
internal fun isBefore(a: LedgerEntry, b: LedgerEntry): Boolean =
    a.receivedAt.isBefore(b.receivedAt) || (a.receivedAt == b.receivedAt && a.id < b.id)

/**
 * How [a] repeats the row [b], or null when they are not the same money. [b] is the original: an
 * earlier row, or with [originalIsLater] a later one, which only changes the wording.
 */
private fun sameMoney(a: LedgerEntry, b: LedgerEntry, originalIsLater: Boolean = false): DuplicateMatch? {
    if (a.bank != b.bank || a.direction != b.direction || a.amountPaise != b.amountPaise || a.date != b.date) return null
    val alert = if (originalIsLater) "a later alert" else "an earlier alert"
    val minutes = if (originalIsLater) "a few minutes later" else "a few minutes earlier"
    val refA = a.reference?.trim()?.takeIf { it.isNotEmpty() }
    val refB = b.reference?.trim()?.takeIf { it.isNotEmpty() }
    if (refA != null && refB != null) {
        return if (refA.equals(refB, ignoreCase = true)) DuplicateMatch(b.id, "The same reference, amount and day as $alert") else null
    }
    if (refA != null || refB != null) return null
    // A foreign-currency alert has no rupee amount yet, so two of them always look equal.
    if (TxnHint.INR_AMOUNT_MISSING in a.hints || TxnHint.INR_AMOUNT_MISSING in b.hints) return null
    if (!sameAccount(a, b)) return null
    if (Duration.between(a.receivedAt, b.receivedAt).abs() > DUPLICATE_WINDOW) return null
    val partyA = squashed(a.counterparty)
    val partyB = squashed(b.counterparty)
    if (partyA != null && partyB != null && partyA != partyB) return null
    if (differ(a.balancePaise, b.balancePaise) || differ(a.availableLimitPaise, b.availableLimitPaise)) return null
    // The same balance or limit left, or the same moment, shows one payment; anything less is a guess.
    val sure = a.receivedAt == b.receivedAt || same(a.balancePaise, b.balancePaise) || same(a.availableLimitPaise, b.availableLimitPaise)
    return if (sure) {
        DuplicateMatch(b.id, "The same account, amount and payee as an alert $minutes")
    } else {
        DuplicateMatch(
            b.id,
            "The same account, amount and payee as an alert $minutes, but two equal payments would look the same, so check it",
            sure = false,
        )
    }
}

/** True when both figures are known and not equal. */
private fun differ(a: Long?, b: Long?): Boolean = a != null && b != null && a != b

/** True when both figures are known and equal. */
private fun same(a: Long?, b: Long?): Boolean = a != null && a == b

/**
 * The [original] row's transaction with what only its [duplicate] alert knew: the counterparty,
 * the UPI ID and the account digits, each taken only where the original has none. SBI's nameless
 * credit alert, for example, gets the payer's UPI ID from the collect-request alert for the same
 * money, and the collect-request alert gets the account digits from the credit alert, so the
 * result no longer depends on which alert arrived first (template review notes 1 and 5). The
 * account-number hint goes with a counterparty taken this way. Returns null when the duplicate
 * adds nothing.
 *
 * The app runs [resolveKind] on the result and, unless the original is already linked to another
 * row, saves it with the new counterparty, UPI ID and kind. When the original had no account, the
 * app matches the new digits to one first (see [matchAccount]) and tries [findPair] again. `copy`
 * makes a new transaction with only the named fields changed.
 */
fun fillFromDuplicate(original: ParsedTransaction, duplicate: ParsedTransaction): ParsedTransaction? {
    val takeParty = original.counterparty.isNullOrBlank() && !duplicate.counterparty.isNullOrBlank()
    val takeVpa = original.vpa.isNullOrBlank() && !duplicate.vpa.isNullOrBlank()
    val takeDigits = original.accountDigits.isNullOrBlank() && !duplicate.accountDigits.isNullOrBlank()
    if (!takeParty && !takeVpa && !takeDigits) return null
    val accountHint = takeParty && TxnHint.COUNTERPARTY_IS_ACCOUNT in duplicate.hints
    return original.copy(
        counterparty = if (takeParty) duplicate.counterparty else original.counterparty,
        vpa = if (takeVpa) duplicate.vpa else original.vpa,
        accountDigits = if (takeDigits) duplicate.accountDigits else original.accountDigits,
        hints = if (accountHint) original.hints + TxnHint.COUNTERPARTY_IS_ACCOUNT else original.hints,
    )
}

/** True when both rows are in the same account, or, when either has none, print matching digits. */
private fun sameAccount(a: LedgerEntry, b: LedgerEntry): Boolean =
    if (a.accountId != null && b.accountId != null) {
        a.accountId == b.accountId
    } else {
        digitsMatch(a.accountDigits, b.accountDigits)
    }
