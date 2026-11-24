package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountType
import io.github.hisham1404.kanakku.parser.Bank
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

/** Every value is made up. The fake DAOs are in Fakes.kt. */
class AccountRepositoryTest {
    private val accountDao = FakeAccountDao()
    private var cardChanges = 0
    private var failCardChange = false
    private val repository = AccountRepository(
        accounts = accountDao,
        cardCycles = FakeCardCycleDao(),
        now = { 7L },
        afterCardChange = {
            cardChanges++
            check(!failCardChange) { "the parse queue is unavailable" }
        },
    )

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
    fun `the card is saved even when looking again at the bills fails`() = runTest {
        failCardChange = true

        val id = repository.add("slice card", AccountType.CREDIT_CARD, Bank.SLICE, digits = null)

        assertEquals("slice card", accountDao.accounts.single { it.id == id }.name)
        assertEquals(1, cardChanges)
    }
}
