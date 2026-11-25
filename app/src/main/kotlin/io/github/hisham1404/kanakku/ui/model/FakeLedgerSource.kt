package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.Category
import io.github.hisham1404.kanakku.parser.categories.CategoryDecision
import io.github.hisham1404.kanakku.parser.categories.CategoryLayer
import io.github.hisham1404.kanakku.parser.categories.cleanMerchant
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.ByHand
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.LedgerEntry
import io.github.hisham1404.kanakku.parser.ledger.LedgerRow
import io.github.hisham1404.kanakku.parser.ledger.accountType
import io.github.hisham1404.kanakku.parser.ledger.reviewReasons
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

// Invented example data from the design's data sheet, so the screens can be built and tried
// before the database exists. Never put real messages, names or account digits here
// (CLAUDE.md rule 8). The UPI ID ends in @okexample, which no real bank uses.

/**
 * An in-memory [LedgerSource] holding the design's sample November 2026. Your changes (a review,
 * a cash spend, an unknown message dealt with) live until the app's process ends; then it
 * starts again from the sample. Previews and tests pair it with [SampleClock], so "today" is the
 * data's today.
 *
 * Each sample transaction is a ledger row as the parser's pipeline keeps it ([SampleRow]), so what
 * counts, what the lists show and what waits for review come from the parser's own rules, as they
 * will with the database. Changes are made the pipeline's way too: what you set by hand stays on
 * the row, and an answer files the payee's other rows through your earlier choice.
 *
 * @param clock what "today" is, for the day an answer is remembered on.
 * @param countCashWithdrawals the setting "Count cash withdrawals as spending" (decision 20).
 */
class FakeLedgerSource(
    private val clock: Clock = SampleClock,
    private val countCashWithdrawals: Boolean = true,
) : LedgerSource {

    // A MutableStateFlow holds one current value and sends each new one to whoever collects it,
    // like a BehaviorSubject in RxJS. The changes below swap in a new list; they never edit the
    // old one, so every screen sees whole, consistent lists.
    private val rows = MutableStateFlow(SampleRows)
    private val unknownList = MutableStateFlow(SampleUnknownMessages)

    // `map` makes a new stream from each list, like Array.map on every value an Observable sends.
    override val transactions: Flow<List<LedgerTransaction>> =
        rows.map { all -> all.toTransactions(countCashWithdrawals) }

    override val categories: Flow<List<Category>> = flowOf(Categories.DEFAULT)

    override val months: Flow<List<YearMonth>> = transactions.map { all ->
        // October has no sample transactions, only its running total from the data sheet, which
        // is data all the same.
        (all.filter { it.counting.showsInLists }.map { it.month } + October2026)
            .distinct()
            .sortedDescending()
    }

    private val cardList = MutableStateFlow(SampleCards)
    override val cards: Flow<List<CardAccount>> = cardList.asStateFlow()
    override val bankAccounts: Flow<List<BankAccount>> = flowOf(SampleBankAccounts)
    override val unknownMessages: Flow<List<UnknownMessage>> = unknownList.asStateFlow()

    override val unknownMessageCount: Flow<Int> =
        unknownList.map { messages -> messages.count { !it.kept } }

    override fun cumulativeSpend(month: YearMonth): Flow<List<Long>> =
        // October has no sample transactions, only its running total from the data sheet.
        if (month == October2026) {
            flowOf(SampleOctoberCumulative)
        } else {
            transactions.map { all ->
                val lastDay = all
                    .filter { it.month == month }
                    .maxOfOrNull { it.dateTime.dayOfMonth } ?: 0
                cumulativeSpend(all, month, lastDay)
            }
        }

    override suspend fun confirmCategory(ids: List<Long>, categoryKey: String, always: Boolean) {
        val today = LocalDate.now(clock)
        // `update` builds the new list from the current one, safely even if two changes race.
        rows.update { all ->
            // The payees you answered for. A row that names no payee is a question of its own.
            val payees = all.filter { it.id in ids }.mapNotNull { it.payee }.toSet()
            all.map { sample ->
                when {
                    sample.id in ids -> sample.chosenByYou(categoryKey)
                    // The categoriser learns the answer, so the rebuild files the payee's other
                    // rows through your earlier choice, unless you set their category yourself.
                    // The fake keeps no memory to disagree with, so [always] changes nothing more.
                    sample.payee in payees && sample.row.byHand.categoryKey == null ->
                        sample.learned(categoryKey, today)
                    else -> sample
                }
            }
        }
    }

    override suspend fun setCountedInSpend(transactionId: Long, counted: Boolean) {
        rows.update { all ->
            all.map { sample ->
                if (sample.id == transactionId) {
                    sample.withRow(sample.row.copy(byHand = sample.row.byHand.copy(counted = counted)))
                } else {
                    sample
                }
            }
        }
    }

    override suspend fun addCashSpend(amountPaise: Long, categoryKey: String, at: LocalDateTime): Long {
        require(amountPaise > 0) { "A cash spend needs an amount above zero" }
        var newId = 0L
        rows.update { all ->
            newId = (all.maxOfOrNull { it.id } ?: 0L) + 1
            // Newest first. The sort keeps equal times in order, so the new one leads them.
            (listOf(cashSpend(newId, amountPaise, categoryKey, at)) + all).sortedByDescending { it.dateTime }
        }
        return newId
    }

    override suspend fun markNotMoney(messageId: Long) {
        unknownList.update { messages -> messages.filterNot { it.id == messageId } }
    }

    /** Marks the card's last bill paid today, as the database does, or due again (Undo). */
    override suspend fun setLastBillPaid(cardId: Long, paid: Boolean) {
        val today = LocalDate.now(clock)
        cardList.update { cards ->
            cards.map { card ->
                val bill = card.lastBill
                when {
                    card.id != cardId -> card
                    paid && bill is LastBill.Due -> card.copy(lastBill = LastBill.Paid(bill.amountPaise, today), owedPaise = card.unbilledPaise)
                    !paid && bill is LastBill.Paid -> card.copy(lastBill = LastBill.Due(bill.amountPaise, null), owedPaise = card.unbilledPaise + bill.amountPaise)
                    else -> card
                }
            }
        }
    }

    override suspend fun keepMessage(messageId: Long) {
        unknownList.update { messages ->
            messages.map { if (it.id == messageId) it.copy(kept = true) else it }
        }
    }

    // A companion object holds what belongs to the class itself, like static members in Java.
    companion object {
        /**
         * The sample data's "now": Monday 23 November 2026, 1:30 pm in India. For previews and
         * tests only: the app runs on the system clock (decision 25).
         */
        val SampleClock: Clock = Clock.fixed(
            LocalDateTime.of(2026, 11, 23, 13, 30).atZone(ZoneId.of("Asia/Kolkata")).toInstant(),
            ZoneId.of("Asia/Kolkata"),
        )
    }
}

