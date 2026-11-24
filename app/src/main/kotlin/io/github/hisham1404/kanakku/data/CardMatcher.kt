package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.ledger.AccountType

/**
 * Finds which of your credit cards a card bill SMS is about. A bill becomes a card statement only
 * when its card is known; otherwise the message keeps its status and nothing else.
 */
object CardMatcher {
    /**
     * The card at [bank] whose last digits fit [digits], or null when no card fits or more than one does.
     *
     * Banks print 3, 4 or 6 digits and you may have entered a different number of them, so the digits
     * match when either one ends with the other ("4001" fits "124001"). Some bills print no digits at
     * all; then, and when no card at that bank has digits that fit, a bank with exactly one card that
     * has no digits entered still matches it.
     *
     * @param accounts your accounts. Archived ones and anything that is not a credit card are ignored.
     */
    fun cardFor(bank: Bank, digits: String?, accounts: List<AccountEntity>): AccountEntity? {
        val cards = accounts.filter { it.type == AccountType.CREDIT_CARD && it.bank == bank && !it.archived }
        if (digits.isNullOrEmpty()) return cards.singleOrNull()
        val fitting = cards.filter { card -> card.digits != null && digitsFit(card.digits, digits) }
        if (fitting.isNotEmpty()) return fitting.singleOrNull()
        return cards.singleOrNull()?.takeIf { it.digits == null }
    }

    /** True when one set of last digits ends with the other. */
    fun digitsFit(first: String, second: String): Boolean = first.endsWith(second) || second.endsWith(first)
}
