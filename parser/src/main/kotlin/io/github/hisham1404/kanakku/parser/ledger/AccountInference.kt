package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Instrument

/**
 * The accounts a set of SMS transactions shows (decision 43): what the first scan creates as your
 * accounts, and what the private ledger report reads the real messages with. See [inferAccounts].
 *
 * @property accounts the accounts found, with ids from 1, ordered by bank and then by instrument.
 *   Each is named after its bank and type, such as "SBI account", for you to rename.
 * @property seenIn how many transactions named each account's digits, in any form, by account id.
 * @property notFound each group of digits that SMS named but that is not one of [accounts], with
 *   how many transactions named it and why, so the app can list it with an Add button and no row
 *   is left out of the totals without you seeing why.
 * @property joinedCards each debit card that joined one of [accounts] as its card digits, with how
 *   many transactions named it, so the app can list a card that your own account lacks.
 */
data class InferredAccounts(
    val accounts: List<Account>,
    val seenIn: Map<Long, Int>,
    val notFound: List<DigitsNotFound>,
    val joinedCards: List<JoinedCard> = emptyList(),
) {
    /** How many debit cards could not join an account, because their bank has no single bank account. */
    val unattachedDebitCards: Int get() = notFound.count { it.reason == NotFoundReason.NO_SINGLE_BANK_ACCOUNT }

    companion object {
        /** The fewest transactions a group of last digits needs to be taken as one of your accounts. */
        const val MIN_TRANSACTIONS = 5
    }
}

/**
 * A group of last digits that SMS named, in its commonest form, that did not become an account.
 *
 * @property transactions how many transactions named it, in any form.
 */
data class DigitsNotFound(
    val bank: Bank,
    val instrument: Instrument,
    val digits: String,
    val transactions: Int,
    val reason: NotFoundReason,
) {
    // Like Account, it prints no digits, so a stray log line cannot leak them.
    override fun toString() = "DigitsNotFound(bank=$bank, instrument=$instrument, transactions=$transactions, reason=$reason)"
}

/**
 * A debit card's last digits, in their commonest form, that joined the account [accountId] found
 * as one of its card digits ([Account.cardDigits]).
 *
 * @property transactions how many transactions named it, in any form.
 */
data class JoinedCard(val accountId: Long, val digits: String, val transactions: Int) {
    // Like DigitsNotFound, it prints no digits, so a stray log line cannot leak them.
    override fun toString() = "JoinedCard(accountId=$accountId, transactions=$transactions)"
}

/** Why a group of digits that SMS named is not one of the accounts found. */
enum class NotFoundReason {
    /** Fewer than [InferredAccounts.MIN_TRANSACTIONS] transactions named it. */
    SEEN_TOO_RARELY,

    /** A debit card whose bank has no single bank account for it to join. */
    NO_SINGLE_BANK_ACCOUNT,
}

/**
 * The accounts [transactions] show: per bank and instrument, the last digits seen in at least
 * [InferredAccounts.MIN_TRANSACTIONS] transactions. Digits that end one another, such as a 4-digit
 * and a 6-digit form of one account number, count as one account. A debit card's digits join its
 * bank's bank account when the bank has exactly one, as that account's card digits, and
 * [InferredAccounts.joinedCards] keeps how many transactions named them. Digits that
 * are not 3 to 6 digits are not read. The order of [transactions] does not matter.
 */
fun inferAccounts(transactions: List<SmsTransaction>): InferredAccounts {
    // For each bank and instrument, how many transactions named each form of digits.
    val seen = mutableMapOf<Pair<Bank, Instrument>, MutableMap<String, Int>>()
    for (sms in transactions) {
        val digits = sms.txn.accountDigits?.trim() ?: continue
        if (!isLastDigits(digits)) continue
        // `merge` adds 1 to the count, or starts it at 1.
        seen.getOrPut(sms.bank to sms.txn.instrument) { mutableMapOf() }.merge(digits, 1, Int::plus)
    }

    val accounts = mutableListOf<Account>()
    val seenIn = mutableMapOf<Long, Int>()
    val notFound = mutableListOf<DigitsNotFound>()
    val debitCards = mutableListOf<Pair<Bank, DigitCluster>>()
    val joinedCards = mutableListOf<JoinedCard>()
    var nextId = 1L
    val keys = seen.keys.sortedWith(compareBy({ it.first.ordinal }, { it.second.ordinal }))
    for (key in keys) {
        val (bank, instrument) = key
        for (cluster in digitClusters(seen.getValue(key))) {
            if (cluster.transactions < InferredAccounts.MIN_TRANSACTIONS) {
                notFound += DigitsNotFound(bank, instrument, cluster.digits, cluster.transactions, NotFoundReason.SEEN_TOO_RARELY)
                continue
            }
            if (instrument == Instrument.DEBIT_CARD) {
                debitCards += bank to cluster
                continue
            }
            val type = instrument.accountType
            val what = if (type == AccountType.CREDIT_CARD) "card" else "account"
            val account = Account(nextId++, "${bank.displayName} $what", bank, type, cluster.digits)
            accounts += account
            seenIn[account.id] = cluster.transactions
        }
    }

    for ((bank, cluster) in debitCards) {
        val index = accounts.indices.filter { accounts[it].bank == bank && accounts[it].type == AccountType.BANK_ACCOUNT }
        if (index.size != 1) {
            notFound += DigitsNotFound(bank, Instrument.DEBIT_CARD, cluster.digits, cluster.transactions, NotFoundReason.NO_SINGLE_BANK_ACCOUNT)
            continue
        }
        val account = accounts[index.single()]
        val known = digitsMatch(account.digits, cluster.digits) || account.cardDigits.any { digitsMatch(it, cluster.digits) }
        if (!known) {
            accounts[index.single()] = account.copy(cardDigits = account.cardDigits + cluster.digits)
            joinedCards += JoinedCard(account.id, cluster.digits, cluster.transactions)
        }
    }
    return InferredAccounts(accounts, seenIn, notFound, joinedCards)
}

/** One group of last digits, in its commonest form, and how many transactions showed it in any form. */
private class DigitCluster(val digits: String, val transactions: Int)

/**
 * Groups digits that end one another: longest first, so a short form joins the longer number it
 * ends. A short form that ends two different numbers stays on its own. Each group is written in
 * its commonest form.
 */
private fun digitClusters(counts: Map<String, Int>): List<DigitCluster> {
    val order = counts.entries.sortedWith(compareBy({ -it.key.length }, { -it.value }, { it.key }))
    val groups = mutableListOf<MutableList<Map.Entry<String, Int>>>()
    for (entry in order) {
        val fits = groups.filter { group -> group.any { digitsMatch(it.key, entry.key) } }
        if (fits.size == 1) fits.single() += entry else groups += mutableListOf(entry)
    }
    return groups.map { group ->
        val commonest = group.sortedWith(compareBy({ -it.value }, { -it.key.length }, { it.key })).first()
        DigitCluster(commonest.key, group.sumOf { it.value })
    }
}