/**
 * One sample transaction: the ledger row the parser's rules read, with what the screens show
 * beside it that the row does not hold: its title, the account's short label, how the money moved
 * as Review names it, the account on the other side, an amount in another currency and the SMS.
 */
internal data class SampleRow(
    val row: LedgerRow,
    val title: String,
    val accountLabel: String,
    val channel: PaymentChannel? = null,
    val linkedAccountLabel: String? = null,
    val foreign: ForeignMoney? = null,
    val sms: OriginalSms? = null,
) {
    val id: Long get() = row.entry.id

    val dateTime: LocalDateTime get() = rowDateTime(row.entry)

    /** The payee its category question is about (decision 18), or null when it names none. */
    val payee: String? get() = payeeKey(row.entry.counterparty, row.entry.vpa, row.entry.channel)
}

/** The rows as the screens read them, each counted by the parser's rules. */
private fun List<SampleRow>.toTransactions(countCashWithdrawals: Boolean): List<LedgerTransaction> =
    map { sample ->
        val linked = sample.row.entry.linkedId?.let { id -> firstOrNull { it.id == id }?.row }
        sample.toTransaction(linked, countCashWithdrawals)
    }

private fun SampleRow.toTransaction(linked: LedgerRow?, countCashWithdrawals: Boolean): LedgerTransaction {
    val entry = row.entry
    val decided = row.category
    return LedgerTransaction(
        id = entry.id,
        dateTime = dateTime,
        title = title,
        kind = entry.kind,
        // `?.let` runs only when there is a value, like optional chaining: no category, no lookup.
        category = decided?.categoryKey?.let { Categories.byKey(it) },
        amountPaise = if (TxnHint.INR_AMOUNT_MISSING in entry.hints) null else entry.amountPaise,
        accountLabel = accountLabel,
        counting = counting(row, linked, countCashWithdrawals),
        kindReason = row.kindReason,
        reason = decided?.let { categoryReason(it.layer, it.score, it.reason) },
        review = row.review,
        payeeKey = payee,
        foreign = foreign,
        accountName = FullAccountNames[accountLabel] ?: accountLabel,
        channel = channel,
        sms = sms,
        linkedAccountLabel = linkedAccountLabel,
    )
}

