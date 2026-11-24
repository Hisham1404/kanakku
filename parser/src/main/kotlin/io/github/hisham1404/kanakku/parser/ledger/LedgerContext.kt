package io.github.hisham1404.kanakku.parser.ledger

/**
 * What the ledger rules know about you, all of it from the app's settings, never hard-coded.
 *
 * @property accounts your accounts and cards.
 * @property selfNames the ways your own name appears in bank messages, such as "Rohan Mehra" and
 *   "R Mehra". Money to or from one of these names is a self-transfer.
 * @property selfVpas your own UPI IDs, such as "rohan.mehra@okexample", compared ignoring case.
 * @property investmentPayees the payees that mean an investment; [InvestmentPayees.DEFAULT] unless
 *   you add more.
 */
data class LedgerContext(
    val accounts: List<Account>,
    val selfNames: List<String> = emptyList(),
    val selfVpas: List<String> = emptyList(),
    val investmentPayees: List<InvestmentPayee> = InvestmentPayees.DEFAULT,
) {
    /** The account with this id, or null when [id] is null or no account has it. */
    fun account(id: Long?): Account? = if (id == null) null else accounts.firstOrNull { it.id == id }

    /** True when [vpa] is one of your own UPI IDs, ignoring case and spaces at the ends. */
    fun isOwnVpa(vpa: String?): Boolean {
        val wanted = vpa?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return selfVpas.any { it.trim().equals(wanted, ignoreCase = true) }
    }

    /**
     * True when [payee] may be one of your own UPI IDs cut short: exactly [CUT_PAYEE_LENGTH]
     * characters that begin a longer UPI ID of yours, ignoring case. SBI's UPI alert cuts the payee
     * there, so "rohan.mehra@okexample" arrives as "rohan.mehra@okex". It could also be someone
     * else's whole UPI ID, so it is never sure.
     */
    internal fun isCutOwnVpa(payee: String?): Boolean {
        val cut = payee?.trim() ?: return false
        if (cut.length != CUT_PAYEE_LENGTH) return false
        return selfVpas.any { own -> own.trim().length > cut.length && own.trim().startsWith(cut, ignoreCase = true) }
    }
}

/** How many characters of the payee SBI's UPI alert keeps (PAYEE_CUT in the SBI templates). */
private const val CUT_PAYEE_LENGTH = 16
