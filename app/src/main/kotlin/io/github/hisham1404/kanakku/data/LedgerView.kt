package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountWithCards
import io.github.hisham1404.kanakku.data.db.CardBillWithDate
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.data.db.TransactionEntity
import io.github.hisham1404.kanakku.data.db.TransactionWithMessage
import io.github.hisham1404.kanakku.data.db.TxnSource
import io.github.hisham1404.kanakku.data.db.toLedgerRow
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.LedgerRow
import io.github.hisham1404.kanakku.parser.ledger.counts
import io.github.hisham1404.kanakku.ui.model.BankAccount
import io.github.hisham1404.kanakku.ui.model.CardAccount
import io.github.hisham1404.kanakku.ui.model.LedgerTransaction
import io.github.hisham1404.kanakku.ui.model.OriginalSms
import io.github.hisham1404.kanakku.ui.model.PaymentChannel
import io.github.hisham1404.kanakku.ui.model.categoryReason
import io.github.hisham1404.kanakku.ui.model.counting
import io.github.hisham1404.kanakku.ui.model.payeeKey
import io.github.hisham1404.kanakku.ui.model.rowDateTime
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * The words a cash spend you added shows, as it has no merchant and no account of its own: its
 * title ("Cash spend") and its account ("Cash"). They come from strings.xml, through the app's
 * container, so the screens show no words that are not there.
 */
data class ManualRowLabels(val title: String, val account: String)

/**
 * The ledger as the screens read it, worked out once each time the database changes and shared by
 * every screen (decision 14). Plain functions of the stored rows, so they are unit tested.
 *
 * @property transactions every row, newest first, as the screens show it, each with its counting
 *   from the parser's rules and the cash switch (decision 40).
 * @property rows the stored rows, as the ledger rules read them, by id: for the cards' sums.
 */
class LedgerView(
    val transactions: List<LedgerTransaction>,
    val rows: Map<Long, LedgerRow>,
    val accounts: List<AccountWithCards>,
) {
    /** The months that have a row the lists show, newest first (decision 17). */
    val months: List<YearMonth> by lazy {
        transactions.filter { it.counting.showsInLists }.map { YearMonth.from(it.dateTime) }.distinct().sortedDescending()
    }

    companion object {
        /** Builds the view from the stored [items], your [accounts] and the cash switch. */
        fun of(
            items: List<TransactionWithMessage>,
            accounts: List<AccountWithCards>,
            countCashWithdrawals: Boolean,
            manualLabels: ManualRowLabels,
        ): LedgerView {
            val rows = items.associate { it.transaction.id to it.transaction.toLedgerRow() }
            val byId = items.associateBy { it.transaction.id }
            val accountsById = accounts.associateBy { it.account.id }
            val transactions = items.map { item ->
                val entity = item.transaction
                val row = rows.getValue(entity.id)
                val linked = entity.linkedTxnId?.let { rows[it] }
                val label = accountLabel(entity, accountsById, manualLabels)
                LedgerTransaction(
                    id = entity.id,
                    dateTime = rowDateTime(row.entry),
                    title = title(entity, manualLabels),
                    kind = row.entry.kind,
                    category = entity.categoryKey?.let { Categories.byKey(it) },
                    // An SMS with only a foreign amount stores 0 rupees; that 0 is not an amount.
                    amountPaise = if (TxnHint.INR_AMOUNT_MISSING in row.entry.hints) null else row.entry.amountPaise,
                    accountLabel = label,
                    counting = counting(row, linked, countCashWithdrawals),
                    kindReason = entity.kindReason,
                    reason = entity.categoryLayer?.let { categoryReason(it, entity.categoryScore, entity.categoryReason) },
                    review = row.review,
                    payeeKey = payeeKey(entity.counterparty, entity.vpa, entity.channel),
                    accountName = label,
                    channel = paymentChannel(entity),
                    sms = item.message?.let(::originalSms),
                    linkedAccountLabel = entity.linkedTxnId?.let { byId[it] }?.let { accountLabel(it.transaction, accountsById, manualLabels) },
                )
            }
            return LedgerView(transactions, rows, accounts)
        }
    }
}

/**
 * Your bank accounts in the order you added them, each with the balance from its latest SMS that
 * gave one, or none (decision 14; CLAUDE.md rule 3: a balance is never made up).
 */
