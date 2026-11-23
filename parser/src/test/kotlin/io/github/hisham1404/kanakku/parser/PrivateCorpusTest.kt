package io.github.hisham1404.kanakku.parser

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Runs the parser over the developer's real bank SMS. They live only in
 * private/corpus/bank-sms.jsonl, which is never committed, so on any other computer this
 * test skips itself.
 *
 * It fails when a parsed number cannot be traced back to the SMS text: an amount, balance,
 * account digits or reference that is not in the message, or a date far from the day the
 * SMS arrived (CLAUDE.md rule 3). It also writes private/reports/parser-coverage.md, which
 * shows how many messages each template reads, up to two digit-masked examples of each, and
 * which shapes no template reads yet. Digits in the report and in failure messages are
 * masked as 9; names, UPI IDs and merchants in the examples are not.
 */
class PrivateCorpusTest {
    @Serializable
    private data class Record(val sender: String, val date: Long, val body: String)

    private val json = Json { ignoreUnknownKeys = true }
    private val parser = SmsParser()

    @Test
    fun `real messages parse into fields found in their own text`() {
        val privateDir = System.getProperty("kanakku.privateDir")?.let(::File)
        val corpus = privateDir?.resolve("corpus/bank-sms.jsonl")
        assumeTrue(corpus != null && corpus.isFile, "No private corpus on this computer")

        val report = CoverageReport()
        corpus!!.forEachLine { line ->
            if (line.isBlank()) return@forEachLine
            val record = json.decodeFromString(Record.serializer(), line)
            val sms = Sms(record.sender, record.body, Instant.ofEpochMilli(record.date))
            val outcome = try {
                parser.parse(sms)
            } catch (e: Exception) {
                report.problem(sms, "the parser threw ${e::class.simpleName}: ${e.message}")
                return@forEachLine
            }
            report.add(sms, outcome)
            if (outcome is SmsOutcome.Recognised) checkTraceable(sms, outcome, report)
        }

        val reportFile = privateDir.resolve("reports/parser-coverage.md")
        report.writeTo(reportFile)
        assertTrue(
            report.problems.isEmpty(),
            "${report.problems.size} parsed values are not in their SMS. See $reportFile.\n" +
                report.problems.take(10).joinToString("\n"),
        )
    }

    private fun checkTraceable(sms: Sms, outcome: SmsOutcome.Recognised, report: CoverageReport) {
        val text = sms.text
        fun problem(what: String) = report.problem(sms, "${outcome.templateSet}/${outcome.template}: $what")
        fun amount(label: String, paise: Long?) {
            if (paise != null && !amountIn(text, paise)) problem("$label $paise paise is not in the text")
        }
        fun digits(label: String, value: String?) {
            if (value != null && value !in text) problem("$label '$value' is not in the text")
        }

        when (val m = outcome.message) {
            is BankMessage.Transaction -> {
                val t = m.txn
                if (TxnHint.INR_AMOUNT_MISSING !in t.hints) amount("amount", t.amountPaise)
                amount("balance", t.balancePaise)
                amount("available limit", t.availableLimitPaise)
                digits("account digits", t.accountDigits)
                digits("reference", t.reference)
                if (t.counterparty != null && !text.contains(t.counterparty, ignoreCase = true)) {
                    problem("counterparty is not in the text")
                }
                if (t.dateSource == DateSource.SMS_TEXT) {
                    val arrived = sms.receivedAt.atZone(IST).toLocalDate()
                    if (t.date.isAfter(arrived.plusDays(1)) || t.date.isBefore(arrived.minusDays(62))) {
                        problem("date ${t.date} is far from the day the SMS arrived, $arrived")
                    }
                }
            }
            is BankMessage.CardBill -> {
                amount("total due", m.totalDuePaise)
                amount("minimum due", m.minimumDuePaise)
                digits("account digits", m.accountDigits)
            }
            is BankMessage.Notice -> {
                amount("amount", m.amountPaise)
                digits("account digits", m.accountDigits)
            }
            is BankMessage.Declined -> {
                amount("amount", m.amountPaise)
                digits("account digits", m.accountDigits)
            }
        }
    }

    private val numberInText = Regex(Amounts.NUMBER)

    /** A number right after a currency marker, read the way the templates read it ("Rs.4" is ₹4, not ".4"). */
    private val moneyInText = Regex("""${Amounts.CURRENCY}\s?(${Amounts.NUMBER})""", RegexOption.IGNORE_CASE)

    /** True when some number written in the text is exactly this many paise. */
    private fun amountIn(text: String, paise: Long): Boolean =
        numberInText.findAll(text).any { Amounts.toPaise(it.value) == paise } ||
            moneyInText.findAll(text).any { Amounts.toPaise(it.groupValues[1]) == paise }
}

