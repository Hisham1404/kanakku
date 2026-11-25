package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.accountType
import io.github.hisham1404.kanakku.parser.ledger.digitsMatch

/** Last digits as a person types them: 3 to 6 ASCII digits, the rule the accounts table checks (AccountEntity). */
private val LAST_DIGITS = Regex("[0-9]{3,6}")

/** The account types the form offers. Cash is not one: the app keeps it for you. */
val FormAccountTypes: List<AccountType> = listOf(AccountType.BANK_ACCOUNT, AccountType.CREDIT_CARD)

/**
 * The form that adds one of your accounts or cards, or changes one (decision 26). It keeps what
 * you typed as text until Save, so a save that fails keeps it on screen (decision 41).
 *
 * Its checks are the accounts table's own (AccountEntity), so a value the table would refuse turns
 * Save off rather than failing when saved.
 *
 * @property id the account being changed, or null when adding one.
 * @property bank the bank whose SMS name it. The ledger matches an SMS to an account at the same
 * bank only, so Save waits for one.
 * @property digits its last digits, as SMS name them: 3 to 6, or none.
 * @property statementDay for a card, the day of the month its statement comes, 1 to 31, or none.
 * @property dueDay for a card, the day of the month its bill is due, 1 to 31, or none. A bill whose
 * SMS has no due date takes it (decision 26).
 * @property cardDigits a bank account's debit cards, kept as they are: the form shows them but has
 * no field for them.
 * @property archived true for an archived account: the form then offers Restore instead of
 * Archive.
 */
data class AccountForm(
    val id: Long? = null,
    val name: String = "",
    val type: AccountType = AccountType.BANK_ACCOUNT,
    val bank: Bank? = null,
    val digits: String = "",
    val statementDay: String = "",
    val dueDay: String = "",
    val cardDigits: List<String> = emptyList(),
    val archived: Boolean = false,
) {
    /** True for a credit card, which has a statement day and a due day. */
    val isCard: Boolean get() = type == AccountType.CREDIT_CARD

    // Like AccountDraft, it prints no name or digits, so a stray log line cannot leak them.
    override fun toString() = "AccountForm(id=$id, type=$type, bank=$bank, archived=$archived)"

    /** True when the digits are 3 to 6 plain digits, or empty. */
    val digitsOk: Boolean get() = digits.isBlank() || LAST_DIGITS.matches(digits.trim())

    /** True when the statement day is 1 to 31, or empty. */
    val statementDayOk: Boolean get() = dayOk(statementDay)

    /** True when the due day is 1 to 31, or empty. */
    val dueDayOk: Boolean get() = dayOk(dueDay)

    /** Save needs a name, a bank, and digits and days the accounts table takes. */
    val canSave: Boolean
        get() = name.isNotBlank() && bank != null && digitsOk && (!isCard || (statementDayOk && dueDayOk))

    /**
     * What Save sends, or null while [canSave] is false. A bank account has no statement or due
     * day, and a card no debit cards.
     */
    fun toDraft(): AccountDraft? {
        if (!canSave) return null
        return AccountDraft(
            name = name.trim(),
            type = type,
            bank = bank,
            digits = digits.trim().ifEmpty { null },
            cardDigits = if (isCard) emptyList() else cardDigits,
            statementDay = if (isCard) statementDay.trim().toIntOrNull() else null,
            dueDay = if (isCard) dueDay.trim().toIntOrNull() else null,
        )
    }
}

private fun dayOk(text: String): Boolean = text.isBlank() || text.trim().toIntOrNull() in 1..31

/**
 * The form for changing this account, started from everything stored on it, so a save keeps what
 * the form has no field for (its bank's debit cards).
 */
fun YourAccount.toForm() = AccountForm(
    id = id,
    name = name,
    type = type,
    bank = bank,
    digits = digits.orEmpty(),
    statementDay = statementDay?.toString().orEmpty(),
    dueDay = dueDay?.toString().orEmpty(),
    cardDigits = cardDigits,
    archived = archived,
)

/**
 * The form for adding digits SMS named (decision 43), filled in from them and named after the
 * bank. A debit card is added as a bank account that has that card.
 */
fun NotAddedDigits.toForm(): AccountForm = if (instrument == Instrument.DEBIT_CARD) {
    AccountForm(name = bank.displayName, type = AccountType.BANK_ACCOUNT, bank = bank, cardDigits = listOf(digits))
} else {
    AccountForm(name = bank.displayName, type = instrument.accountType, bank = bank, digits = digits)
}

/**
 * The form "Add" opens on digits SMS named (decision 43). A debit card whose bank has exactly one
 * bank account of yours that you have not archived goes on that account: the ledger already takes
 * the card's payments as that account's (AccountMatching), and counts them once the card is on
 * file. So the form changes that account, with the card added to its cards. Any other digits get a
 * new account's form ([toForm]).
 */
fun NotAddedDigits.addForm(yours: List<YourAccount>): AccountForm {
    if (instrument == Instrument.DEBIT_CARD) {
        // singleOrNull gives the one account that fits, or null when none or several do.
        val holder = yours.singleOrNull { !it.archived && it.bank == bank && it.type == AccountType.BANK_ACCOUNT }
        if (holder != null) return holder.toForm().copy(cardDigits = holder.cardDigits + digits)
    }
    return toForm()
}

/**
 * The archived account that has [group]'s digits, or null. Bringing it back counts its rows again;
 * adding the digits as a new account would make a second one.
 */
fun restoreTarget(group: NotAddedDigits, yours: List<YourAccount>): YourAccount? {
    if (group.reason != NotAddedReason.ARCHIVED) return null
    return yours.firstOrNull { account ->
        account.archived && account.bank == group.bank && account.type == group.instrument.accountType &&
            (
                digitsMatch(account.digits, group.digits) ||
                    (group.instrument == Instrument.DEBIT_CARD && account.cardDigits.any { digitsMatch(it, group.digits) })
                )
    }
}
