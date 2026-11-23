package io.github.hisham1404.kanakku.parser

/**
 * The banks and card issuers Kanakku has templates for.
 *
 * [FEDERAL] is the odd one out: it is an old Federal Bank savings account that Kanakku reads
 * but does not track. Its messages are kept as notices, so they never reach the ledger.
 */
enum class Bank(val displayName: String) {
    ICICI("ICICI Bank"),
    SBI("State Bank of India"),
    SLICE("slice"),
    JUPITER_EDGE("Jupiter Edge+ (CSB Bank)"),
    FEDERAL("Federal Bank"),
}

/**
 * Reads Indian sender IDs.
 *
 * Under the TRAI rules a sender ID has a two-letter operator prefix, a six-character
 * header that names the business, and since 2025 often a one-letter suffix:
 * S = service, T = transactional, P = promotional, G = government.
 * The same bank shows up as "JX-ICICIT-S", "AD-ICICIT", "VMICICIT" (older phones dropped
 * the hyphen) or just "ICICIT", so Kanakku matches the six-character header, never the
 * whole string.
 */
object SenderIds {
    private val WITH_PREFIX = parserRegex("""^[A-Z]{2}-?([A-Z0-9]{6})(?:-([A-Z]))?$""")
    private val BARE = parserRegex("""^([A-Z0-9]{6})(?:-([A-Z]))?$""")
    private val PHONE = parserRegex("""^\+?\d{10,13}$""")

    /**
     * The headers each bank sends from. Checked against the real inbox in November 2026.
     *
     * Federal Bank's OTP header, FEDOTP, is left out on purpose. It sends nothing but OTPs.
     * A message from a bank header that no template reads goes to the unknown queue and is
     * stored, so if FEDOTP were a bank header, an OTP that [OtpDetector] missed would be
     * stored too (CLAUDE.md rule 5). From a sender that is not a bank, such a message is
     * dropped, unless it reads like money moving in an account.
     *
     * ICICIO and SBIOTP below also send only OTPs on the real inbox, yet are still bank
     * headers. Taking them out too would be a separate change, not made yet.
     */
    private val HEADERS: Map<String, Bank> = buildMap {
        listOf("ICICIT", "ICICIB", "ICICIO").forEach { put(it, Bank.ICICI) }
        listOf(
            "SBIUPI", "CBSSBI", "ATMSBI", "SBIINB", "SBIPSG", "SBIBNK", "SBIOTP",
            "SBIRWZ", "SBIISD", "SBIEIS", "SBIGEN", "SBICMP", "SBIDGT", "SBYONO",
        ).forEach { put(it, Bank.SBI) }
        listOf("SLCBNK", "SLCEIT").forEach { put(it, Bank.SLICE) }
        listOf("JTEDGE", "CSBBNK", "ONJPTR", "MYJPTR", "JUPTER").forEach { put(it, Bank.JUPITER_EDGE) }
        put("FEDBNK", Bank.FEDERAL)
    }

    /** The six-character header, for example "SBIUPI" from "VM-SBIUPI-S". Null for phone numbers. */
    fun header(sender: String): String? {
        val s = sender.trim().uppercase()
        if (PHONE.matches(s)) return null
        WITH_PREFIX.matchEntire(s)?.let { return it.groupValues[1] }
        BARE.matchEntire(s)?.let { return it.groupValues[1] }
        return s.takeIf { it.any(Char::isLetter) }
    }

    /** The suffix letter (S, T, P or G), or null when the sender ID has none. */
    fun suffix(sender: String): Char? {
        val s = sender.trim().uppercase()
        val m = WITH_PREFIX.matchEntire(s) ?: BARE.matchEntire(s) ?: return null
        return m.groupValues[2].firstOrNull()
    }

    /** The bank behind a sender ID, or null when it is not one of ours. */
    fun bankOf(sender: String): Bank? = header(sender)?.let { HEADERS[it] }

    /** True for a business sender ID that marks itself promotional with "-P". */
    fun isPromotional(sender: String): Boolean = suffix(sender) == 'P'

    /** True when the sender is a phone number, so the SMS came from a person. */
    fun isPhoneNumber(sender: String): Boolean = PHONE.matches(sender.trim())
}
