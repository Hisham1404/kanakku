package io.github.hisham1404.kanakku.data

import android.util.Log
import io.github.hisham1404.kanakku.data.db.AccountCardEntity
import io.github.hisham1404.kanakku.data.db.AccountDao
import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.ParseDao
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.Sms
import io.github.hisham1404.kanakku.parser.SmsOutcome
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.parser.ledger.Account
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.InferredAccounts
import io.github.hisham1404.kanakku.parser.ledger.SmsTransaction
import io.github.hisham1404.kanakku.parser.ledger.digitsMatch
import io.github.hisham1404.kanakku.parser.ledger.inferAccounts
import io.github.hisham1404.kanakku.sms.InboxScanner
import kotlinx.coroutines.CancellationException
import java.time.Instant

/**
 * The accounts your stored SMS show (decision 43), read with the parser's one inference function,
 * the same one the private ledger report uses.
 *
 * After the first full scan, [createOnce] makes them your accounts, once (decision 26): onboarding's
 * step 3 then names them. Settings > Accounts and cards uses [infer] to list the digits that SMS
 * named but that are not one of your accounts.
 *
 * @param messages the stored messages, read by status.
 * @param afterCardChange runs after a credit card is created, so card bills that came before it
 *   find their card (AccountRepository does the same when you add one).
 */
class FoundAccounts(
    private val messages: ParseDao,
    private val accounts: AccountDao,
    private val settings: SettingsRepository,
    private val parser: SmsParser,
    private val now: () -> Long = System::currentTimeMillis,
    private val afterCardChange: suspend () -> Unit = {},
) {
    /**
     * Reads every stored message that is or may be a transaction with the parser, and infers the
     * accounts they show. It parses every such message, so it is slow with a big inbox: call it
     * once per screen, on a background thread.
     */
    suspend fun infer(): InferredAccounts = inferAccounts(storedTransactions())

    /** True once the found accounts have been made yours. */
    suspend fun created(): Boolean = settings.get(KEY_CREATED) != null

    /**
     * Once the first full scan is done, makes the accounts it found your accounts, unless one of
     * yours already has their digits (you added it, or archived it). An account you added that way
     * gets the debit cards the scan found on it that it lacks, so their payments count; one you
     * archived is left as it is. It runs once: the accounts, their cards and a note that they were
     * made are saved in one transaction, with the ledger rebuild that brings their rows in. Returns
     * how many accounts it made. Throws if the save fails, so the worker tries again.
     */
    suspend fun createOnce(): Int {
        if (created()) return 0
        if (settings.get(InboxScanner.KEY_FIRST_SCAN_DONE_AT) == null) return 0
        val found = infer().accounts
        var made = 0
        var madeCard = false
        settings.saveWithRebuild {
            // Read again inside the transaction, so two runs at once make the accounts only once.
            if (settings.get(KEY_CREATED) != null) return@saveWithRebuild
            val yours = accounts.all().map { it.toAccount() }
            for (account in found) {
                val existing = yours.firstOrNull { it.hasDigitsOf(account) }
                if (existing == null) {
                    accounts.insertWithCards(account.toEntity(now()), account.cardDigits)
                    made++
                    if (account.type == AccountType.CREDIT_CARD) madeCard = true
                } else if (!existing.archived) {
                    val lacking = account.cardDigits.filter { card ->
                        !digitsMatch(existing.digits, card) && existing.cardDigits.none { digitsMatch(it, card) }
                    }
                    accounts.insertCards(lacking.map { AccountCardEntity(accountId = existing.id, digits = it) })
                }
            }
            settings.put(KEY_CREATED, now().toString())
        }
        if (madeCard) lookAgainAtCardBills()
        return made
    }

    /**
     * The stored transactions, read again by the parser: messages already read as transactions,
     * and messages still waiting for their first parse. A message the parser reads between the two
     * reads is in both lists; `distinctBy` keeps it once.
     */
    private suspend fun storedTransactions(): List<SmsTransaction> {
        val stored = (messages.messagesWithStatus(ParseStatus.PENDING) + messages.messagesWithStatus(ParseStatus.TRANSACTION))
            .distinctBy { it.id }
        return stored.mapNotNull { message ->
            if (RawMessageGate.isOtpOnlySender(message.sender)) return@mapNotNull null
            val outcome = parser.parse(Sms(sender = message.sender, body = message.body, receivedAt = Instant.ofEpochMilli(message.receivedAt)))
            val recognised = outcome as? SmsOutcome.Recognised ?: return@mapNotNull null
            val found = recognised.message as? BankMessage.Transaction ?: return@mapNotNull null
            SmsTransaction(message.id, recognised.bank, found.txn, Instant.ofEpochMilli(message.receivedAt))
        }
    }

    /** Runs [afterCardChange]; the accounts are already saved, so a failure is logged, not thrown. */
    private suspend fun lookAgainAtCardBills() {
        try {
            afterCardChange()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not look again at card bills: ${e.javaClass.simpleName}")
        }
    }

    companion object {
        private const val TAG = "FoundAccounts"

        /** When the found accounts were made yours, in epoch milliseconds. */
        const val KEY_CREATED = "accounts.found_created_at"
    }
}

/** True when this account, archived or not, is at [other]'s bank, of its type, with its digits. */
internal fun Account.hasDigitsOf(other: Account): Boolean =
    bank == other.bank && type == other.type && digitsMatch(digits, other.digits)

/**
 * The found account as a row to save. Its digits are 3 to 6 plain digits, as the inference only
 * reads such digits, which is what AccountEntity requires.
 */
private fun Account.toEntity(createdAt: Long) = AccountEntity(
    name = name,
    type = type,
    bank = bank,
    digits = digits,
    createdAt = createdAt,
)