/** Counts outcomes and collects what no template reads yet, for private/reports/parser-coverage.md. */
private class CoverageReport {
    private val byBank = sortedMapOf<String, MutableMap<String, Int>>()
    private val byTemplate = sortedMapOf<String, Int>()
    /** Up to [EXAMPLES_PER_TEMPLATE] masked messages each template read, so a reviewer can see what it matched. */
    private val templateExamples = mutableMapOf<String, MutableList<String>>()
    private val unknownShapes = mutableMapOf<String, Shape>()
    private val otpWordsKept = mutableListOf<String>()
    val problems = mutableListOf<String>()

    private class Shape(val bank: String, var count: Int, val example: String)

    fun add(sms: Sms, outcome: SmsOutcome) {
        val bank = SenderIds.bankOf(sms.sender)?.name ?: "other (${SenderIds.header(sms.sender)})"
        val label = when (outcome) {
            is SmsOutcome.Recognised -> "recognised " + when (outcome.message) {
                is BankMessage.Transaction -> "transaction"
                is BankMessage.Notice -> "notice"
                is BankMessage.CardBill -> "card bill"
                is BankMessage.Declined -> "declined"
            }
            SmsOutcome.Otp -> "otp"
            SmsOutcome.NotFinancial -> "not financial"
            is SmsOutcome.Promotion -> "promotion"
            is SmsOutcome.Unknown -> "UNKNOWN"
        }
        byBank.getOrPut(bank) { sortedMapOf() }.merge(label, 1, Int::plus)
        if (outcome is SmsOutcome.Recognised) {
            val template = "${outcome.templateSet}/${outcome.template}"
            byTemplate.merge(template, 1, Int::plus)
            val examples = templateExamples.getOrPut(template) { mutableListOf() }
            val example = mask(sms.text).take(220)
            if (examples.size < EXAMPLES_PER_TEMPLATE && example !in examples) examples += example
        }
        if (outcome is SmsOutcome.Unknown) {
            val key = bank + " | " + shapeKey(sms.text)
            unknownShapes.getOrPut(key) { Shape(bank, 0, mask(sms.text).take(320)) }.count++
        }
        val stored = outcome is SmsOutcome.Recognised || outcome is SmsOutcome.Unknown
        if (stored && OTP_WORDS.containsMatchIn(sms.text) && otpWordsKept.size < 60) otpWordsKept += mask(sms.text).take(320)
    }

    fun problem(sms: Sms, what: String) {
        problems += "$what\n    ${sms.sender}: ${mask(sms.text).take(320)}"
    }

    fun writeTo(file: File) {
        file.parentFile.mkdirs()
        file.writeText(buildString {
            appendLine("# Parser coverage on the private corpus")
            appendLine()
            appendLine("Generated by PrivateCorpusTest. Digits are masked as 9. This file stays in private/ and is never committed.")
            appendLine()
            appendLine("## Outcomes by bank")
            appendLine()
            byBank.forEach { (bank, counts) ->
                val total = counts.values.sum()
                val unknown = counts["UNKNOWN"] ?: 0
                appendLine("- **$bank**: $total messages, $unknown unknown. " + counts.entries.joinToString { "${it.key} ${it.value}" })
            }
            appendLine()
            appendLine("## Messages read by each template")
            appendLine()
            byTemplate.forEach { (template, count) ->
                appendLine("- $template: $count")
                templateExamples[template].orEmpty().forEach { appendLine("    - $it") }
            }
            appendLine()
            appendLine("## Problems (${problems.size})")
            appendLine()
            problems.forEach { appendLine("- $it") }
            appendLine()
            appendLine("## Shapes no template reads yet, most common first")
            unknownShapes.values.groupBy { it.bank }.toSortedMap().forEach { (bank, shapes) ->
                appendLine()
                appendLine("### $bank (${shapes.sumOf { it.count }} messages, ${shapes.size} shapes)")
                appendLine()
                shapes.sortedByDescending { it.count }.take(80).forEach { appendLine("- [${it.count}] ${it.example}") }
            }
            appendLine()
            appendLine("## Kept messages that mention an OTP or code (check none is a real OTP)")
            appendLine()
            otpWordsKept.forEach { appendLine("- $it") }
        })
    }

    private companion object {
        const val EXAMPLES_PER_TEMPLATE = 2

        val OTP_WORDS = Regex("""\b(?:otp|one[- ]time password|verification code|passcode)\b""", RegexOption.IGNORE_CASE)

        fun mask(text: String) = text.replace(Regex("""\d"""), "9")

        /** The first eight words with numbers collapsed, so messages that differ only in values group together. */
        fun shapeKey(text: String): String {
            val masked = mask(text).replace(Regex("""9[9,.]*9|9"""), "#")
            return Regex("""[A-Za-z#/:]+""").findAll(masked).take(8).joinToString(" ") { it.value.lowercase() }
        }
    }
}
