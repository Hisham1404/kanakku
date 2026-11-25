package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Instrument

/**
 * Which of your accounts an SMS belongs to.
 *
 * A sealed interface is a closed set of cases: a `when` over it must handle all four, so the
 * compiler points at every place to change if a case is ever added.
 */
sealed interface AccountMatch {
    /** Exactly one account fits. */
    data class Found(val account: Account) : AccountMatch

    /** One account is the best guess, but something does not fit. [why] says what, for the review inbox. */
    data class FoundUnsure(val account: Account, val why: String) : AccountMatch

    /** Several accounts fit equally well, so you pick one in the review inbox. */
    data class Ambiguous(val candidates: List<Account>) : AccountMatch

    /** None of your accounts fits, for example a card you have not added. The row is still kept, with no account. */
    data object NotFound : AccountMatch
}

/**
 * The matched account, or null when the match is ambiguous or found nothing.
 *
 * An extension property, like [accountType]: it adds a read-only field to [AccountMatch] from outside.
 */
val AccountMatch.accountOrNull: Account?
    get() = when (this) {
        is AccountMatch.Found -> account
        is AccountMatch.FoundUnsure -> account
        is AccountMatch.Ambiguous, AccountMatch.NotFound -> null
    }

/**
 * Finds the account an SMS is about, from its bank, its instrument and the digits it prints.
 *
 * - A bank account or debit card SMS looks among your bank accounts at that bank, and a credit
 *   card SMS among your credit cards there. Cash never matches an SMS.
 * - Digits match as a suffix in either direction (see [digitsMatch]), because banks print 3, 4 or
 *   6 of them. Debit card digits are checked against each account's [Account.cardDigits] first,
 *   then against the account digits.
 * - With no digits in the SMS, a bank with exactly one account of that type gets the row, so it is
 *   never dropped (template review notes 1 and 6). With several, the match is ambiguous.
 * - Debit card digits that are not on file are taken as the bank's only account, unsure, so the
 *   review inbox can offer to save the new card. With several accounts there it is ambiguous.
 * - Account or credit card digits that match nothing are another account you have not added,
 *   unless exactly one account of that type has no digits on file: that one is the unsure guess.
 * - An account you archived is matched only by its digits, and only when no other account has
 *   them, so its rows keep it as their account (decision 26). A message that names no digits, and
 *   the guesses above, look only among the accounts you have not archived, as before.
 */
fun matchAccount(bank: Bank, instrument: Instrument, digits: String?, accounts: List<Account>): AccountMatch {
    val type = instrument.accountType
    // `partition` splits the list in two: the accounts you use, and the ones you archived.
    val (sameKind, archived) = accounts.filter { it.bank == bank && it.type == type }.partition { !it.archived }
    val smsDigits = digits?.trim()?.takeIf { it.isNotEmpty() }

    if (smsDigits == null) return oneOrAmbiguous(sameKind)

    for (group in listOf(sameKind, archived)) {
        if (instrument == Instrument.DEBIT_CARD) {
            val byCard = group.filter { account -> account.cardDigits.any { digitsMatch(it, smsDigits) } }
            if (byCard.isNotEmpty()) return oneOrAmbiguous(byCard)
        }
        val byDigits = group.filter { digitsMatch(it.digits, smsDigits) }
        if (byDigits.isNotEmpty()) return oneOrAmbiguous(byDigits)
    }

    // None of the accounts has these digits on file.
    if (instrument == Instrument.DEBIT_CARD) {
        return when (sameKind.size) {
            0 -> AccountMatch.NotFound
            1 -> AccountMatch.FoundUnsure(
                sameKind.single(),
                "The debit card ending $smsDigits is not on file, but ${bank.displayName} has only one account, so it is taken as that one",
            )
            else -> AccountMatch.Ambiguous(sameKind)
        }
    }
    val withoutDigits = sameKind.filter { it.digits == null }
    return when (withoutDigits.size) {
        0 -> AccountMatch.NotFound
        1 -> AccountMatch.FoundUnsure(
            withoutDigits.single(),
            "No digits are on file for this ${if (type == AccountType.CREDIT_CARD) "card" else "account"}, so the one ending $smsDigits is taken as it",
        )
        else -> AccountMatch.Ambiguous(withoutDigits)
    }
}

/**
 * True when [entry] is not one of yours (decision 26, PRD: "Cards you have not added are ignored"):
 * its SMS names account or card digits that no account you have not archived has, or its account
 * is one you archived. The row is kept, with its account when it has one, and counts nowhere
 * ([LeftOut.NOT_ADDED]) until you add or restore the account, when the rebuild that change asks
 * for counts it again.
 *
 * A message that names no digits counts as before, and so does a row you entered by hand. For a
 * debit card, the digits may be the account's own or one of its card digits; for a bank account or
 * a credit card, the account's own. A derived card side counts while its card is not archived.
 */
fun isNotAdded(entry: LedgerEntry, accounts: List<Account>): Boolean {
    if (entry.isManual) return false
    val account = entry.accountId?.let { id -> accounts.firstOrNull { it.id == id } }
    if (account?.archived == true) return true
    val bank = entry.bank ?: return false
    val instrument = entry.instrument ?: return false
    val smsDigits = entry.accountDigits?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    return accounts.none { it.hasOnFile(bank, instrument, smsDigits) }
}

/** True when this account, not archived, is at [bank], of [instrument]'s type, and has [smsDigits] on file. */
private fun Account.hasOnFile(bank: Bank, instrument: Instrument, smsDigits: String): Boolean =
    !archived && this.bank == bank && type == instrument.accountType &&
        (digitsMatch(digits, smsDigits) || (instrument == Instrument.DEBIT_CARD && cardDigits.any { digitsMatch(it, smsDigits) }))

/** Found when exactly one account is left, ambiguous when several, not found when none. */
private fun oneOrAmbiguous(accounts: List<Account>): AccountMatch = when (accounts.size) {
    0 -> AccountMatch.NotFound
    1 -> AccountMatch.Found(accounts.single())
    else -> AccountMatch.Ambiguous(accounts)
}
