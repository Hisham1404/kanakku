package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Every value is made up. The fake DAOs are in Fakes.kt. */
class AccountRepositoryTest {
    private val accountDao = FakeAccountDao()
    private val settingsDao = FakeSettingsDao()
    private var cardChanges = 0
    private var failCardChange = false
    private var rebuildsQueued = 0
    private val settings = SettingsRepository(settingsDao, inTransaction = ::inTransaction, queueRebuildWork = { rebuildsQueued++ })
    private val repository = AccountRepository(
        accounts = accountDao,
        cardCycles = FakeCardCycleDao(),
        settings = settings,
        now = { 7L },
        afterCardChange = {
            cardChanges++
            check(!failCardChange) { "the parse queue is unavailable" }
        },
    )

    /** Like a database transaction: when the block fails, the accounts, cards and settings go back to how they were. */
    private suspend fun inTransaction(block: suspend () -> Unit) {
        val accounts = accountDao.accounts.toList()
        val cards = accountDao.cards.toList()
        val values = settingsDao.values.toMap()
        try {
            block()
        } catch (e: Throwable) {
            accountDao.accounts.clear()
            accountDao.accounts += accounts
            accountDao.cards.clear()
            accountDao.cards += cards
            settingsDao.values.clear()
            settingsDao.values.putAll(values)
            throw e
        }
    }

    @Test
    fun `adding a credit card looks again at card bills, and adding a bank account or cash does not`() = runTest {
        repository.add("ICICI savings", AccountType.BANK_ACCOUNT, Bank.ICICI, digits = "512", cardDigits = listOf("7788"))
        repository.add("Cash", AccountType.CASH, bank = null, digits = null)
        assertEquals(0, cardChanges)

        repository.add("ICICI card", AccountType.CREDIT_CARD, Bank.ICICI, digits = "4001")
        assertEquals(1, cardChanges)
    }

    @Test
    fun `changing a card, or bringing an account back from the archive, looks again at card bills`() = runTest {
        val id = repository.add("ICICI card", AccountType.CREDIT_CARD, Bank.ICICI, digits = null)
        val card = accountDao.accounts.single { it.id == id }

        repository.update(card.copy(digits = "4001"), cardDigits = emptyList())
        assertEquals(2, cardChanges)

        repository.setArchived(id, archived = true)
        assertEquals(2, cardChanges)
        repository.setArchived(id, archived = false)
        assertEquals(3, cardChanges)
    }

    @Test
    fun `adding, changing, archiving or bringing back any account asks for a ledger rebuild`() = runTest {
        val id = repository.add("ICICI savings", AccountType.BANK_ACCOUNT, Bank.ICICI, digits = "512")
        assertTrue(settings.isLedgerRebuildNeeded())
        assertEquals(1, rebuildsQueued)

        repository.update(accountDao.accounts.single { it.id == id }.copy(name = "Salary account"), cardDigits = listOf("7788"))
        assertEquals(2, rebuildsQueued)

        repository.setArchived(id, archived = true)
        repository.setArchived(id, archived = false)
        assertEquals(4, rebuildsQueued)
    }

    @Test
    fun `an account and its rebuild request are saved together, or not at all`() = runTest {
        // The rebuild request cannot be written, as on a full disk.
        settingsDao.beforePut = { key -> check(key != SettingsRepository.KEY_LEDGER_REBUILD) { "disk full" } }

        assertFailsWith<IllegalStateException> { repository.add("Cash", AccountType.CASH, bank = null, digits = null) }

        assertTrue(accountDao.accounts.isEmpty(), "No account is saved without its rebuild (decision 3)")
        assertEquals(0, rebuildsQueued)

        settingsDao.beforePut = {}
        val id = repository.add("Cash", AccountType.CASH, bank = null, digits = null)
        settingsDao.beforePut = { key -> check(key != SettingsRepository.KEY_LEDGER_REBUILD) { "disk full" } }

        assertFailsWith<IllegalStateException> { repository.setArchived(id, archived = true) }

        assertFalse(accountDao.accounts.single { it.id == id }.archived, "Nor is archiving it")
        assertEquals(1, rebuildsQueued)
    }

    @Test
    fun `the card is saved even when looking again at the bills fails`() = runTest {
        failCardChange = true

        val id = repository.add("slice card", AccountType.CREDIT_CARD, Bank.SLICE, digits = null)

        assertEquals("slice card", accountDao.accounts.single { it.id == id }.name)
        assertEquals(1, cardChanges)
    }
}
