package io.github.hisham1404.kanakku.data

import android.util.Log
import io.github.hisham1404.kanakku.data.db.AccountDao
import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.AccountWithCards
import io.github.hisham1404.kanakku.data.db.CardCycleDao
import io.github.hisham1404.kanakku.data.db.CardBillWithDate
import io.github.hisham1404.kanakku.data.db.CardCycleEntity
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * Your accounts, cards and cash, and each card's statements.
 *
 * Adding, changing, archiving or bringing back any account can change which account each ledger
 * row belongs to, and so its kind and pairs (decision 3). So each change is saved together with a
 * ledger rebuild request, in one database transaction ([SettingsRepository.saveWithRebuild]): both
 * are saved or neither is, and the change throws if it could not be saved.
 *
 * @param settings keeps the rebuild request, and queues the work that answers it.
 * @param afterCardChange runs after a credit card is added or changed, or an account comes back
 *   from the archive. Card bills parsed before Kanakku knew their card have no statement yet, such
 *   as every bill the first inbox scan found before you named your cards. In the app this sets
 *   those bills back to PENDING and queues them for parsing.
 */
class AccountRepository(
    private val accounts: AccountDao,
    private val cardCycles: CardCycleDao,
    private val settings: SettingsRepository,
    private val now: () -> Long = System::currentTimeMillis,
    private val afterCardChange: suspend () -> Unit = {},
) {
    /** Accounts that are not archived, with their debit cards. */
    fun active(): Flow<List<AccountWithCards>> = accounts.observeActive()

    /** Every account, archived ones last. */
    fun all(): Flow<List<AccountWithCards>> = accounts.observeAll()

    /** One account with its debit cards, as it changes. */
    fun account(id: Long): Flow<AccountWithCards?> = accounts.observe(id)

    /**
     * Adds an account with its debit cards' last digits, and returns its id.
     * Throws IllegalArgumentException when the digits or days are not valid.
     */
    suspend fun add(
        name: String,
        type: AccountType,
        bank: Bank?,
        digits: String?,
        cardDigits: List<String> = emptyList(),
        statementDay: Int? = null,
        dueDay: Int? = null,
    ): Long {
        val account = AccountEntity(
            name = name.trim(),
            type = type,
            bank = bank,
            digits = digits?.trim()?.takeIf { it.isNotEmpty() },
            statementDay = statementDay,
            dueDay = dueDay,
            createdAt = now(),
        )
        var id = 0L
        settings.saveWithRebuild { id = accounts.insertWithCards(account, cardDigits.map { it.trim() }) }
        if (type == AccountType.CREDIT_CARD) lookAgainAtCardBills()
        return id
    }

    /** Saves changes to an account and replaces its debit cards. */
    suspend fun update(account: AccountEntity, cardDigits: List<String>) {
        settings.saveWithRebuild { accounts.updateWithCards(account, cardDigits.map { it.trim() }) }
        // Its bank or digits may have changed, so a bill may fit it now.
        if (account.type == AccountType.CREDIT_CARD) lookAgainAtCardBills()
    }

    /** Archives an account, or brings it back. Its transactions stay. */
    suspend fun setArchived(id: Long, archived: Boolean) {
        settings.saveWithRebuild { accounts.setArchived(id, archived) }
        // Bills only fit cards that are not archived, so one back from the archive may fit some now.
        if (!archived) lookAgainAtCardBills()
    }

    /** One card's statements, latest due date first. */
    fun cardCycles(accountId: Long): Flow<List<CardCycleEntity>> = cardCycles.observeForAccount(accountId)

    /** Every card statement with the time its SMS came, as they change (decision 21). */
    fun billsWithDates(): Flow<List<CardBillWithDate>> = cardCycles.observeAllWithDates()

    /**
     * "Mark paid" (decision 21): marks the latest bill of card [cardId] paid on [today], or, with
     * [paid] false, takes that mark off again (Undo). Returns false when the card has no bill.
     */
    suspend fun setLastBillPaid(cardId: Long, paid: Boolean, today: LocalDate): Boolean {
        val card = accounts.all().firstOrNull { it.account.id == cardId }?.account ?: return false
        val latest = latestBill(cardCycles.billsWithDates(cardId).map { it.toCardBill() }, card.statementDay) ?: return false
        cardCycles.setPaidOn(latest.id, if (paid) today else null)
        return true
    }

    /**
     * Saves the short names you gave on onboarding's step 3, by account id, in one transaction with
     * one rebuild request, as every account change has (decision 26). A blank name is skipped.
     */
    suspend fun rename(names: Map<Long, String>) {
        settings.saveWithRebuild {
            val stored = accounts.all().associateBy { it.account.id }
            for ((id, name) in names) {
                val account = stored[id]?.account ?: continue
                if (name.isNotBlank()) accounts.update(account.copy(name = name.trim()))
            }
        }
    }

    /**
     * Runs [afterCardChange]. The account is already saved, with its rebuild request, so a failure
     * here is logged, not thrown: the bills then wait for the next card change. A bill makes no
     * ledger row, so the rebuild does not wait for them.
     */
    private suspend fun lookAgainAtCardBills() {
        try {
            afterCardChange()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The class name only, never the message.
            Log.w(TAG, "Could not look again at card bills: ${e.javaClass.simpleName}")
        }
    }

    private companion object {
        const val TAG = "AccountRepository"
    }
}
