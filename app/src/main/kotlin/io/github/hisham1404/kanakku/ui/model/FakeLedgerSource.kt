package io.github.hisham1404.kanakku.ui.model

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
 * starts again from the sample. Pair it with [SampleClock], so "today" is the data's today.
 */
class FakeLedgerSource(private val clock: Clock = SampleClock) : LedgerSource {

    // A MutableStateFlow holds one current value and sends each new one to whoever collects it,
    // like a BehaviorSubject in RxJS. The changes below swap in a new list; they never edit the
    // old one, so every screen sees whole, consistent lists.
    private val transactionList = MutableStateFlow(SampleTransactions)
    private val unknownList = MutableStateFlow(SampleUnknownMessages)

    override val transactions: Flow<List<LedgerTransaction>> = transactionList.asStateFlow()
    override val cards: Flow<List<CardAccount>> = flowOf(SampleCards)
    override val bankAccounts: Flow<List<BankAccount>> = flowOf(SampleBankAccounts)
    override val unknownMessages: Flow<List<UnknownMessage>> = unknownList.asStateFlow()

    // `map` makes a new stream from each list, like Array.map on every value an Observable sends.
    override val unknownMessageCount: Flow<Int> =
        unknownList.map { messages -> messages.count { !it.kept } }

    override fun cumulativeSpend(month: YearMonth): Flow<List<Long>> =
        // October has no sample transactions, only its running total from the data sheet.
        if (month == October2026) {
            flowOf(SampleOctoberCumulative)
        } else {
            transactionList.map { all ->
                val lastDay = all
                    .filter { it.month == month }
                    .maxOfOrNull { it.dateTime.dayOfMonth } ?: 0
                cumulativeSpend(all, month, lastDay)
            }
        }

    override suspend fun confirmCategory(transactionId: Long, category: Category, remember: Boolean) {
        // `update` builds the new list from the current one, safely even if two changes race.
        transactionList.update { all ->
            val merchant = all.firstOrNull { it.id == transactionId }?.title ?: return@update all
            all.map { transaction ->
                when {
                    transaction.id == transactionId -> transaction.copy(
                        category = category,
                        needsReview = false,
                        reason = CategoryReason.ChosenByYou,
                    )
                    // Remembering covers later payments too; the database's correction memory
                    // will do that. Here it files the other waiting payments to the same name.
                    remember && transaction.needsReview && transaction.title == merchant ->
                        transaction.copy(
                            category = category,
                            needsReview = false,
                            reason = CategoryReason.YourEarlierChoice(LocalDate.now(clock)),
                        )
                    else -> transaction
                }
            }
        }
    }

    override suspend fun setCountedInSpend(transactionId: Long, counted: Boolean) {
        transactionList.update { all ->
            all.map { if (it.id == transactionId) it.copy(excludedFromSpend = !counted) else it }
        }
    }

    override suspend fun addCashSpend(amountPaise: Long, category: Category, at: LocalDateTime): Long {
        require(amountPaise > 0) { "A cash spend needs an amount above zero" }
        var newId = 0L
        transactionList.update { all ->
            newId = (all.maxOfOrNull { it.id } ?: 0L) + 1
            val cashSpend = LedgerTransaction(
                id = newId,
                dateTime = at,
                title = CASH_SPEND_TITLE,
                category = category,
                kind = TransactionKind.Spend,
                amountPaise = amountPaise,
                accountLabel = CASH_ACCOUNT,
                reason = CategoryReason.ChosenByYou,
            )
            // Newest first. The sort keeps equal times in order, so the new one leads them.
            (listOf(cashSpend) + all).sortedByDescending { it.dateTime }
        }
        return newId
    }

    override suspend fun markNotMoney(messageId: Long) {
        unknownList.update { messages -> messages.filterNot { it.id == messageId } }
    }

    override suspend fun keepMessage(messageId: Long) {
        unknownList.update { messages ->
            messages.map { if (it.id == messageId) it.copy(kept = true) else it }
        }
    }