/** [this] with [changed], and why it waits for review worked out again, as the pipeline does. */
private fun SampleRow.withRow(changed: LedgerRow): SampleRow =
    copy(row = changed.copy(review = reviewReasons(changed)))

/**
 * [this] with the category [key] you chose, set by hand (MANUAL). A kind that gets no category
 * keeps none, as in the pipeline.
 */
private fun SampleRow.chosenByYou(key: String): SampleRow {
    val decided = row.category?.let {
        CategoryDecision(key, CategoryLayer.MANUAL, 1.0, "You chose this category", needsReview = false, merchant = it.merchant)
    }
    return withRow(row.copy(byHand = row.byHand.copy(categoryKey = key), category = decided))
}

/** [this] filed under [key] by the label you gave its payee on [today] (CORRECTION), as a rebuild does. */
private fun SampleRow.learned(key: String, today: LocalDate): SampleRow {
    val decided = row.category ?: return this
    // The categoriser looks a payee up by its UPI ID first, then by its merchant key.
    val what = if (decided.merchant.upiId != null) "UPI ID" else "merchant"
    val reason = "You labelled this $what before, on ${today.format(LABEL_DAY_FORMAT)}"
    return withRow(
        row.copy(category = CategoryDecision(key, CategoryLayer.CORRECTION, 0.98, reason, needsReview = false, merchant = decided.merchant)),
    )
}

/** A cash spend you typed in, as the pipeline makes one: no SMS, kind SPEND, your category (decision 20). */
private fun cashSpend(id: Long, amountPaise: Long, categoryKey: String, at: LocalDateTime): SampleRow {
    val entry = LedgerEntry(
        id = id,
        rawSmsId = null,
        bank = null,
        accountId = null,
        accountType = AccountType.CASH,
        accountDigits = null,
        amountPaise = amountPaise,
        direction = Direction.DEBIT,
        kind = Kind.SPEND,
        date = at.toLocalDate(),
        receivedAt = at.atZone(IST).toInstant(),
    )
    val decided = CategoryDecision(
        categoryKey, CategoryLayer.MANUAL, 1.0, "You chose this category",
        needsReview = false, merchant = cleanMerchant(null, null),
    )
    val row = LedgerRow(entry, "You entered this cash spend", kindSure = true, category = decided, byHand = ByHand(categoryKey = categoryKey))
    return SampleRow(row.copy(review = reviewReasons(row)), CASH_SPEND_TITLE, CASH_ACCOUNT)
}

/**
 * What a cash spend you add is called in the sample's lists: "Cash spend", "Food and dining, Cash".
 * Sample data for previews and tests only: the app takes these words from strings.xml
 * (ManualRowLabels in data/LedgerView.kt).
 */
internal const val CASH_SPEND_TITLE = "Cash spend"

/** The account a sample cash spend comes from: the cash you withdrew. Previews and tests only. */
internal const val CASH_ACCOUNT = "Cash"

private val October2026 = YearMonth.of(2026, 10)

/** November 2026 at [day], [hour]:[minute]. */
private fun nov(day: Int, hour: Int, minute: Int): LocalDateTime =
    LocalDateTime.of(2026, 11, day, hour, minute)

/** Whole rupees to paise, so the list below stays readable: rupees(1_385, 50) is ₹1,385.50. */
private fun rupees(whole: Long, paise: Long = 0): Long = whole * 100 + paise

internal const val IciciSavings = "ICICI ••7302"
internal const val IciciCard = "ICICI card ••5518"
internal const val SbiSavings = "SBI ••2649"
internal const val SliceCard = "slice card ••6064"
internal const val EdgeCard = "Edge+ card ••9142"

/** Each account's full name, from its short label (design kit section 9). */
private val FullAccountNames: Map<String, String> = mapOf(
    IciciSavings to "ICICI Bank Savings ••7302",
    IciciCard to "ICICI Bank Credit Card ••5518",
    SbiSavings to "SBI Savings ••2649",
    SliceCard to SliceCard,
    EdgeCard to EdgeCard,
)

