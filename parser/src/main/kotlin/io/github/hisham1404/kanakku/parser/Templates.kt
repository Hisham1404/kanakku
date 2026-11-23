package io.github.hisham1404.kanakku.parser

import java.time.LocalDate
import java.time.LocalTime

/**
 * One message shape, such as "ICICI savings: UPI debit".
 *
 * [pattern] is a regular expression matched against the SMS text with spaces squeezed
 * ([Sms.text]), ignoring case. It names the parts it captures with `(?<name>...)` groups.
 * [read] turns a match into a [BankMessage], or returns null to let the next template try.
 *
 * Group names the helpers understand: amount, digits, party, vpa, ref, date, time,
 * balance, limit, fcur (foreign currency code) and famount (foreign amount).
 */
class Template(
    val name: String,
    pattern: String,
    private val read: (Fields, Sms) -> BankMessage?,
) {
    private val regex = Regex(pattern, RegexOption.IGNORE_CASE)
    private val groupNames: Set<String> =
        Regex("""\(\?<([a-zA-Z][a-zA-Z0-9]*)>""").findAll(pattern).map { it.groupValues[1] }.toSet()

    fun match(sms: Sms): BankMessage? {
        val m = regex.find(sms.text) ?: return null
        return read(Fields(m, groupNames), sms)
    }
}

/** The named parts of a template match, with helpers that turn them into paise, dates and times. */
class Fields(private val match: MatchResult, private val names: Set<String>) {
    /** The captured text, trimmed, or null when the group is missing, did not take part, or is blank. */
    operator fun get(name: String): String? {
        if (name !in names) return null
        return match.groups[name]?.value?.trim()?.trim(',', ';')?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun paise(name: String): Long? = get(name)?.let(Amounts::toPaise)
    fun date(name: String): LocalDate? = get(name)?.let(SmsDates::parseDate)
    fun time(name: String): LocalTime? = get(name)?.let(SmsDates::parseTime)

    /** True when the template's match contains this text, ignoring case. */
    fun mentions(text: String): Boolean = match.value.contains(text, ignoreCase = true)
}

/**
 * The templates for one sender family and account type, for example ICICI savings.
 * [version] goes up by one whenever a template changes, so the app can re-read old
 * messages with the newer parser (CLAUDE.md, "Parsers").
 */
abstract class TemplateSet(val id: String, val bank: Bank, val version: Int) {
    abstract val templates: List<Template>

    /** The first template that recognises this SMS, with what it read. */
    fun recognise(sms: Sms): Pair<Template, BankMessage>? {
        for (template in templates) {
            val message = template.match(sms) ?: continue
            return template to message
        }
        return null
    }

    /**
     * Builds a transaction from the standard group names. When the SMS has no date, the
     * date is the day the SMS arrived, and the transaction records that it was a fallback.
     * When the SMS gives only a foreign amount, or a rupee amount of 0 next to a foreign
     * amount, the rupee amount is 0 and the transaction carries [TxnHint.INR_AMOUNT_MISSING]
     * so it goes to review. An alert for ₹0 with no foreign amount (or a foreign amount of 0),
     * usually a merchant checking a card, becomes a [NoticeType.ZERO_AMOUNT] notice: no money
     * moved. Returns null when no amount can be read, so the next template can try.
     */
    protected fun transaction(
        f: Fields,
        sms: Sms,
        instrument: Instrument,
        direction: Direction,
        channel: Channel,
        hints: Set<TxnHint> = emptySet(),
        counterparty: String? = f["party"],
        vpa: String? = f["vpa"],
        reference: String? = f["ref"],
    ): BankMessage? {
        val amount = f.paise("amount")
        val foreign = f["fcur"]?.let { cur -> f.paise("famount")?.let { ForeignAmount(cur.uppercase(), it) } }
        if (amount == null && foreign == null) return null
        val rupeesGiven = amount != null && amount > 0
        val foreignGiven = foreign != null && foreign.minorUnits > 0
        if (!rupeesGiven && !foreignGiven) return BankMessage.Notice(NoticeType.ZERO_AMOUNT, f["digits"], 0)
        var allHints = hints
        if (foreign != null) allHints = allHints + TxnHint.FOREIGN_CURRENCY
        if (!rupeesGiven) allHints = allHints + TxnHint.INR_AMOUNT_MISSING
        val written = f.date("date")
        return BankMessage.Transaction(
            ParsedTransaction(
                instrument = instrument,
                accountDigits = f["digits"]?.filter(Char::isDigit)?.takeIf { it.isNotEmpty() },
                amountPaise = amount ?: 0,
                direction = direction,
                channel = channel,
                counterparty = counterparty?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotBlank() },
                vpa = vpa?.lowercase(),
                reference = reference,
                date = written ?: sms.receivedAt.atZone(IST).toLocalDate(),
                dateSource = if (written != null) DateSource.SMS_TEXT else DateSource.RECEIVED_TIME,
                time = f.time("time"),
                balancePaise = f.paise("balance"),
                availableLimitPaise = f.paise("limit"),
                foreign = foreign,
                hints = allHints,
            ),
        )
    }

    /** Shorthand for a notice, reading the standard digits and amount groups. */
    protected fun notice(f: Fields, type: NoticeType): BankMessage.Notice =
        BankMessage.Notice(type, f["digits"]?.filter(Char::isDigit), f.paise("amount"))

    /**
     * A last template for messages that name no amount and use no word for money moving,
     * such as "PAN updated for your account". They cannot be transactions, so they are
     * filed as notices instead of filling the unknown queue. An advert is left alone, so the
     * parser still files it as an advert.
     */
    protected fun serviceNotice(): Template = Template("service-notice", NO_MONEY) { _, sms ->
        if (PromotionDetector.isPromotion(sms)) null else BankMessage.Notice(NoticeType.OTHER)
    }

    private companion object {
        /** No currency amount anywhere, and none of the words banks use when money moves. */
        const val NO_MONEY = """^(?!.*(?:Rs\.?|INR|₹)\s?\.?\d)""" +
            """(?!.*\b(?:debited|credited|spent|withdrawn|deducted|refund|refunded|reversal|reversed|paid|transferred|sent|received in)\b).+"""
    }
}
