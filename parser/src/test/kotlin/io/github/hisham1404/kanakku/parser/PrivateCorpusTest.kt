package io.github.hisham1404.kanakku.parser

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Runs the parser over the developer's real bank SMS. They live only in
 * private/corpus/bank-sms.jsonl, which is never committed, so on any other computer this
 * test skips itself.
 *
 * It fails when a parsed number cannot be traced back to the SMS text: an amount, balance,
 * account digits or reference that is not in the message, or a date far from the day the
 * SMS arrived (CLAUDE.md rule 3). It also writes private/reports/parser-coverage.md, which
 * shows how many messages each template reads, up to two digit-masked examples of each, which
 * shapes no template reads yet, and each problem. Digits in the report are masked as 9, in the
 * problems as well as in the examples; names, UPI IDs and merchants are not, which is why the
 * report stays in private/. A failure message gives only the number of problems and the report's
 * path: Gradle prints it to the console and keeps it under build/, outside private/.
 *
 * Each run also writes reports/parser-outcomes.txt: one line per message, its line number in the
 * corpus and a short hash of everything the parser decided about it. A hash names no value.
 *
 * In the Android-like test run (see parserRegex) it writes parser-coverage-android.md and
 * parser-outcomes-android.txt instead, and fails when that run decided any message differently
 * from the normal run, which wrote its files just before: a different outcome count, or a
 * different hash for any one message, such as a changed amount, reference or hint.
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
        // One line per message: its line number in the corpus and a hash of what the parser decided.
        val outcomes = mutableListOf<String>()
        var lineNumber = 0
        corpus!!.forEachLine { line ->
            lineNumber++
            if (line.isBlank()) return@forEachLine
            // A line that is not a valid record fails the test by its line number only: the decoder's
            // own message quotes the line, which is a real SMS, and Gradle would print it.
            val record = try {
                json.decodeFromString(Record.serializer(), line)
            } catch (e: IllegalArgumentException) {
                // SerializationException is an IllegalArgumentException. Its cause is left out on purpose.
                fail("Corpus line $lineNumber is not a valid record")
            }
            val sms = Sms(record.sender, record.body, Instant.ofEpochMilli(record.date))
            val outcome = try {
                parser.parse(sms)
            } catch (e: Exception) {
                report.problem(sms, "the parser threw ${e::class.simpleName}: ${e.message}")
                outcomes += "$lineNumber threw ${e::class.simpleName}"
                return@forEachLine
            }
            // Every SmsOutcome is a data class (or an object), so toString() shows every field.
            outcomes += "$lineNumber ${shortHash(outcome.toString())}"
            report.add(sms, outcome)
            if (outcome is SmsOutcome.Recognised) checkTraceable(sms, outcome, report)
        }

        val reportFile = privateDir.resolve(if (androidLikeRegex) ANDROID_REPORT else NORMAL_REPORT)
        report.writeTo(reportFile)
        val outcomesFile = privateDir.resolve(if (androidLikeRegex) ANDROID_OUTCOMES else NORMAL_OUTCOMES)
        outcomesFile.writeText(outcomes.joinToString("\n", postfix = "\n"))
        if (androidLikeRegex) {
            assertSameCounts(privateDir.resolve(NORMAL_REPORT), reportFile)
            assertSameOutcomes(privateDir.resolve(NORMAL_OUTCOMES), outcomesFile)
        }
        assertTrue(report.problems.isEmpty(), report.failureMessage(reportFile))
    }

    // These two need no corpus.

    /** An invented SMS whose amount a broken template might read wrongly. */
    private val inventedSms = Sms(
        "VM-SBIUPI-S",
        "Dear SBI User, your A/c X4001-credited by Rs.500 on 18Aug26 transfer from KAVYA REDDY Ref No 604512398768 -SBI",
        Instant.EPOCH,
    )

    @Test
    fun `a failure says only how many values were not found and where the report is`() {
        val report = CoverageReport()
        report.problem(inventedSms, "sbi/transfer-from: amount 5000 paise is not in the text")
        val message = report.failureMessage(File("reports", "parser-coverage.md"))
        assertTrue(message.startsWith("1 parsed values are not in their SMS. See "), message)
        assertTrue(message.endsWith("parser-coverage.md."), message)
        assertFalse("KAVYA" in message, message)
        assertFalse("5000" in message, message)
        assertFalse("transfer-from" in message, message)
    }

    @Test
    fun `the report masks the digits of each problem as well as of its SMS`() {
        val report = CoverageReport()
        report.problem(inventedSms, "sbi/transfer-from: amount 5000 paise is not in the text")
        val problem = report.problems.single()
        assertTrue("amount 9999 paise is not in the text" in problem, problem)
        assertFalse(problem.any { it.isDigit() && it != '9' }, problem)
    }

    /**
     * Fails when the Android-like run counted outcomes differently from the normal run.
     * Compares only the lines that hold counts, which name no message.
     */
    private fun assertSameCounts(normal: File, android: File) {
        assertTrue(normal.isFile, "No normal-run report at $normal. Run .\\gradlew.bat :parser:test without --tests first.")
        assertEquals(
            countLines(normal.readText()),
            countLines(android.readText()),
            "With Android-like regex rules the parser decided some real messages differently. Compare $normal " +
                "with $android. If you changed the parser since the normal run, run :parser:test again.",
        )
    }

    /** The count lines of a coverage report: outcomes by bank, and the messages each template read. */
    private fun countLines(report: String): List<String> =
        report.lines().filter { it.startsWith("- **") || TEMPLATE_COUNT.matches(it) }

    /**
     * Fails when the Android-like run decided any one message differently from the normal run,
     * even when every count stayed the same, for example a different amount, reference or hint.
     * The failure names corpus line numbers only, never a message.
     */
    private fun assertSameOutcomes(normal: File, android: File) {
        assertTrue(normal.isFile, "No normal-run outcomes at $normal. Run .\\gradlew.bat :parser:test without --tests first.")
        val normalLines = normal.readLines()
        val androidLines = android.readLines()
        // zip pairs up the two lists line by line; each line starts with its corpus line number.
        val differing = normalLines.zip(androidLines).filter { (a, b) -> a != b }.map { (a, _) -> a.substringBefore(' ') }
        assertTrue(
            normalLines.size == androidLines.size && differing.isEmpty(),
            "With Android-like regex rules the parser read real messages differently at corpus lines ${differing.take(10)}. " +
                "Compare $normal with $android. If you changed the parser or the corpus since the normal run, run :parser:test again.",
        )
    }

    /** The first 16 hex digits of the SHA-256 hash of [text]. */
    private fun shortHash(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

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

    private val numberInText = parserRegex(Amounts.NUMBER)

    /** A number right after a currency marker, read the way the templates read it ("Rs.4" is ₹4, not ".4"). */
    private val moneyInText = parserRegex("""${Amounts.CURRENCY}\s?(${Amounts.NUMBER})""", ignoreCase = true)

    /** True when some number written in the text is exactly this many paise. */
    private fun amountIn(text: String, paise: Long): Boolean =
        numberInText.findAll(text).any { Amounts.toPaise(it.value) == paise } ||
            moneyInText.findAll(text).any { Amounts.toPaise(it.groupValues[1]) == paise }

    private companion object {
        const val NORMAL_REPORT = "reports/parser-coverage.md"
        const val ANDROID_REPORT = "reports/parser-coverage-android.md"
        const val NORMAL_OUTCOMES = "reports/parser-outcomes.txt"
        const val ANDROID_OUTCOMES = "reports/parser-outcomes-android.txt"

        /** A line such as "- sbi/upi-debit: 12" under "Messages read by each template". */
        val TEMPLATE_COUNT = parserRegex("""- [a-z0-9-]+/[a-z0-9-]+: \d+""")
    }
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

    /**
     * Records a value the parser read that its SMS does not hold. [what] quotes that value, so its
     * digits are masked too, like the SMS's.
     */
    fun problem(sms: Sms, what: String) {
        problems += "${mask(what)}\n    ${sms.sender}: ${mask(sms.text).take(320)}"
    }

    /**
     * What a failed run says: how many values were not found and where the report is. Gradle prints
     * it to the console and keeps it under build/, outside private/, so it never quotes an SMS, a
     * value from one or an exception's message.
     */
    fun failureMessage(reportFile: File): String = "${problems.size} parsed values are not in their SMS. See $reportFile."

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

        val OTP_WORDS = parserRegex("""\b(?:otp|one[- ]time password|verification code|passcode)\b""", ignoreCase = true)

        fun mask(text: String) = text.replace(parserRegex("""\d"""), "9")

        /** The first eight words with numbers collapsed, so messages that differ only in values group together. */
        fun shapeKey(text: String): String {
            val masked = mask(text).replace(parserRegex("""9[9,.]*9|9"""), "#")
            return parserRegex("""[A-Za-z#/:]+""").findAll(masked).take(8).joinToString(" ") { it.value.lowercase() }
        }
    }
}