/** Each sample account's id (as FakeInboxReader finds them), the bank that sends its SMS, and what it is. */
private class SampleAccount(val id: Long, val bank: Bank, val instrument: Instrument)

private val SampleAccounts: Map<String, SampleAccount> = mapOf(
    IciciSavings to SampleAccount(1, Bank.ICICI, Instrument.BANK_ACCOUNT),
    SbiSavings to SampleAccount(2, Bank.SBI, Instrument.BANK_ACCOUNT),
    IciciCard to SampleAccount(4, Bank.ICICI, Instrument.CREDIT_CARD),
    SliceCard to SampleAccount(5, Bank.SLICE, Instrument.CREDIT_CARD),
    EdgeCard to SampleAccount(6, Bank.JUPITER_EDGE, Instrument.CREDIT_CARD),
)

/**
 * What the categoriser decided for a sample row, as the transactions table stores it; [sample]
 * adds the cleaned payee. The reasons use the categoriser's own words, which [categoryReason]
 * reads back. The rules' words and the days are invented.
 */
private class Decided(
    val key: String?,
    val layer: CategoryLayer,
    val score: Double,
    val reason: String,
    val needsReview: Boolean = false,
)

/** The merchant list knows the shop as [name] (DICTIONARY). */
private fun merchantList(key: String, name: String) = Decided(key, CategoryLayer.DICTIONARY, 0.90, "Dictionary: $name")

/** You labelled the merchant on [day] (CORRECTION). */
private fun labelledBefore(key: String, day: LocalDate) =
    Decided(key, CategoryLayer.CORRECTION, 0.98, "You labelled this merchant before, on ${day.format(LABEL_DAY_FORMAT)}")

/** One of your rules, in [words] (USER_RULE). */
private fun yourRule(key: String, words: String) = Decided(key, CategoryLayer.USER_RULE, 1.0, "Your rule: $words")

/** [percent]% like [name], which you labelled: not sure enough, so it waits in Review (FUZZY). */
private fun similarTo(key: String, name: String, percent: Int) = Decided(
    key, CategoryLayer.FUZZY, percent / 100.0, "Similar to $name ($percent%), which you labelled before",
    needsReview = true,
)

/** The kind fixes the category, for the reason in [words] (KIND). */
private fun byKind(key: String, words: String) = Decided(key, CategoryLayer.KIND, 1.0, words)

/** A payment to a person, under People until you choose (PERSON_DEFAULT). */
private val PersonDefault = Decided(Categories.PEOPLE, CategoryLayer.PERSON_DEFAULT, 0.50, "Payment to a person", needsReview = true)

/** No layer knew the payee (NONE). */
private val UnknownPayee = Decided(null, CategoryLayer.NONE, 0.0, "No rule, past label or known merchant matches this payee", needsReview = true)

/** How the screens' payment channel reads as the parser's. */
private val PaymentChannel.parserChannel: Channel
    get() = when (this) {
        PaymentChannel.Upi -> Channel.UPI
        PaymentChannel.UpiAutopay -> Channel.AUTOPAY
        PaymentChannel.Imps -> Channel.IMPS
        PaymentChannel.Neft -> Channel.NEFT
        PaymentChannel.Atm -> Channel.ATM
    }

/** Which way the sample's money went: in for income and refunds, out for the rest. */
private fun directionOf(kind: Kind): Direction = when (kind) {
    Kind.INCOME, Kind.REFUND -> Direction.CREDIT
    Kind.SPEND, Kind.FEE, Kind.CASH_WITHDRAWAL, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT -> Direction.DEBIT
}

/**
 * One sample row: [title], [amountPaise] of [kind] on [account] at [at], read from its SMS.
 *
 * @param decided what the categoriser decided, or null for a kind that gets no category.
 * @param kindReason why it has its kind, in the parser's words.
 * @param counterparty the payee as the SMS wrote it: by default the title in capitals.
 * @param foreign the amount, when the SMS gave it only in another currency: [amountPaise] is then 0.
 */
