package io.github.hisham1404.kanakku.parser.ledger

/**
 * A payee that means money went into, or came out of, an investment.
 *
 * @property name how the payee appears in a reason, such as "Zerodha".
 * @property words what to look for in the counterparty or in the UPI ID before its "@", such as
 *   "PAYTM MONEY". Only whole words count, so "SIP" does not match "GOSSIP" and "MF" does not
 *   match "MFG". The words are read the way payees are, in capitals with punctuation as a space,
 *   so "paytm money" works too and "zerodha.broking" holds the word ZERODHA. Words with no letter
 *   or digit in them match nothing.
 * @property prefix true when the last word may run on into more letters, so "ZERODHA" also finds
 *   "ZERODHABROKING", a common way to write a UPI ID.
 * @property sure false when the words are also common elsewhere, such as in people's names, so a
 *   match goes to the review inbox instead of being taken as certain. Rule e of [resolveKind]
 *   still takes an autopay debit to such a payee as certain, as a mandate is how a SIP is paid.
 */
data class InvestmentPayee(
    val name: String,
    val words: String,
    val prefix: Boolean = false,
    val sure: Boolean = true,
)

/**
 * The investment payees Kanakku knows, kept here in one place as data (rule e of [resolveKind]):
 * Indian brokers, fund platforms, registrars, clearing corporations and pension schemes, plus the
 * words "mutual fund", "MF" and "SIP".
 *
 * An `object` is a single shared instance, like a module-level constant in JavaScript.
 */
object InvestmentPayees {
    /** The default list. The app can pass a longer one through [LedgerContext.investmentPayees]. */
    val DEFAULT: List<InvestmentPayee> = listOf(
        InvestmentPayee("Zerodha", "ZERODHA", prefix = true),
        InvestmentPayee("Groww", "GROWW", prefix = true),
        InvestmentPayee("Upstox", "UPSTOX", prefix = true),
        InvestmentPayee("Upstox (RKSV)", "RKSV", prefix = true),
        InvestmentPayee("Kuvera", "KUVERA", prefix = true),
        InvestmentPayee("Paytm Money", "PAYTM MONEY"),
        InvestmentPayee("Paytm Money", "PAYTMMONEY", prefix = true),
        InvestmentPayee("Angel One", "ANGEL ONE"),
        InvestmentPayee("Angel One", "ANGELONE", prefix = true),
        InvestmentPayee("Angel One", "ANGEL BROKING"),
        InvestmentPayee("ICICI Securities", "ICICI SECURITIES"),
        InvestmentPayee("ICICIdirect", "ICICIDIRECT", prefix = true),
        InvestmentPayee("HDFC Securities", "HDFC SECURITIES"),
        InvestmentPayee("Kotak Securities", "KOTAK SECURITIES"),
        InvestmentPayee("5paisa", "5PAISA", prefix = true),
        // Dhan is also part of many people's names, so a match is only a suggestion.
        InvestmentPayee("Dhan", "DHAN", sure = false),
        InvestmentPayee("Indian Clearing Corporation", "INDIAN CLEARING CORP", prefix = true),
        InvestmentPayee("Indian Clearing Corporation", "ICCL", prefix = true),
        InvestmentPayee("NSE Clearing", "NSE CLEARING"),
        // BSE and CAMS are short words that turn up in other names too, such as a camera shop's,
        // so a match is only a suggestion unless the payment is an autopay mandate.
        InvestmentPayee("BSE", "BSE", sure = false),
        InvestmentPayee("CAMS", "CAMS", sure = false),
        InvestmentPayee("KFintech", "KFIN", prefix = true),
        InvestmentPayee("a mutual fund", "MUTUAL FUND"),
        // MF, SIP and NPS are short enough to turn up in shop names and initials ("SIP N SNACK
        // CAFE"), so a match is only a suggestion unless the payment is an autopay mandate.
        InvestmentPayee("a mutual fund", "MF", sure = false),
        InvestmentPayee("a SIP", "SIP", sure = false),
        InvestmentPayee("NPS", "NPS", sure = false),
    )

    /**
     * The first payee in [payees] whose words appear in [counterparty] or in the part of [vpa]
     * before the "@", preferring one that is [InvestmentPayee.sure]. Null when none does. A UPI
     * ID inside [counterparty] counts only before its "@" too, as the handle after it names the
     * payer's bank or app, not the payee.
     */
    fun find(counterparty: String?, vpa: String?, payees: List<InvestmentPayee> = DEFAULT): InvestmentPayee? {
        val text = wordText(withoutUpiHandles(counterparty)) + wordText(vpa?.substringBefore('@'))
        val found = payees.filter { payee ->
            // The words as wordText writes them, so "nimbus capital" finds NIMBUS CAPITAL. Words
            // that leave nothing would match every payee, so such an entry is skipped.
            val wanted = wordText(payee.words).trim()
            wanted.isNotEmpty() && text.contains(" " + wanted + if (payee.prefix) "" else " ")
        }
        return found.firstOrNull { it.sure } ?: found.firstOrNull()
    }
}
