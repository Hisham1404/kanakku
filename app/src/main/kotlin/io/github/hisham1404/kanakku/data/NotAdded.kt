package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ledger.Account
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.InferredAccounts
import io.github.hisham1404.kanakku.parser.ledger.NotFoundReason
import io.github.hisham1404.kanakku.parser.ledger.accountType
import io.github.hisham1404.kanakku.parser.ledger.digitsMatch
import io.github.hisham1404.kanakku.ui.model.NotAddedDigits
import io.github.hisham1404.kanakku.ui.model.NotAddedReason

/**
 * The digits SMS named that are not one of [yours] (decision 43), from what the stored SMS show
 * ([inferred]): each group the inference could not make an account of, and each account it found
 * that you do not have. Digits on file for an account you use are left out; digits of an account
 * you archived say so. Most messages first.
 *
 * A debit card the inference joined to a bank account it found ([InferredAccounts.joinedCards]) is
 * listed once that account is one you use and lacks the card: the ledger leaves the card's
 * payments out until the card is on file. While the account itself is not one you use, only the
 * account is listed; once you add it, the card is listed on its own.
 */
fun notAddedDigits(inferred: InferredAccounts, yours: List<Account>): List<NotAddedDigits> {
    val groups = mutableListOf<NotAddedDigits>()
    for (group in inferred.notFound) {
        val reason = when (group.reason) {
            NotFoundReason.SEEN_TOO_RARELY -> NotAddedReason.SEEN_TOO_RARELY
            NotFoundReason.NO_SINGLE_BANK_ACCOUNT -> NotAddedReason.NO_SINGLE_BANK_ACCOUNT
        }
        notOnFile(group.bank, group.instrument, group.digits, yours, reason)?.let { groups += NotAddedDigits(group.bank, group.instrument, group.digits, group.transactions, it) }
    }
    for (account in inferred.accounts) {
        val bank = account.bank ?: continue
        val digits = account.digits ?: continue
        val instrument = if (account.type == AccountType.CREDIT_CARD) Instrument.CREDIT_CARD else Instrument.BANK_ACCOUNT
        val messages = inferred.seenIn[account.id] ?: 0
        notOnFile(bank, instrument, digits, yours, NotAddedReason.NEVER_ADDED)?.let { groups += NotAddedDigits(bank, instrument, digits, messages, it) }
    }
    for (card in inferred.joinedCards) {
        val account = inferred.accounts.firstOrNull { it.id == card.accountId } ?: continue
        val bank = account.bank ?: continue
        val digits = account.digits ?: continue
        if (notOnFile(bank, Instrument.BANK_ACCOUNT, digits, yours, NotAddedReason.NEVER_ADDED) != null) continue
        notOnFile(bank, Instrument.DEBIT_CARD, card.digits, yours, NotAddedReason.NEVER_ADDED)?.let {
            groups += NotAddedDigits(bank, Instrument.DEBIT_CARD, card.digits, card.transactions, it)
        }
    }
    return groups.sortedByDescending { it.messages }
}

/**
 * Null when an account you use has these digits on file, as the ledger's "not added" rule reads
 * them (decision 26); [ARCHIVED][NotAddedReason.ARCHIVED] when only one you archived has them;
 * [otherwise] when none does.
 */
private fun notOnFile(bank: Bank, instrument: Instrument, digits: String, yours: List<Account>, otherwise: NotAddedReason): NotAddedReason? {
    val holders = yours.filter { it.bank == bank && it.type == instrument.accountType && it.hasOnFile(instrument, digits) }
    return when {
        holders.any { !it.archived } -> null
        holders.isNotEmpty() -> NotAddedReason.ARCHIVED
        else -> otherwise
    }
}

/** True when this account has [digits] as its own, or, for a debit card, among its card digits. */
private fun Account.hasOnFile(instrument: Instrument, digits: String): Boolean =
    digitsMatch(this.digits, digits) || (instrument == Instrument.DEBIT_CARD && cardDigits.any { digitsMatch(it, digits) })