private fun sample(
    id: Long,
    at: LocalDateTime,
    title: String,
    kind: Kind,
    amountPaise: Long,
    account: String,
    decided: Decided?,
    kindReason: String = "Money spent",
    channel: PaymentChannel? = null,
    counterparty: String? = title.uppercase(),
    vpa: String? = null,
    linkedAccount: String? = null,
    foreign: ForeignMoney? = null,
): SampleRow {
    val issuer = SampleAccounts.getValue(account)
    // Card spends name no channel in the data sheet: they moved by card.
    val paidBy = channel?.parserChannel ?: if (issuer.instrument == Instrument.CREDIT_CARD) Channel.CARD else Channel.OTHER
    val entry = LedgerEntry(
        id = id,
        rawSmsId = id,
        bank = issuer.bank,
        accountId = issuer.id,
        accountType = issuer.instrument.accountType,
        accountDigits = account.takeLast(4),
        amountPaise = amountPaise,
        direction = directionOf(kind),
        kind = kind,
        date = at.toLocalDate(),
        receivedAt = at.atZone(IST).toInstant(),
        channel = paidBy,
        counterparty = counterparty,
        vpa = vpa,
        hints = if (foreign != null) setOf(TxnHint.FOREIGN_CURRENCY, TxnHint.INR_AMOUNT_MISSING) else emptySet(),
        instrument = issuer.instrument,
    )
    val merchant = cleanMerchant(counterparty, vpa, paidBy)
    val category = decided?.let { CategoryDecision(it.key, it.layer, it.score, it.reason, it.needsReview, merchant) }
    val row = LedgerRow(entry, kindReason, kindSure = true, category = category)
    return SampleRow(row.copy(review = reviewReasons(row)), title, account, channel, linkedAccount, foreign)
}