    // A companion object holds what belongs to the class itself, like static members in Java.
    companion object {
        /** The sample data's "now": Monday 23 November 2026, 1:30 pm in India. */
        val SampleClock: Clock = Clock.fixed(
            LocalDateTime.of(2026, 11, 23, 13, 30).atZone(ZoneId.of("Asia/Kolkata")).toInstant(),
            ZoneId.of("Asia/Kolkata"),
        )
    }
}

/** What a cash spend you add is called in the lists: "Cash spend", "Food & drinks, Cash". */
internal const val CASH_SPEND_TITLE = "Cash spend"

/** The account a cash spend comes from: the cash you withdrew. */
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

/**
 * The data sheet's categoriser layer for every row the merchant list did not decide; the rest
 * are the merchant list (DICTIONARY), the default. You labelled Riverside Cafe and Asianet
 * Broadband last month. The dates and the rules' words are invented.
 */
private val SampleReasons: Map<Long, CategoryReason> = mapOf(
    1L to CategoryReason.NoMatch,
    3L to CategoryReason.SimilarName(percent = 86),
    7L to CategoryReason.YourEarlierChoice(chosenOn = LocalDate.of(2026, 10, 17)),
    9L to CategoryReason.PaymentToPerson,
    11L to CategoryReason.YourRule("UPI to Zerodha is an investment"),
    12L to CategoryReason.YourRule("payments to ICICI card ••5518 are its bill"),
    16L to CategoryReason.YourRule("IMPS to SBI ••2649 is a self-transfer"),
    17L to CategoryReason.YourRule("NEFT from Starline Advisory is income"),
    27L to CategoryReason.YourEarlierChoice(chosenOn = LocalDate.of(2026, 10, 5)),
    32L to CategoryReason.YourRule("UPI to Meera Nair is rent"),
)

/** How each payment moved, where the data sheet says (card spends name no channel). */
private val SampleChannels: Map<Long, PaymentChannel> = mapOf(
    1L to PaymentChannel.Upi,
    3L to PaymentChannel.Upi,
    4L to PaymentChannel.Upi,
    8L to PaymentChannel.Upi,
    9L to PaymentChannel.Upi,
    10L to PaymentChannel.Upi,
    15L to PaymentChannel.Upi,
    16L to PaymentChannel.Imps,
    17L to PaymentChannel.Neft,
    18L to PaymentChannel.Upi,
    20L to PaymentChannel.Upi,
    22L to PaymentChannel.Upi,
    23L to PaymentChannel.Atm,
    25L to PaymentChannel.Upi,
    27L to PaymentChannel.UpiAutopay,
    29L to PaymentChannel.Upi,
    30L to PaymentChannel.Upi,
    32L to PaymentChannel.Upi,
)

/** The other side of the two pairs: the card bill and the self-transfer. */
private val SampleLinks: Map<Long, String> = mapOf(
    12L to IciciCard,
    16L to SbiSavings,
)

/** Adds what the list below leaves out: full account name, reason, channel, link and SMS. */
private fun LedgerTransaction.withSampleDetails(): LedgerTransaction {
    val detailed = copy(
        accountName = FullAccountNames.getValue(accountLabel),
        channel = SampleChannels[id],
        reason = SampleReasons[id] ?: CategoryReason.MerchantList,
        linkedAccountLabel = SampleLinks[id],
    )
    return detailed.copy(sms = sampleSms(detailed))
}

