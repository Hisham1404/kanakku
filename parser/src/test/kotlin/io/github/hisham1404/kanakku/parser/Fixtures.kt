package io.github.hisham1404.kanakku.parser

import io.github.hisham1404.kanakku.parser.templates.TemplateSets
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

/*
 * The fixture files in src/test/resources/fixtures. There is one file per template set,
 * named after its id (icici-card.json), plus common.json for messages from other senders.
 *
 * Every message in them is made up, in the shape of a real one (CLAUDE.md rule 8). Each
 * case lists everything the parser must read; a field left out must come back empty.
 */

/** One fixture file. */
@Serializable
data class FixtureFile(
    /** Must be true: fixtures are invented or redacted, never real messages. */
    val synthetic: Boolean,
    val note: String = "",
    val cases: List<FixtureCase>,
)

/** One made-up SMS and what the parser must decide about it. */
@Serializable
data class FixtureCase(
    val name: String,
    val sender: String,
    val body: String,
    /** When the phone received it, with its UTC offset. It matters only when the SMS has no date. */
    val receivedAt: String = "2026-11-21T12:00:00+05:30",
    val expect: Expectation,
)

@Serializable
enum class Outcome {
    @SerialName("recognised") RECOGNISED,
    @SerialName("otp") OTP,
    @SerialName("notFinancial") NOT_FINANCIAL,
    @SerialName("promotion") PROMOTION,
    @SerialName("unknown") UNKNOWN,
}

@Serializable
data class Expectation(
    val outcome: Outcome,
    /** For promotion and unknown: the bank, or null for a sender that is not one of ours. */
    val bank: Bank? = null,
    /** For recognised: the template set, when it is not the one the file is named after. */
    val templateSet: String? = null,
    /** For recognised: the template that must match. */
    val template: String? = null,
    /** For recognised: exactly one of these four. */
    val transaction: ExpectedTransaction? = null,
    val notice: ExpectedNotice? = null,
    val cardBill: ExpectedCardBill? = null,
    val declined: ExpectedDeclined? = null,
) {
    fun message(): BankMessage {
        val given = listOfNotNull(transaction, notice, cardBill, declined)
        require(given.size == 1) { "A recognised fixture needs exactly one of transaction, notice, cardBill or declined" }
        return when {
            transaction != null -> BankMessage.Transaction(transaction.toParsed())
            notice != null -> BankMessage.Notice(notice.type, notice.accountDigits, notice.amountPaise)
            cardBill != null -> BankMessage.CardBill(
                cardBill.accountDigits, cardBill.totalDuePaise, cardBill.minimumDuePaise, cardBill.dueDate?.let(LocalDate::parse),
            )
            else -> BankMessage.Declined(declined!!.instrument, declined.accountDigits, declined.amountPaise, declined.reason)
        }
    }
}

/** Every field of [ParsedTransaction]. Dates are written as 2026-11-21 and times as 14:05. */
@Serializable
data class ExpectedTransaction(
    val instrument: Instrument,
    val accountDigits: String? = null,
    val amountPaise: Long,
    val direction: Direction,
    val channel: Channel,
    val counterparty: String? = null,
    val vpa: String? = null,
    val reference: String? = null,
    val date: String,
    val dateSource: DateSource = DateSource.SMS_TEXT,
    val time: String? = null,
    val balancePaise: Long? = null,
    val availableLimitPaise: Long? = null,
    val foreignCurrency: String? = null,
    val foreignMinorUnits: Long? = null,
    val hints: Set<TxnHint> = emptySet(),
) {
    fun toParsed() = ParsedTransaction(
        instrument = instrument,
        accountDigits = accountDigits,
        amountPaise = amountPaise,
        direction = direction,
        channel = channel,
        counterparty = counterparty,
        vpa = vpa,
        reference = reference,
        date = LocalDate.parse(date),
        dateSource = dateSource,
        time = time?.let(LocalTime::parse),
        balancePaise = balancePaise,
        availableLimitPaise = availableLimitPaise,
        foreign = foreignCurrency?.let { ForeignAmount(it, requireNotNull(foreignMinorUnits) { "foreignMinorUnits missing" }) },
        hints = hints,
    )
}

@Serializable
data class ExpectedNotice(val type: NoticeType, val accountDigits: String? = null, val amountPaise: Long? = null)

@Serializable
data class ExpectedCardBill(
    val accountDigits: String? = null,
    val totalDuePaise: Long? = null,
    val minimumDuePaise: Long? = null,
    val dueDate: String? = null,
)

@Serializable
data class ExpectedDeclined(
    val instrument: Instrument,
    val accountDigits: String? = null,
    val amountPaise: Long? = null,
    val reason: String? = null,
)

/** Loads the fixture files from the test classpath. */
object Fixtures {
    /** Unknown keys are errors, so a typo in a fixture cannot silently skip a check. */
    private val json = Json { ignoreUnknownKeys = false }

    /** The allowed file names: one per template set, plus "common". */
    val expectedNames: List<String> = TemplateSets.all.map { it.id } + "common"

    /** Every fixture file that exists, with its name, in template-set order. */
    val files: List<Pair<String, FixtureFile>> by lazy {
        expectedNames.mapNotNull { name ->
            val text = Fixtures::class.java.getResource("/fixtures/$name.json")?.readText() ?: return@mapNotNull null
            name to json.decodeFromString(FixtureFile.serializer(), text)
        }
    }

    /** The names of all files in the fixtures folder, to catch a misnamed file that would never run. */
    fun namesOnDisk(): List<String> {
        val folder = File(requireNotNull(Fixtures::class.java.getResource("/fixtures")) { "No fixtures folder" }.toURI())
        return folder.listFiles().orEmpty().map { it.name }
    }
}