// Top-level values are set up in the order they are written, so everything above comes first.
/** The data sheet's November, newest first, before each row gets its SMS. */
private val SampleRowsWithoutSms: List<SampleRow> = listOf(
    // Today, Monday 23 November
    sample(
        1, nov(23, 13, 2), "nimbus.pay@okexample", Kind.SPEND, rupees(1_150), IciciSavings, UnknownPayee,
        channel = PaymentChannel.Upi, counterparty = null, vpa = "nimbus.pay@okexample",
    ),
    sample(
        2, nov(23, 9, 40), "SMS alert charges", Kind.FEE, rupees(17, 70), SbiSavings,
        byKind(Categories.FEES, "Bank fees always go to Fees and charges"), kindReason = "A bank charge or fee",
    ),
    sample(
        3, nov(23, 9, 14), "Hilltop Stores", Kind.SPEND, rupees(740), IciciSavings,
        similarTo(Categories.GROCERIES, "HILLTOP MART", 86), channel = PaymentChannel.Upi,
    ),
    sample(
        4, nov(23, 8, 47), "Rapido", Kind.SPEND, rupees(164), IciciSavings,
        merchantList(Categories.TRANSPORT, "Rapido"), channel = PaymentChannel.Upi,
    ),
    // Yesterday, Sunday 22 November
    sample(5, nov(22, 21, 35), "PVR INOX", Kind.SPEND, rupees(840), IciciCard, merchantList(Categories.ENTERTAINMENT, "PVR INOX")),
    sample(6, nov(22, 18, 5), "DMart", Kind.SPEND, rupees(3_412, 40), SliceCard, merchantList(Categories.GROCERIES, "DMart")),
    // Saturday 21 November: you labelled Riverside Cafe last month.
    sample(
        7, nov(21, 20, 42), "Riverside Cafe", Kind.SPEND, rupees(1_385, 50), IciciCard,
        labelledBefore(Categories.FOOD, LocalDate.of(2026, 10, 17)),
    ),
    sample(
        8, nov(21, 9, 20), "Ola", Kind.SPEND, rupees(318), IciciSavings,
        merchantList(Categories.TRANSPORT, "Ola"), channel = PaymentChannel.Upi,
    ),
    // Friday 20 November
    sample(
        9, nov(20, 21, 10), "Tanvi Naidu", Kind.SPEND, rupees(600), IciciSavings, PersonDefault,
        channel = PaymentChannel.Upi,
    ),
    sample(
        10, nov(20, 8, 55), "Blinkit", Kind.SPEND, rupees(956), IciciSavings,
        merchantList(Categories.GROCERIES, "Blinkit"), channel = PaymentChannel.Upi,
    ),
    // Thursday 19 November
    sample(
        11, nov(19, 9, 30), "Zerodha", Kind.INVESTMENT, rupees(10_000), IciciSavings, null,
        kindReason = "Paid to Zerodha, which is on the investment list",
    ),
    // Wednesday 18 November
    sample(
        12, nov(18, 19, 0), "ICICI card bill", Kind.CARD_PAYMENT, rupees(21_540), IciciSavings, null,
        kindReason = "A credit card bill paid, the bank's side linked with the card's side", linkedAccount = IciciCard,
    ),
    sample(
        13, nov(18, 12, 2), "Myntra refund", Kind.REFUND, rupees(1_299), SliceCard,
        merchantList(Categories.SHOPPING, "Myntra"), kindReason = "A refund", counterparty = "MYNTRA",
    ),
    // Tuesday 17 November
    sample(14, nov(17, 10, 10), "Practo", Kind.SPEND, rupees(500), IciciCard, merchantList(Categories.HEALTH, "Practo")),
    // Monday 16 November
    sample(
        15, nov(16, 17, 25), "Chaayos", Kind.SPEND, rupees(388), IciciSavings,
        merchantList(Categories.FOOD, "Chaayos"), channel = PaymentChannel.Upi,
    ),
    // Sunday 15 November
    sample(
        16, nov(15, 10, 48), "To SBI ••2649", Kind.SELF_TRANSFER, rupees(25_000), IciciSavings, null,
        kindReason = "Moved to your account ending 2649", channel = PaymentChannel.Imps, counterparty = null,
        linkedAccount = SbiSavings,
    ),
    sample(
        17, nov(15, 10, 31), "Starline Advisory", Kind.INCOME, rupees(1_85_000), IciciSavings, null,
        kindReason = "Money received", channel = PaymentChannel.Neft,
    ),
    // Saturday 14 November
    sample(
        18, nov(14, 11, 0), "Urban Company", Kind.SPEND, rupees(1_499), IciciSavings,
        merchantList(Categories.PERSONAL_CARE, "Urban Company"), channel = PaymentChannel.Upi,
    ),
    // Friday 13 November: the SMS gave only US dollars, so it counts nowhere yet.
    sample(
        19, nov(13, 23, 10), "Figma", Kind.SPEND, 0, EdgeCard, merchantList(Categories.SUBSCRIPTIONS, "Figma"),
        foreign = ForeignMoney("USD", 1_500),
    ),
    // Thursday 12 November
    sample(
        20, nov(12, 18, 40), "Rapido", Kind.SPEND, rupees(212), IciciSavings,
        merchantList(Categories.TRANSPORT, "Rapido"), channel = PaymentChannel.Upi,
    ),
    // Wednesday 11 November
    sample(
        21, nov(11, 7, 0), "YouTube Premium", Kind.SPEND, rupees(149), IciciCard,
        merchantList(Categories.SUBSCRIPTIONS, "YouTube Premium"),
    ),
    // Tuesday 10 November
    sample(
        22, nov(10, 20, 15), "Apollo Pharmacy", Kind.SPEND, rupees(842), IciciSavings,
        merchantList(Categories.HEALTH, "Apollo Pharmacy"), channel = PaymentChannel.Upi,
    ),
    // Monday 9 November
    sample(
        23, nov(9, 12, 5), "ATM withdrawal", Kind.CASH_WITHDRAWAL, rupees(3_000), SbiSavings,
        byKind(Categories.CASH, "ATM withdrawals always go to Cash"), kindReason = "Cash withdrawn at an ATM",
        channel = PaymentChannel.Atm, counterparty = null,
    ),
    // Sunday 8 November
    sample(24, nov(8, 13, 30), "Myntra", Kind.SPEND, rupees(2_799), SliceCard, merchantList(Categories.SHOPPING, "Myntra")),
    // Saturday 7 November
    sample(
        25, nov(7, 19, 12), "BigBasket", Kind.SPEND, rupees(2_346), IciciSavings,
        merchantList(Categories.GROCERIES, "BigBasket"), channel = PaymentChannel.Upi,
    ),
    // Friday 6 November
    sample(26, nov(6, 16, 45), "Starbucks", Kind.SPEND, rupees(565), IciciCard, merchantList(Categories.FOOD, "Starbucks")),
    // Thursday 5 November: you labelled Asianet Broadband last month.
    sample(
        27, nov(5, 10, 0), "Asianet Broadband", Kind.SPEND, rupees(1_179), IciciSavings,
        labelledBefore(Categories.BILLS, LocalDate.of(2026, 10, 5)), channel = PaymentChannel.UpiAutopay,
    ),
    // Wednesday 4 November
    sample(28, nov(4, 18, 20), "Shell", Kind.SPEND, rupees(2_000), IciciCard, merchantList(Categories.FUEL, "Shell")),
    // Tuesday 3 November
    sample(
        29, nov(3, 9, 5), "Rapido", Kind.SPEND, rupees(146), IciciSavings,
        merchantList(Categories.TRANSPORT, "Rapido"), channel = PaymentChannel.Upi,
    ),
    // Monday 2 November
    sample(
        30, nov(2, 11, 42), "Blinkit", Kind.SPEND, rupees(1_284), IciciSavings,
        merchantList(Categories.GROCERIES, "Blinkit"), channel = PaymentChannel.Upi,
    ),
    // Sunday 1 November
    sample(31, nov(1, 21, 30), "Netflix", Kind.SPEND, rupees(649), IciciCard, merchantList(Categories.SUBSCRIPTIONS, "Netflix")),
    sample(
        32, nov(1, 8, 10), "Meera Nair", Kind.SPEND, rupees(18_000), IciciSavings,
        yourRule(Categories.RENT, "UPI to Meera Nair is rent"), channel = PaymentChannel.Upi,
    ),
)