// Top-level values are set up in the order they are written, so the maps above come first.
/** The data sheet's November, newest first. */
internal val SampleTransactions: List<LedgerTransaction> = listOf(
    // Today, Monday 23 November
    LedgerTransaction(
        id = 1, dateTime = nov(23, 13, 2), title = "nimbus.pay@okexample",
        category = Category.Uncategorised, kind = TransactionKind.Spend,
        amountPaise = rupees(1_150), accountLabel = IciciSavings, needsReview = true,
    ),
    LedgerTransaction(
        id = 2, dateTime = nov(23, 9, 40), title = "SMS alert charges",
        category = Category.Fees, kind = TransactionKind.Spend,
        amountPaise = rupees(17, 70), accountLabel = SbiSavings,
    ),
    LedgerTransaction(
        id = 3, dateTime = nov(23, 9, 14), title = "Hilltop Stores",
        category = Category.Groceries, kind = TransactionKind.Spend,
        amountPaise = rupees(740), accountLabel = IciciSavings, needsReview = true,
    ),
    LedgerTransaction(
        id = 4, dateTime = nov(23, 8, 47), title = "Rapido",
        category = Category.Transport, kind = TransactionKind.Spend,
        amountPaise = rupees(164), accountLabel = IciciSavings,
    ),
    // Yesterday, Sunday 22 November
    LedgerTransaction(
        id = 5, dateTime = nov(22, 21, 35), title = "PVR INOX",
        category = Category.Entertainment, kind = TransactionKind.Spend,
        amountPaise = rupees(840), accountLabel = IciciCard,
    ),
    LedgerTransaction(
        id = 6, dateTime = nov(22, 18, 5), title = "DMart",
        category = Category.Groceries, kind = TransactionKind.Spend,
        amountPaise = rupees(3_412, 40), accountLabel = SliceCard,
    ),
    // Saturday 21 November
    LedgerTransaction(
        id = 7, dateTime = nov(21, 20, 42), title = "Riverside Cafe",
        category = Category.FoodAndDrinks, kind = TransactionKind.Spend,
        amountPaise = rupees(1_385, 50), accountLabel = IciciCard,
    ),
    LedgerTransaction(
        id = 8, dateTime = nov(21, 9, 20), title = "Ola",
        category = Category.Transport, kind = TransactionKind.Spend,
        amountPaise = rupees(318), accountLabel = IciciSavings,
    ),
    // Friday 20 November
    LedgerTransaction(
        id = 9, dateTime = nov(20, 21, 10), title = "Tanvi Naidu",
        category = Category.People, kind = TransactionKind.Spend,
        amountPaise = rupees(600), accountLabel = IciciSavings, needsReview = true,
    ),
    LedgerTransaction(
        id = 10, dateTime = nov(20, 8, 55), title = "Blinkit",
        category = Category.Groceries, kind = TransactionKind.Spend,
        amountPaise = rupees(956), accountLabel = IciciSavings,
    ),
    // Thursday 19 November
    LedgerTransaction(
        id = 11, dateTime = nov(19, 9, 30), title = "Zerodha",
        category = Category.Investment, kind = TransactionKind.Investment,
        amountPaise = rupees(10_000), accountLabel = IciciSavings,
    ),
    // Wednesday 18 November
    LedgerTransaction(
        id = 12, dateTime = nov(18, 19, 0), title = "ICICI card bill",
        category = Category.CardBill, kind = TransactionKind.CardBill,
        amountPaise = rupees(21_540), accountLabel = IciciSavings,
    ),
    LedgerTransaction(
        id = 13, dateTime = nov(18, 12, 2), title = "Myntra refund",
        category = Category.Shopping, kind = TransactionKind.Refund,
        amountPaise = rupees(1_299), accountLabel = SliceCard,
    ),
    // Tuesday 17 November
    LedgerTransaction(
        id = 14, dateTime = nov(17, 10, 10), title = "Practo",
        category = Category.Health, kind = TransactionKind.Spend,
        amountPaise = rupees(500), accountLabel = IciciCard,
    ),
    // Monday 16 November
    LedgerTransaction(
        id = 15, dateTime = nov(16, 17, 25), title = "Chaayos",
        category = Category.FoodAndDrinks, kind = TransactionKind.Spend,
        amountPaise = rupees(388), accountLabel = IciciSavings,
    ),
    // Sunday 15 November
    LedgerTransaction(
        id = 16, dateTime = nov(15, 10, 48), title = "To SBI ••2649",
        category = Category.SelfTransfer, kind = TransactionKind.SelfTransfer,
        amountPaise = rupees(25_000), accountLabel = IciciSavings,
    ),
    LedgerTransaction(
        id = 17, dateTime = nov(15, 10, 31), title = "Starline Advisory",
        category = Category.Income, kind = TransactionKind.Income,
        amountPaise = rupees(1_85_000), accountLabel = IciciSavings,
    ),
    // Saturday 14 November
    LedgerTransaction(
        id = 18, dateTime = nov(14, 11, 0), title = "Urban Company",
        category = Category.PersonalCare, kind = TransactionKind.Spend,
        amountPaise = rupees(1_499), accountLabel = IciciSavings,
    ),
    // Friday 13 November: the SMS gave only US dollars, so it counts nowhere yet.
    LedgerTransaction(
        id = 19, dateTime = nov(13, 23, 10), title = "Figma",
        category = Category.Subscriptions, kind = TransactionKind.Spend,
        amountPaise = null, accountLabel = EdgeCard, foreign = ForeignMoney("USD", 1_500),
    ),
    // Thursday 12 November
    LedgerTransaction(
        id = 20, dateTime = nov(12, 18, 40), title = "Rapido",
        category = Category.Transport, kind = TransactionKind.Spend,
        amountPaise = rupees(212), accountLabel = IciciSavings,
    ),
    // Wednesday 11 November
    LedgerTransaction(
        id = 21, dateTime = nov(11, 7, 0), title = "YouTube Premium",
        category = Category.Subscriptions, kind = TransactionKind.Spend,
        amountPaise = rupees(149), accountLabel = IciciCard,
    ),
    // Tuesday 10 November
    LedgerTransaction(
        id = 22, dateTime = nov(10, 20, 15), title = "Apollo Pharmacy",
        category = Category.Health, kind = TransactionKind.Spend,
        amountPaise = rupees(842), accountLabel = IciciSavings,
    ),
    // Monday 9 November
    LedgerTransaction(
        id = 23, dateTime = nov(9, 12, 5), title = "ATM withdrawal",
        category = Category.Cash, kind = TransactionKind.Spend,
        amountPaise = rupees(3_000), accountLabel = SbiSavings,
    ),
    // Sunday 8 November
    LedgerTransaction(
        id = 24, dateTime = nov(8, 13, 30), title = "Myntra",
        category = Category.Shopping, kind = TransactionKind.Spend,
        amountPaise = rupees(2_799), accountLabel = SliceCard,
    ),
    // Saturday 7 November
    LedgerTransaction(
        id = 25, dateTime = nov(7, 19, 12), title = "BigBasket",
        category = Category.Groceries, kind = TransactionKind.Spend,
        amountPaise = rupees(2_346), accountLabel = IciciSavings,
    ),
    // Friday 6 November
    LedgerTransaction(
        id = 26, dateTime = nov(6, 16, 45), title = "Starbucks",
        category = Category.FoodAndDrinks, kind = TransactionKind.Spend,
        amountPaise = rupees(565), accountLabel = IciciCard,
    ),
    // Thursday 5 November
    LedgerTransaction(
        id = 27, dateTime = nov(5, 10, 0), title = "Asianet Broadband",
        category = Category.Bills, kind = TransactionKind.Spend,
        amountPaise = rupees(1_179), accountLabel = IciciSavings,
    ),
    // Wednesday 4 November
    LedgerTransaction(
        id = 28, dateTime = nov(4, 18, 20), title = "Shell",
        category = Category.Fuel, kind = TransactionKind.Spend,
        amountPaise = rupees(2_000), accountLabel = IciciCard,
    ),
    // Tuesday 3 November
    LedgerTransaction(
        id = 29, dateTime = nov(3, 9, 5), title = "Rapido",
        category = Category.Transport, kind = TransactionKind.Spend,
        amountPaise = rupees(146), accountLabel = IciciSavings,
    ),
    // Monday 2 November
    LedgerTransaction(
        id = 30, dateTime = nov(2, 11, 42), title = "Blinkit",
        category = Category.Groceries, kind = TransactionKind.Spend,
        amountPaise = rupees(1_284), accountLabel = IciciSavings,
    ),
    // Sunday 1 November
    LedgerTransaction(
        id = 31, dateTime = nov(1, 21, 30), title = "Netflix",
        category = Category.Subscriptions, kind = TransactionKind.Spend,
        amountPaise = rupees(649), accountLabel = IciciCard,
    ),
    LedgerTransaction(
        id = 32, dateTime = nov(1, 8, 10), title = "Meera Nair",
        category = Category.Rent, kind = TransactionKind.Spend,
        amountPaise = rupees(18_000), accountLabel = IciciSavings,
    ),
).map { it.withSampleDetails() }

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