fun bankAccounts(view: LedgerView): List<BankAccount> =
    view.accounts.filter { it.account.type == AccountType.BANK_ACCOUNT && !it.account.archived }
        .sortedBy { it.account.id }
        .map { stored ->
            val account = stored.account
            val latest = view.rows.values
                .filter { it.entry.accountId == account.id && it.entry.balancePaise != null && !it.keptAside }
                .maxWithOrNull(compareBy({ it.entry.receivedAt }, { it.entry.id }))
            BankAccount(
                id = account.id,
                fullName = label(account.name, account.digits),
                balancePaise = latest?.entry?.balancePaise,
                balanceAsOf = latest?.entry?.receivedAt?.let { LocalDateTime.ofInstant(it, IST) },
            )
        }

/**
 * Your cards in the order you added them, each with its latest bill and what it owes (decision 21).
 * Only rows that count are read ([counts]): a duplicate set aside is not paid or charged twice.
 */
fun cards(view: LedgerView, bills: List<CardBillWithDate>, today: LocalDate): List<CardAccount> =
    view.accounts.filter { it.account.type == AccountType.CREDIT_CARD && !it.account.archived }
        .sortedBy { it.account.id }
        .map { stored ->
            val card = stored.account
            val rows = view.rows.values.filter { it.entry.accountId == card.id && counts(it) && TxnHint.INR_AMOUNT_MISSING !in it.entry.hints }
            // A payment is the card's own side of a bill payment: a credit of kind CARD_PAYMENT.
            val isPayment = { row: LedgerRow -> row.entry.kind == Kind.CARD_PAYMENT && row.entry.direction == Direction.CREDIT }
            val standing = cardStanding(
                bills = bills.filter { it.cycle.accountId == card.id }.map { it.toCardBill() },
                payments = rows.filter(isPayment).map { CardPayment(it.entry.date, it.entry.amountPaise) },
                charges = rows.filterNot(isPayment).map { row ->
                    val sign = if (row.entry.direction == Direction.DEBIT) 1 else -1
                    CardCharge(row.entry.date, sign * row.entry.amountPaise)
                },
                statementDay = card.statementDay,
                dueDay = card.dueDay,
                today = today,
            )
            val name = label(card.name, card.digits)
            CardAccount(
                id = card.id,
                shortLabel = name,
                fullName = name,
                owedPaise = standing.owedPaise,
                lastBill = standing.lastBill,
                unbilledPaise = standing.unbilledPaise,
                nextStatementOn = standing.nextStatementOn,
            )
        }

/** "ICICI savings ••7302", or the name alone when there are no digits. */
private fun label(name: String, digits: String?): String = if (digits != null) "$name ••$digits" else name

/**
 * The account a row is on, as rows show it: your account's name and digits; for a row whose account
 * is not one of yours, the bank and the digits its SMS named; "Cash" for a cash spend.
 */
private fun accountLabel(entity: TransactionEntity, accounts: Map<Long, AccountWithCards>, manualLabels: ManualRowLabels): String {
    if (entity.source == TxnSource.MANUAL) return manualLabels.account
    val account = entity.accountId?.let { accounts[it]?.account }
    if (account != null) return label(account.name, account.digits ?: entity.accountDigits)
    return label(entity.bank?.displayName.orEmpty(), entity.accountDigits)
}

/** The merchant, person or UPI ID; for a cash spend, its title; else the bank, as nothing else names it. */
private fun title(entity: TransactionEntity, manualLabels: ManualRowLabels): String =
    entity.merchantName ?: entity.counterparty ?: entity.vpa
        ?: if (entity.source == TxnSource.MANUAL) manualLabels.title else entity.bank?.displayName.orEmpty()

/** How the money moved, for the channels the screens name. */
private fun paymentChannel(entity: TransactionEntity): PaymentChannel? = when (entity.channel) {
    Channel.UPI -> if (TxnHint.AUTOPAY in entity.hints) PaymentChannel.UpiAutopay else PaymentChannel.Upi
    Channel.IMPS -> PaymentChannel.Imps
    Channel.NEFT -> PaymentChannel.Neft
    Channel.ATM -> PaymentChannel.Atm
    else -> null
}

/** The SMS behind a row, as the detail screen shows it (CLAUDE.md rule 4). */
private fun originalSms(message: RawMessageEntity) = OriginalSms(
    sender = message.sender,
    receivedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(message.receivedAt), IST),
    body = message.body,
    templateName = message.parserSet.orEmpty(),
    templateVersion = message.parserVersion ?: 0,
)