/** The data sheet's November, newest first, each row with the SMS it was read from. */
private val SampleRows: List<SampleRow> = SampleRowsWithoutSms.map { withoutSms ->
    withoutSms.copy(sms = sampleSms(withoutSms.toTransaction(linked = null, countCashWithdrawals = true)))
}

/** The data sheet's November as the screens read it, newest first, for previews and tests. */
internal val SampleTransactions: List<LedgerTransaction> = SampleRows.toTransactions(countCashWithdrawals = true)

/** The data sheet's three cards. */
internal val SampleCards: List<CardAccount> = listOf(
    CardAccount(
        id = 1,
        shortLabel = IciciCard,
        fullName = "ICICI Bank Credit Card ••5518",
        owedPaise = rupees(5_439, 50),
        lastBill = LastBill.Paid(amountPaise = rupees(21_540), paidOn = LocalDate.of(2026, 11, 18)),
        unbilledPaise = rupees(5_439, 50),
        nextStatementOn = LocalDate.of(2026, 12, 3),
    ),
    CardAccount(
        id = 2,
        shortLabel = SliceCard,
        fullName = SliceCard,
        owedPaise = rupees(9_222, 40),
        lastBill = LastBill.Due(amountPaise = rupees(4_310), dueOn = LocalDate.of(2026, 11, 21)),
        unbilledPaise = rupees(4_912, 40),
        nextStatementOn = LocalDate.of(2026, 12, 5),
    ),
    CardAccount(
        id = 3,
        shortLabel = EdgeCard,
        fullName = EdgeCard,
        owedPaise = 0,
        lastBill = LastBill.Awaiting,
        unbilledPaise = 0,
        nextStatementOn = LocalDate.of(2026, 11, 28),
        unbilledForeign = ForeignMoney("USD", 1_500),
    ),
)

/** The data sheet's three bank accounts, with the balance from each bank's latest SMS. */
internal val SampleBankAccounts: List<BankAccount> = listOf(
    BankAccount(
        id = 1,
        fullName = "ICICI Bank Savings ••7302",
        balancePaise = rupees(1_24_560, 40),
        balanceAsOf = nov(23, 9, 14),
    ),
    BankAccount(
        id = 2,
        fullName = "SBI Savings ••2649",
        balancePaise = rupees(38_210),
        balanceAsOf = nov(19, 18, 2),
    ),
    BankAccount(
        id = 3,
        fullName = "slice Savings ••8831",
        balancePaise = rupees(12_005, 75),
        balanceAsOf = nov(22, 20, 40),
    ),
)

/** October 2026's running spend from the data sheet, day 1 to 31, in paise. */
internal val SampleOctoberCumulative: List<Long> = listOf<Long>(
    18000, 18640, 18640, 19950, 22150, 22150, 23130, 25580, 28580, 29000, 29000, 30640,
    31400, 31400, 34290, 34820, 36000, 36000, 40120, 40810, 42260, 42260, 44600, 45460,
    48470, 48470, 49740, 50280, 52480, 53460, 54880,
).map { rupees(it) }
