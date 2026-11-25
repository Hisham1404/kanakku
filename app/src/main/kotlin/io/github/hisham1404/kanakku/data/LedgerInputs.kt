package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountDao
import io.github.hisham1404.kanakku.data.db.AccountWithCards
import io.github.hisham1404.kanakku.data.db.MerchantMemoryDao
import io.github.hisham1404.kanakku.data.db.RuleDao
import io.github.hisham1404.kanakku.parser.categories.Categoriser
import io.github.hisham1404.kanakku.parser.categories.CorrectionMemory
import io.github.hisham1404.kanakku.parser.categories.MerchantDictionary
import io.github.hisham1404.kanakku.parser.ledger.Account
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.LedgerContext
import io.github.hisham1404.kanakku.parser.ledger.LedgerPipeline

/**
 * Builds the parser's LedgerPipeline from what the app stores: your accounts and debit cards, the
 * names and UPI IDs you go by, your category rules and past labels, and the history cut-off
 * (decisions 8, 12 and 13).
 *
 * A pipeline remembers each payee's category, so build a new one for every parse batch, rebuild and
 * edit, and never keep one past a change to what it read.
 *
 * @param dictionary the bundled merchant dictionary. `Lazy` reads it on first use, once: reading
 *   it takes a moment.
 */
class LedgerInputs(
    private val accounts: AccountDao,
    private val rules: RuleDao,
    private val memory: MerchantMemoryDao,
    private val settings: SettingsRepository,
    private val dictionary: Lazy<MerchantDictionary>,
) {
    /** A pipeline with everything as it is stored now. */
    suspend fun pipeline(): LedgerPipeline {
        val context = LedgerContext(
            // Archived accounts too, marked: their rows keep them, but count nowhere (decision 26).
            accounts = accounts.all().map { it.toAccount() },
            selfNames = settings.selfNames(),
            selfVpas = settings.ownUpiIds(),
        )
        val categoriser = Categoriser(
            dictionary = dictionary.value,
            rules = rules.enabledRules().map { it.toRule() },
            memory = CorrectionMemory(memory.all().map { it.toEntry() }),
        )
        return LedgerPipeline(context, categoriser, historyBefore = settings.historyStart())
    }
}

/**
 * The account as the ledger rules see it, archived or not. Only a bank account has debit cards;
 * any card digits stored on another type are left out.
 */
fun AccountWithCards.toAccount(): Account = Account(
    id = account.id,
    name = account.name,
    bank = account.bank,
    type = account.type,
    digits = account.digits,
    cardDigits = if (account.type == AccountType.BANK_ACCOUNT) cards.map { it.digits } else emptyList(),
    archived = account.archived,
)
