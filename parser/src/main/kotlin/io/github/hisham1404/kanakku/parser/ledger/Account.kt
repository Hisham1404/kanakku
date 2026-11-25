package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank

/**
 * One of your accounts, as the ledger rules see it. The app keeps these in its accounts table.
 *
 * @property id the account's row id in the app's database.
 * @property name the name you gave it, such as "SBI savings".
 * @property bank the bank or card issuer. Null for cash, and for an account at a bank Kanakku
 *   has no templates for, whose rows you enter by hand.
 * @property type a bank account, a credit card or cash.
 * @property digits the last digits of the account or card number as you entered them, 3 to 6 of
 *   them. Null when you have not entered any, and for cash.
 * @property cardDigits the last digits of each debit card on a bank account, so a debit card
 *   payment finds its account. Always empty for credit cards and cash.
 * @property archived true for an account you archived. The ledger rules still see it, so its rows
 *   keep it as their account, but they count nowhere until you restore it (decision 26, [isNotAdded]).
 */
data class Account(
    val id: Long,
    val name: String,
    val bank: Bank?,
    val type: AccountType,
    val digits: String? = null,
    val cardDigits: List<String> = emptyList(),
    val archived: Boolean = false,
) {
    // init runs whenever an Account is made, so a bad one fails at once instead of matching wrongly later.
    // The messages name no digits, so a failure never prints an account number.
    init {
        require(type != AccountType.CASH || (bank == null && digits == null)) { "Cash has no bank and no digits" }
        require(digits == null || isLastDigits(digits)) { "Account digits must be 3 to 6 digits" }
        require(cardDigits.all(::isLastDigits)) { "Debit card digits must be 3 to 6 digits each" }
        require(cardDigits.isEmpty() || type == AccountType.BANK_ACCOUNT) { "Only a bank account has debit cards" }
    }
}

/**
 * True when two sets of last digits can belong to the same number. Banks print 3, 4 or 6 digits,
 * so one must end with the other: "512" matches "4512", and "123456" matches "3456". Both need at
 * least 3 digits, and a null never matches.
 */
fun digitsMatch(a: String?, b: String?): Boolean {
    if (a == null || b == null || a.length < 3 || b.length < 3) return false
    return a.endsWith(b) || b.endsWith(a)
}
