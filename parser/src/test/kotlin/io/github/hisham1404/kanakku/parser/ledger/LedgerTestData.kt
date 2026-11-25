package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.DateSource
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ParsedTransaction
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.categories.Categoriser
import io.github.hisham1404.kanakku.parser.categories.MerchantDictionary
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

// Invented accounts, digits, names, UPI IDs and references for the ledger tests. None of them is
// real (CLAUDE.md rule 8). The digits are the ones the template examples and fixtures already use.

/** The accounts most ledger tests share. Each has different digits, so no two can be mixed up. */
internal object TestAccounts {
    val ICICI_SAVINGS = Account(1, "ICICI savings", Bank.ICICI, AccountType.BANK_ACCOUNT, "512", listOf("7788"))
    val ICICI_CARD = Account(2, "ICICI card", Bank.ICICI, AccountType.CREDIT_CARD, "4001")
    val SBI_SAVINGS = Account(3, "SBI savings", Bank.SBI, AccountType.BANK_ACCOUNT, "3456")
    val SLICE_SAVINGS = Account(4, "slice savings", Bank.SLICE, AccountType.BANK_ACCOUNT, "3321")
    val SLICE_CARD = Account(5, "slice card", Bank.SLICE, AccountType.CREDIT_CARD, "4417")
    val EDGE_CARD = Account(6, "Edge card", Bank.JUPITER_EDGE, AccountType.CREDIT_CARD, "9876")
    val CASH = Account(7, "Cash", null, AccountType.CASH)

    val ALL = listOf(ICICI_SAVINGS, ICICI_CARD, SBI_SAVINGS, SLICE_SAVINGS, SLICE_CARD, EDGE_CARD, CASH)
}

/** The day most tests happen on. */
internal val TEST_DAY: LocalDate = LocalDate.of(2026, 11, 21)

/**
 * The categoriser with the bundled dictionary and no rules or past labels, as on the app's first
 * run. `by lazy` loads the dictionary once, the first time a test asks for it.
 */
internal val FIRST_RUN_CATEGORISER: Categoriser by lazy { Categoriser(MerchantDictionary.bundled()) }

/** A moment on [day] at [time] ("10:05") in IST. */
internal fun at(time: String, day: LocalDate = TEST_DAY): Instant =
    LocalDateTime.of(day, java.time.LocalTime.parse(time)).atZone(IST).toInstant()

/** A parsed transaction with only the fields a test cares about. The amount defaults to ₹500. */
internal fun txn(
    instrument: Instrument = Instrument.BANK_ACCOUNT,
    direction: Direction = Direction.DEBIT,
    amountPaise: Long = 50_000,
    digits: String? = null,
    channel: Channel = Channel.UPI,
    counterparty: String? = null,
    vpa: String? = null,
    reference: String? = null,
    hints: Set<TxnHint> = emptySet(),
    date: LocalDate = TEST_DAY,
) = ParsedTransaction(
    instrument = instrument,
    accountDigits = digits,
    amountPaise = amountPaise,
    direction = direction,
    channel = channel,
    counterparty = counterparty,
    vpa = vpa,
    reference = reference,
    date = date,
    dateSource = DateSource.SMS_TEXT,
    hints = hints,
)

/** This entry as a pipeline row with nothing set by hand, for the rules that read rows, such as [spendline]. */
internal fun LedgerEntry.asRow(): LedgerRow = LedgerRow(this, kindReason = "", kindSure = true)

/** These entries as pipeline rows with nothing set by hand (see [asRow]). */
internal fun List<LedgerEntry>.asRows(): List<LedgerRow> = map { it.asRow() }

/** A ledger row in [account] with only the fields a test cares about. The amount defaults to ₹500. */
internal fun entry(
    id: Long,
    account: Account?,
    direction: Direction,
    kind: Kind,
    amountPaise: Long = 50_000,
    receivedAt: Instant = at("10:00"),
    date: LocalDate = receivedAt.atZone(IST).toLocalDate(),
    channel: Channel = Channel.UPI,
    reference: String? = null,
    counterparty: String? = null,
    vpa: String? = null,
    hints: Set<TxnHint> = emptySet(),
    linkedId: Long? = null,
    excluded: Boolean = false,
    derived: Boolean = false,
    bank: Bank? = account?.bank,
    accountDigits: String? = account?.digits,
    balancePaise: Long? = null,
    availableLimitPaise: Long? = null,
) = LedgerEntry(
    id = id,
    rawSmsId = 1000 + id,
    bank = bank,
    accountId = account?.id,
    accountType = account?.type,
    accountDigits = accountDigits,
    amountPaise = amountPaise,
    direction = direction,
    kind = kind,
    date = date,
    receivedAt = receivedAt,
    channel = channel,
    reference = reference,
    counterparty = counterparty,
    vpa = vpa,
    hints = hints,
    linkedId = linkedId,
    derived = derived,
    excluded = excluded,
    balancePaise = balancePaise,
    availableLimitPaise = availableLimitPaise,
)
