package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.Sms
import io.github.hisham1404.kanakku.parser.SmsOutcome
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.parser.androidLikeRegex
import io.github.hisham1404.kanakku.parser.categories.CategoryDecision
import io.github.hisham1404.kanakku.parser.categories.CategoryLayer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Runs the ledger rules over the developer's real bank SMS and writes what they decided to
 * private/reports/ledger-summary.md, or ledger-summary-android.md in the Android-like run, so the
 * two can be compared byte for byte. The messages live only in private/corpus/bank-sms.jsonl,
 * which is never committed, so on any other computer this test skips itself, like
 * PrivateCorpusTest.
 *
 * It is a report, not a gate: it fails only when something crashes, and it prints nothing.
 * Account digits in the report are masked except the last 2.
 *
 * The app's accounts table does not exist yet, so the accounts are inferred: per bank and
 * instrument, the last digits seen in at least [MIN_TRANSACTIONS] transactions. Digits that end
 * one another, such as a 4-digit and a 6-digit form of one account number, count as one account.
 * Debit card digits join their bank's bank account when the bank has exactly one. Your own names
 * and UPI IDs come from private/ledger-config.json when it exists:
 * {"selfNames": ["..."], "selfVpas": ["..."]}, both keys optional.
 *
 * The messages go through [LedgerReplay], which adds each SMS transaction in turn with
 * [LedgerPipeline.add], and then through [LedgerPipeline.rebuild] as a whole, the two ways the
 * phone runs the ledger. The review section counts why rows wait for review, and the last section
 * runs the categoriser over the real spends.
 */
class PrivateLedgerReportTest {
    @Serializable
    private data class Record(val sender: String, val date: Long, val body: String)

    @Serializable
    private data class LedgerConfig(val selfNames: List<String> = emptyList(), val selfVpas: List<String> = emptyList())

    /** One parsed message: its line in the corpus, when it arrived and what the parser decided. */
    private class Parsed(val line: Int, val receivedAt: Instant, val outcome: SmsOutcome)

    /** One account's last digits, in their most common form, and how many transactions showed them in any form. */
    private class Cluster(val digits: String, val transactions: Int)

    /** The inferred accounts, with what the report says about them. */
    private class Inferred(
        val accounts: List<Account>,
        val seenIn: Map<Long, Int>,
        val unattachedDebitCards: Int,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val parser = SmsParser()

    @Test
    fun `the ledger rules over the real messages, written to a private report`() {
        val privateDir = System.getProperty("kanakku.privateDir")?.let(::File)
        val corpus = privateDir?.resolve("corpus/bank-sms.jsonl")
        assumeTrue(corpus != null && corpus.isFile, "No private corpus on this computer")
        val dir = privateDir!!

        val parsed = mutableListOf<Parsed>()
        var parserCrashes = 0
        var badLines = 0
        var lineNumber = 0
        corpus!!.forEachLine { line ->
            lineNumber++
            if (line.isBlank()) return@forEachLine
            val record = decodeRecord(line)
            if (record == null) {
                badLines++
                return@forEachLine
            }
            val receivedAt = Instant.ofEpochMilli(record.date)
            try {
                parsed += Parsed(lineNumber, receivedAt, parser.parse(Sms(record.sender, record.body, receivedAt)))
            } catch (e: Exception) {
                // PrivateCorpusTest names these; this report only counts them.
                parserCrashes++
            }
        }
        // Arrival order, the way the app's worker sees messages. The corpus line breaks ties.
        val ordered = parsed.sortedWith(compareBy<Parsed>({ it.receivedAt }, { it.line }))

        val (config, configStatus) = readConfig(dir.resolve("ledger-config.json"))
        val inferred = inferAccounts(ordered)
        val context = LedgerContext(inferred.accounts, config.selfNames, config.selfVpas)
        val replay = LedgerReplay(context, FIRST_RUN_CATEGORISER)
        for (message in ordered) replay.add(message.line.toLong(), message.receivedAt, message.outcome)

        // The same ledger rebuilt in one go, as if the first scan ran on the day of the latest message.
        val firstScanDay = ordered.maxOfOrNull { it.receivedAt }?.atZone(IST)?.toLocalDate()
        val historyBefore = firstScanDay?.let(LedgerPipeline::historyStart)
        val rebuilt = LedgerPipeline(context, FIRST_RUN_CATEGORISER, historyBefore).rebuild(transactionsOf(ordered))

        val report = buildReport(ordered, parserCrashes, badLines, configStatus, inferred, replay, rebuilt, historyBefore)
        val file = dir.resolve(if (androidLikeRegex) ANDROID_REPORT else NORMAL_REPORT)
        file.parentFile.mkdirs()
        file.writeText(report)
    }

    @Test
    fun `a corpus line that is not a whole record is skipped, and its text never reaches an error`() {
        // An invented line, cut off in the middle of its body.
        val cut = """{"sender": "VM-EXAMPL-S", "date": 0, "body": "Rs 500.00 debited from A/c XX0000 to NIMB"""
        assertNull(decodeRecord(cut))
        assertNull(decodeRecord("""{"sender": "VM-EXAMPL-S", "body": "no date"}"""))
        assertEquals(Record("VM-EXAMPL-S", 0, "invented"), decodeRecord("""{"sender": "VM-EXAMPL-S", "date": 0, "body": "invented"}"""))
    }

    /**
     * The record on one corpus line, or null when the line is not a whole record, such as a line
     * cut short. The error is dropped unread, because its message can quote the line, which is a
     * real SMS, and a test's error message ends up in Gradle's output.
     */
    private fun decodeRecord(line: String): Record? = try {
        json.decodeFromString(Record.serializer(), line)
    } catch (e: Exception) {
        null
    }

    /** Every SMS transaction among [ordered], numbered by its corpus line, as the phone hands them to [LedgerPipeline.rebuild]. */
    private fun transactionsOf(ordered: List<Parsed>): List<SmsTransaction> = ordered.mapNotNull { message ->
        val outcome = message.outcome as? SmsOutcome.Recognised
        val txn = (outcome?.message as? BankMessage.Transaction)?.txn
        if (outcome == null || txn == null) null else SmsTransaction(message.line.toLong(), outcome.bank, txn, message.receivedAt)
    }

    /** The config and a few words on it for the report, which name only counts. */
    private fun readConfig(file: File): Pair<LedgerConfig, String> {
        if (!file.isFile) return LedgerConfig() to "not found, so no self names or own UPI IDs"
        return try {
            val config = json.decodeFromString(LedgerConfig.serializer(), file.readText())
            config to "${config.selfNames.size} self names, ${config.selfVpas.size} own UPI IDs"
        } catch (e: IllegalArgumentException) {
            // SerializationException, thrown for a file that is not the expected JSON, is an IllegalArgumentException.
            LedgerConfig() to "could not be read, so no self names or own UPI IDs"
        }
    }

    /** The accounts the corpus shows, as described in the class KDoc. */
    private fun inferAccounts(ordered: List<Parsed>): Inferred {
        val seen = mutableMapOf<Pair<Bank, Instrument>, MutableMap<String, Int>>()
        for (message in ordered) {
            val outcome = message.outcome as? SmsOutcome.Recognised ?: continue
            val txn = (outcome.message as? BankMessage.Transaction)?.txn ?: continue
            val digits = txn.accountDigits?.trim() ?: continue
            if (!isLastDigits(digits)) continue
            seen.getOrPut(outcome.bank to txn.instrument) { mutableMapOf() }.merge(digits, 1, Int::plus)
        }

        val accounts = mutableListOf<Account>()
        val seenIn = mutableMapOf<Long, Int>()
        val debitCards = mutableListOf<Pair<Bank, String>>()
        var nextId = 1L
        val keys = seen.keys.sortedWith(compareBy({ it.first.ordinal }, { it.second.ordinal }))
        for (key in keys) {
            val (bank, instrument) = key
            for (cluster in clusters(seen.getValue(key))) {
                if (cluster.transactions < MIN_TRANSACTIONS) continue
                if (instrument == Instrument.DEBIT_CARD) {
                    debitCards += bank to cluster.digits
                    continue
                }
                val type = instrument.accountType
                val what = if (type == AccountType.CREDIT_CARD) "card" else "account"
                val account = Account(nextId++, "${bank.displayName} $what", bank, type, cluster.digits)
                accounts += account
                seenIn[account.id] = cluster.transactions
            }
        }

        var unattached = 0
        for ((bank, digits) in debitCards) {
            val index = accounts.indices.filter { accounts[it].bank == bank && accounts[it].type == AccountType.BANK_ACCOUNT }
            if (index.size != 1) {
                unattached++
                continue
            }
            val account = accounts[index.single()]
            val known = digitsMatch(account.digits, digits) || account.cardDigits.any { digitsMatch(it, digits) }
            if (!known) accounts[index.single()] = account.copy(cardDigits = account.cardDigits + digits)
        }
        return Inferred(accounts, seenIn, unattached)
    }

    /**
     * Groups digits that end one another into one account: longest first, so a short form joins
     * the longer number it ends. A short form that ends two different numbers stays on its own.
     * Each group is written in its most common form.
     */
    private fun clusters(counts: Map<String, Int>): List<Cluster> {
        val order = counts.entries.sortedWith(compareBy({ -it.key.length }, { -it.value }, { it.key }))
        val groups = mutableListOf<MutableList<Map.Entry<String, Int>>>()
        for (entry in order) {
            val fits = groups.filter { group -> group.any { digitsMatch(it.key, entry.key) } }
            if (fits.size == 1) fits.single() += entry else groups += mutableListOf(entry)
        }
        return groups.map { group ->
            val commonest = group.sortedWith(compareBy({ -it.value }, { -it.key.length }, { it.key })).first()
            Cluster(commonest.key, group.sumOf { it.value })
        }
    }

    private fun buildReport(
        ordered: List<Parsed>,
        parserCrashes: Int,
        badLines: Int,
        configStatus: String,
        inferred: Inferred,
        replay: LedgerReplay,
        rebuilt: Rebuilt,
        historyBefore: LocalDate?,
    ): String = buildString {
        val entries = replay.entries
        val steps = replay.steps
        val accounts = inferred.accounts.associateBy { it.id }
        val kept = steps.filter { it.duplicate?.sure != true }

        appendLine("# Ledger summary on the private corpus")
        appendLine()
        appendLine(
            "Generated by PrivateLedgerReportTest. Account digits are masked except the last 2. " +
                "This file stays in private/ and is never committed.",
        )
        appendLine()

        appendLine("## Input")
        appendLine()
        val outcomes = ordered.groupingBy { label(it.outcome) }.eachCount()
        appendLine("- Messages parsed: ${ordered.size}. Parser crashes: $parserCrashes. Corpus lines that were not a whole record: $badLines")
        for (name in OUTCOME_LABELS) appendLine("- ${name.replaceFirstChar { it.uppercase() }}: ${outcomes[name] ?: 0}")
        appendLine("- ledger-config.json: $configStatus")
        appendLine()

        appendLine("## Accounts inferred")
        appendLine()
        appendLine("Per bank and instrument, last digits seen in at least $MIN_TRANSACTIONS transactions.")
        appendLine()
        appendLine("| Id | Bank | Type | Digits | Seen in | Debit cards |")
        appendLine("|---|---|---|---|---|---|")
        for (account in inferred.accounts) {
            val cards = account.cardDigits.joinToString(", ") { mask(it) }.ifEmpty { "-" }
            appendLine(
                "| ${account.id} | ${account.bank?.displayName} | ${typeName(account.type)} | ${mask(account.digits)} | " +
                    "${inferred.seenIn[account.id] ?: 0} | $cards |",
            )
        }
        appendLine()
        appendLine("- Debit cards that could not join an account, because their bank has no single bank account: ${inferred.unattachedDebitCards}")
        appendLine()

        appendLine("## Account matching")
        appendLine()
        val matches = steps.groupingBy { matchName(it.match) }.eachCount()
        appendLine("| Result | Transactions |")
        appendLine("|---|---|")
        for (name in MATCH_NAMES) appendLine("| $name | ${matches[name] ?: 0} |")
        appendLine()
        appendLine("### Transactions with no account")
        appendLine()
        val noAccount = steps.filter { it.match.accountOrNull == null }
            .groupingBy { "| ${it.bank.displayName} | ${it.txn.instrument.name.lowercase()} | ${matchName(it.match).lowercase()} |" }
            .eachCount()
            .toSortedMap()
        appendLine("| Bank | Instrument | Why | Transactions |")
        appendLine("|---|---|---|---|")
        for ((row, count) in noAccount) appendLine("$row $count |")
        appendLine()

        appendLine("## Kinds")
        appendLine()
        appendLine(
            "\"As decided\" is what the kind rules chose for each transaction that is not an excluded duplicate; \"unsure\" ones " +
                "go to the review inbox. \"In the ledger\" is each row's kind after pairing, with derived card legs and without " +
                "excluded duplicates.",
        )
        appendLine()
        val decided = kept.groupingBy { it.decision.kind }.eachCount()
        val unsure = kept.filter { !it.decision.sure }.groupingBy { it.decision.kind }.eachCount()
        val inLedger = entries.filter { !it.excluded }.groupingBy { it.kind }.eachCount()
        appendLine("| Kind | As decided | Unsure | In the ledger |")
        appendLine("|---|---|---|---|")
        for (kind in Kind.entries) appendLine("| $kind | ${decided[kind] ?: 0} | ${unsure[kind] ?: 0} | ${inLedger[kind] ?: 0} |")
        appendLine()

        appendLine("## Deciding rules")
        appendLine()
        val byRule = kept.groupingBy { it.decision.rule }.eachCount()
        val unsureByRule = kept.filter { !it.decision.sure }.groupingBy { it.decision.rule }.eachCount()
        appendLine("| Rule | Transactions | Unsure |")
        appendLine("|---|---|---|")
        for (rule in KindRule.entries) appendLine("| $rule | ${byRule[rule] ?: 0} | ${unsureByRule[rule] ?: 0} |")
        appendLine()

        appendLine("## Duplicates")
        appendLine()
        val duplicates = steps.filter { it.duplicate?.sure == true }
        val byReference = duplicates.count { replay.entry(it.entryId).reference != null }
        appendLine("- Duplicates found and excluded: ${duplicates.size} (by reference ${byReference}, by account, time and payee ${duplicates.size - byReference})")
        appendLine(
            "- Possible duplicates kept for review: ${steps.count { it.duplicate?.sure == false }} (the same account, amount and " +
                "payee within 10 minutes, but no balance, limit or arrival time shows they are one payment)",
        )
        appendLine(
            "- Near misses, not merged: ${nearMisses(entries)} (same bank, account, direction, amount and day within " +
                "10 minutes, but only one of the two has a reference)",
        )
        appendLine()

        appendLine("## Pairs")
        appendLine()
        val pairs = steps.mapNotNull { it.pair }
        appendLine("| Type | Strong | Weak |")
        appendLine("|---|---|---|")
        for (type in PairType.entries) {
            val strong = pairs.count { it.type == type && it.strength == PairStrength.STRONG }
            val weak = pairs.count { it.type == type && it.strength == PairStrength.WEAK }
            appendLine("| $type | $strong | $weak |")
        }
        appendLine()
        val waiting = kept.count { it.decision.needsPair && replay.entry(it.entryId).linkedId == null }
        appendLine("- Card bill payments from rules g and h still waiting for the card's side: $waiting")
        appendLine("- Derived card legs: ${steps.count { it.derived != null }}")
        appendLine()

        appendLine("## Card bills")
        appendLine()
        appendLine(
            "A card's first bill has no previous bill to start from, so it is not checked. A bill with the same due date as " +
                "the previous one is a reminder of it, and one with a new due date is a new bill. When either has no due date, " +
                "a bill within 20 days of the previous one is taken as its reminder. Each bill is checked against the card's " +
                "rows whose SMS arrived after the previous bill's SMS and up to its own. Money moved out of the card " +
                "(self-transfer debits) counts as spending on it.",
        )
        appendLine()
        appendLine("| Card | Bills | First | Reminders | No total | Checked | Agree | Gaps |")
        appendLine("|---|---|---|---|---|---|---|---|")
        val billsByCard = replay.bills.groupBy { it.cardId }
        for ((cardId, bills) in billsByCard.entries.sortedBy { it.key ?: Long.MAX_VALUE }) {
            val name = cardId?.let { accounts[it] }?.let { cardName(it) } ?: "no card matched"
            fun count(status: LedgerReplay.BillStatus) = bills.count { it.status == status }
            val checked = bills.filter { it.status == LedgerReplay.BillStatus.CHECKED }
            appendLine(
                "| $name | ${bills.size} | ${count(LedgerReplay.BillStatus.FIRST)} | ${count(LedgerReplay.BillStatus.REMINDER)} | " +
                    "${count(LedgerReplay.BillStatus.NO_TOTAL)} | ${checked.size} | ${checked.count { it.gap == null }} | " +
                    "${checked.count { it.gap != null }} |",
            )
        }
        appendLine()
        val gaps = replay.bills.mapNotNull { bill -> bill.gap?.let { gap -> bill to gap } }
        if (gaps.isNotEmpty()) {
            appendLine("| Card | Period | Bill | In the ledger | Gap |")
            appendLine("|---|---|---|---|---|")
            for ((bill, gap) in gaps) {
                val name = bill.cardId?.let { accounts[it] }?.let { cardName(it) } ?: "-"
                appendLine(
                    "| $name | ${day(gap.from)} to ${day(gap.to)} | ${signedRupees(gap.billTotalPaise)} | " +
                        "${signedRupees(gap.trackedPaise)} | ${signedRupees(gap.gapPaise)} |",
                )
            }
            appendLine()
        }

        appendLine("## Month by month")
        appendLine()
        appendLine(
            "Spending follows the spendline rules, cash withdrawals counted. Transfers and card payments count each " +
                "movement once: the debit side, plus credits with no pair. Excluded duplicates are left out.",
        )
        appendLine()
        appendLine("| Month | Rows | Spending | Income | Transfers | Card payments |")
        appendLine("|---|---|---|---|---|---|")
        val counted = entries.filter { !it.excluded }
        val months = counted.map { YearMonth.from(it.date) }.toSortedSet()
        for (month in months) {
            val rows = counted.filter { YearMonth.from(it.date) == month }
            val income = rows.filter { it.kind == Kind.INCOME }.sumOf { it.amountPaise }
            appendLine(
                "| $month | ${rows.size} | ${signedRupees(spendline(month, entries).totalPaise)} | ${signedRupees(income)} | " +
                    "${signedRupees(movedOnce(rows, Kind.SELF_TRANSFER))} | ${signedRupees(movedOnce(rows, Kind.CARD_PAYMENT))} |",
            )
        }
        appendLine()

        appendLine("## Spendline")
        appendLine()
        val latest = ordered.maxOfOrNull { it.receivedAt }
        if (latest == null) {
            appendLine("- No messages.")
        } else {
            val month = YearMonth.from(latest.atZone(IST)).minusMonths(1)
            appendLine(
                "- Latest full month, $month: ${signedRupees(spendline(month, entries, countCashWithdrawals = true).totalPaise)} " +
                    "with cash withdrawals counted, ${signedRupees(spendline(month, entries, countCashWithdrawals = false).totalPaise)} without.",
            )
        }
        appendLine()

        appendReview(replay.rows, rebuilt, historyBefore)
        appendCategorisation(replay.rows)
    }

    /**
     * The "Review inbox" section: why rows wait for review (decision 7), in the ledger as [rows]
     * hold it, and in [rebuilt], the same ledger rebuilt as the first scan would leave it, with every
     * row dated before [historyBefore] taken as history (decision 8). It names counts only. The
     * rebuild must make the same rows as adding each SMS in turn, history aside; the last line says
     * whether it did.
     */
    private fun StringBuilder.appendReview(rows: List<LedgerRow>, rebuilt: Rebuilt, historyBefore: LocalDate?) {
        appendLine("## Review inbox")
        appendLine()
        appendLine(
            "Why rows wait for review; a row can wait for more than one reason. \"All rows\" is the ledger above. \"After the " +
                "first scan\" is the same ledger rebuilt as if the first scan ran on the day of the latest message, so rows " +
                "dated before ${historyBefore?.let(::day) ?: "-"} come in as history and wait for nothing.",
        )
        appendLine()
        appendLine("| Reason | All rows | After the first scan |")
        appendLine("|---|---|---|")
        for (reason in ReviewReason.entries) {
            appendLine("| $reason | ${rows.count { reason in it.review }} | ${rebuilt.rows.count { reason in it.review }} |")
        }
        appendLine("| Any reason | ${rows.count { it.needsReview }} | ${rebuilt.rows.count { it.needsReview }} |")
        appendLine()
        // One answer files every row of a merchant, so the category questions are counted by merchant key or UPI ID.
        val payees = rebuilt.rows.filter { ReviewReason.CATEGORY in it.review }.mapNotNull { it.category?.merchant }
        val merchants = payees.mapNotNull { it.key ?: it.upiId }.toSet().size
        val unnamed = payees.count { it.key == null && it.upiId == null }
        appendLine("- Category questions after the first scan, one per merchant: $merchants, and $unnamed more for rows that name no payee")
        val expected = rows.map { if (historyBefore != null && it.entry.date.isBefore(historyBefore)) it.copy(review = emptySet()) else it }
        appendLine("- The rebuild made the same rows as adding each SMS in turn, history aside: ${if (rebuilt.rows == expected) "yes" else "no"}")
        appendLine()
    }

    /**
     * The "Categorisation" section: what the ledger pipeline decided for every spend, with the bundled
     * dictionary and no rules or past labels, as on the app's first run. It gives counts and
     * percentages, and lists the commonest merchant keys no layer knew, which this private file may name.
     *
     * A function written `StringBuilder.name()` is an extension function: inside it, `appendLine`
     * writes to the StringBuilder it is called on, here the one [buildReport] is filling.
     */
    private fun StringBuilder.appendCategorisation(rows: List<LedgerRow>) {
        appendLine("## Categorisation")
        appendLine()
        appendLine(
            "Spends in the ledger, without excluded duplicates and derived rows, through the categoriser with the bundled " +
                "dictionary and no rules or past labels yet. Each distinct payee is categorised once.",
        )
        appendLine()
        val spends = rows.filter { it.entry.kind == Kind.SPEND && !it.entry.excluded && !it.entry.derived }
        // The pipeline categorised every row as it joined or changed, once per distinct payee.
        val decisions = spends.map { checkNotNull(it.category) }
        val payees = spends.map { Triple(it.entry.counterparty, it.entry.vpa, it.entry.channel) }.toSet()
        val total = decisions.size
        fun share(count: Int): String = if (total == 0) "-" else String.format(Locale.ROOT, "%.1f%%", 100.0 * count / total)

        fun group(decision: CategoryDecision): String = when (decision.layer) {
            CategoryLayer.DICTIONARY -> CATEGORY_GROUPS[0]
            CategoryLayer.FUZZY -> if (decision.needsReview) CATEGORY_GROUPS[2] else CATEGORY_GROUPS[1]
            CategoryLayer.PERSON_DEFAULT -> CATEGORY_GROUPS[3]
            CategoryLayer.NONE -> when {
                decision.merchant.key != null -> CATEGORY_GROUPS[4]
                decision.merchant.upiId != null -> CATEGORY_GROUPS[5]
                else -> CATEGORY_GROUPS[6]
            }
            // Every other layer by name, so a new layer must be placed here before this compiles.
            CategoryLayer.USER_RULE, CategoryLayer.CORRECTION, CategoryLayer.MODEL, CategoryLayer.MANUAL, CategoryLayer.KIND ->
                CATEGORY_GROUPS[7]
        }
        val counts = decisions.groupingBy(::group).eachCount()
        appendLine("| Layer | Spends | Share |")
        appendLine("|---|---|---|")
        for (name in CATEGORY_GROUPS) appendLine("| $name | ${counts[name] ?: 0} | ${share(counts[name] ?: 0)} |")
        appendLine("| All spends | $total | ${share(total)} |")
        appendLine()

        val decidedAlone = decisions.count { !it.needsReview }
        val keys = decisions.mapNotNull { it.merchant.key }.toSet()
        fun keysIn(layer: CategoryLayer) = decisions.filter { it.layer == layer }.mapNotNull { it.merchant.key }.toSet().size
        appendLine("- Decided without review: $decidedAlone (${share(decidedAlone)})")
        appendLine("- Distinct payees (counterparty, UPI ID and channel): ${payees.size}")
        appendLine(
            "- Distinct merchant keys: ${keys.size}. Known to the dictionary: ${keysIn(CategoryLayer.DICTIONARY)}. " +
                "Fuzzy matched: ${keysIn(CategoryLayer.FUZZY)}. Taken for a person: ${keysIn(CategoryLayer.PERSON_DEFAULT)}. " +
                "Unknown: ${keysIn(CategoryLayer.NONE)}",
        )
        appendLine("- Distinct UPI IDs: ${decisions.mapNotNull { it.merchant.upiId }.toSet().size}")
        appendLine()

        appendLine("### Commonest merchant keys no layer knew")
        appendLine()
        val unknown = decisions.filter { it.layer == CategoryLayer.NONE }.mapNotNull { it.merchant.key }
            .groupingBy { it }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(UNKNOWN_KEYS_LISTED)
        if (unknown.isEmpty()) {
            appendLine("- None.")
        } else {
            appendLine("| Merchant key | Spends |")
            appendLine("|---|---|")
            for ((key, count) in unknown) appendLine("| $key | $count |")
        }
    }

    /** Debits of [kind], plus its credits with no pair, so each movement counts once. */
    private fun movedOnce(rows: List<LedgerEntry>, kind: Kind): Long =
        rows.filter { it.kind == kind && (it.direction == Direction.DEBIT || it.linkedId == null) }.sumOf { it.amountPaise }

    /**
     * Pairs of rows that would be duplicates by account, time and payee if only one of them did
     * not carry a reference. [findDuplicate] keeps them apart on purpose; the count shows whether
     * that rule needs a second look.
     */
    private fun nearMisses(entries: List<LedgerEntry>): Int {
        val rows = entries.filter { !it.excluded && !it.derived }
        var count = 0
        for (i in rows.indices) {
            val b = rows[i]
            var j = i - 1
            while (j >= 0 && Duration.between(rows[j].receivedAt, b.receivedAt) <= NEAR_MISS_WINDOW) {
                val a = rows[j]
                val oneReference = (a.reference == null) != (b.reference == null)
                val sameAccount = a.accountId != null && a.accountId == b.accountId
                if (oneReference && sameAccount && a.bank == b.bank && a.direction == b.direction &&
                    a.amountPaise == b.amountPaise && a.date == b.date
                ) {
                    count++
                }
                j--
            }
        }
        return count
    }

    private fun label(outcome: SmsOutcome): String = when (outcome) {
        is SmsOutcome.Recognised -> when (outcome.message) {
            is BankMessage.Transaction -> "transactions"
            is BankMessage.CardBill -> "card bills"
            is BankMessage.Notice -> "notices"
            is BankMessage.Declined -> "declined"
        }
        SmsOutcome.Otp -> "OTPs"
        SmsOutcome.NotFinancial -> "not financial"
        is SmsOutcome.Promotion -> "promotions"
        is SmsOutcome.Unknown -> "unknown"
    }

    private fun matchName(match: AccountMatch): String = when (match) {
        is AccountMatch.Found -> MATCH_NAMES[0]
        is AccountMatch.FoundUnsure -> MATCH_NAMES[1]
        is AccountMatch.Ambiguous -> MATCH_NAMES[2]
        AccountMatch.NotFound -> MATCH_NAMES[3]
    }

    private fun typeName(type: AccountType): String = type.name.lowercase().replace('_', ' ')

    private fun cardName(card: Account): String = "${card.bank?.displayName} ${mask(card.digits)}"

    /** Digits with all but the last 2 replaced by X: "123456" becomes "XXXX56". */
    private fun mask(digits: String?): String =
        if (digits == null) "-" else "X".repeat((digits.length - 2).coerceAtLeast(0)) + digits.takeLast(2)

    private companion object {
        const val NORMAL_REPORT = "reports/ledger-summary.md"
        const val ANDROID_REPORT = "reports/ledger-summary-android.md"

        /** The fewest transactions a set of last digits needs to be taken as one of your accounts. */
        const val MIN_TRANSACTIONS = 5

        val NEAR_MISS_WINDOW: Duration = Duration.ofMinutes(10)

        /** How many of the merchant keys no categoriser layer knew the report lists. */
        const val UNKNOWN_KEYS_LISTED = 30

        /** The rows of the categorisation table, in order. */
        val CATEGORY_GROUPS = listOf(
            "Dictionary", "Fuzzy, decided (0.92 or more)", "Fuzzy, suggested for review (0.80 to 0.92)",
            "Person (People, for review)", "None, with a merchant key", "None, UPI ID only", "None, no payee in the SMS",
            "Any other layer",
        )

        val OUTCOME_LABELS = listOf(
            "transactions", "card bills", "notices", "declined", "OTPs", "not financial", "promotions", "unknown",
        )

        val MATCH_NAMES = listOf("Found", "Found, unsure", "Ambiguous", "Not found")
    }
}
