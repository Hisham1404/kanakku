package io.github.hisham1404.kanakku.ui.settings

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.ui.model.AccountDraft
import io.github.hisham1404.kanakku.ui.model.AccountForm
import io.github.hisham1404.kanakku.ui.model.AccountsSource
import io.github.hisham1404.kanakku.ui.model.FakeAccountsSource
import io.github.hisham1404.kanakku.ui.model.NotAddedDigits
import io.github.hisham1404.kanakku.ui.model.NotAddedReason
import io.github.hisham1404.kanakku.ui.model.YourAccount
import io.github.hisham1404.kanakku.ui.model.addForm
import io.github.hisham1404.kanakku.ui.model.restoreTarget
import io.github.hisham1404.kanakku.ui.model.toForm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Settings > Accounts and cards (decisions 26, 41 and 43). Every value here is invented. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountsAndCardsTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val savings = YourAccount(
        id = 1,
        name = "ICICI savings",
        type = AccountType.BANK_ACCOUNT,
        bank = Bank.ICICI,
        digits = "7302",
        cardDigits = listOf("6064"),
        statementDay = null,
        dueDay = null,
        archived = false,
    )

    /** Accounts whose saves fail, as a full disk would. */
    private class FailingAccounts(private val fake: FakeAccountsSource) : AccountsSource by fake {
        override suspend fun add(account: AccountDraft): Long {
            error("disk full")
        }

        override suspend fun update(id: Long, account: AccountDraft) {
            error("disk full")
        }
    }

    @Test
    fun `a change keeps the bank and the debit cards the form has no field for`() = runTest {
        val source = FakeAccountsSource(listOf(savings))
        val viewModel = AccountsAndCardsViewModel(source, appScope = this)

        viewModel.startEditing(savings)
        viewModel.onFormChange(viewModel.form!!.copy(name = "Salary"))
        viewModel.save()
        advanceUntilIdle()

        val saved = source.accounts.first().single()
        assertEquals("Salary", saved.name)
        assertEquals(Bank.ICICI, saved.bank)
        assertEquals(listOf("6064"), saved.cardDigits)
        assertEquals("7302", saved.digits)
        assertNull(viewModel.form, "the form closes once saved")
    }

    @Test
    fun `a change that cannot be saved keeps the form with what you typed`() = runTest {
        val viewModel = AccountsAndCardsViewModel(FailingAccounts(FakeAccountsSource(listOf(savings))), appScope = this)

        viewModel.startEditing(savings)
        viewModel.onFormChange(viewModel.form!!.copy(name = "Salary"))
        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.saveFailed.value)
        assertEquals("Salary", viewModel.form?.name)
    }

    @Test
    fun `archive and restore keep the account`() = runTest {
        val source = FakeAccountsSource(listOf(savings))
        val viewModel = AccountsAndCardsViewModel(source, appScope = this)

        viewModel.startEditing(savings)
        viewModel.setArchived(true)
        advanceUntilIdle()
        assertTrue(source.accounts.first().single().archived)

        viewModel.restore(source.accounts.first().single())
        advanceUntilIdle()
        assertFalse(source.accounts.first().single().archived)
    }

    @Test
    fun `Save waits for what the accounts table takes`() {
        val card = AccountForm(name = "slice card", type = AccountType.CREDIT_CARD, bank = Bank.SLICE, digits = "6064", statementDay = "5", dueDay = "21")
        assertTrue(card.canSave)
        // 3 to 6 plain digits, or none.
        assertFalse(card.copy(digits = "64").canSave)
        assertFalse(card.copy(digits = "60a4").canSave)
        assertTrue(card.copy(digits = "").canSave)
        // Days from 1 to 31, or none.
        assertFalse(card.copy(dueDay = "32").canSave)
        assertFalse(card.copy(statementDay = "0").canSave)
        assertTrue(card.copy(statementDay = "").canSave)
        // A name, and a bank: SMS match an account at the same bank only.
        assertFalse(card.copy(name = " ").canSave)
        assertFalse(card.copy(bank = null).canSave)
        // A bank account has no statement or due day, so they do not hold Save up, and are not saved.
        val bank = card.copy(type = AccountType.BANK_ACCOUNT, dueDay = "32")
        assertTrue(bank.canSave)
        assertNull(bank.toDraft()?.dueDay)
    }

    @Test
    fun `Add on digits SMS named fills the form from them, a debit card as a bank account that has it`() {
        val card = NotAddedDigits(Bank.SLICE, Instrument.CREDIT_CARD, "6064", messages = 12, NotAddedReason.NEVER_ADDED).toForm()
        assertEquals(AccountType.CREDIT_CARD, card.type)
        assertEquals(Bank.SLICE, card.bank)
        assertEquals("6064", card.digits)
        assertTrue(card.canSave)

        val debit = NotAddedDigits(Bank.ICICI, Instrument.DEBIT_CARD, "9142", messages = 3, NotAddedReason.NO_SINGLE_BANK_ACCOUNT).toForm()
        assertEquals(AccountType.BANK_ACCOUNT, debit.type)
        assertEquals("", debit.digits)
        assertEquals(listOf("9142"), debit.toDraft()?.cardDigits)
    }

    @Test
    fun `Restore on archived digits brings the account back, Add on others opens the form`() = runTest {
        val source = FakeAccountsSource(listOf(savings.copy(archived = true)))
        val viewModel = AccountsAndCardsViewModel(source, appScope = this)

        viewModel.addOrRestore(NotAddedDigits(Bank.ICICI, Instrument.BANK_ACCOUNT, "7302", messages = 40, NotAddedReason.ARCHIVED))
        advanceUntilIdle()
        assertFalse(source.accounts.first().single().archived)
        assertNull(viewModel.form, "no form: the account is back as it was")

        viewModel.addOrRestore(NotAddedDigits(Bank.SLICE, Instrument.CREDIT_CARD, "6064", messages = 12, NotAddedReason.NEVER_ADDED))
        advanceUntilIdle()
        assertEquals("6064", viewModel.form?.digits)
        assertEquals(1, source.accounts.first().size, "Add only opens the form")
    }

    @Test
    fun `digits of an archived account bring it back instead of adding a second one`() {
        val archived = savings.copy(archived = true)
        val group = NotAddedDigits(Bank.ICICI, Instrument.BANK_ACCOUNT, "7302", messages = 40, NotAddedReason.ARCHIVED)
        assertEquals(archived, restoreTarget(group, listOf(archived)))
        // A debit card of the archived account too.
        assertEquals(archived, restoreTarget(group.copy(instrument = Instrument.DEBIT_CARD, digits = "6064"), listOf(archived)))
        assertNull(restoreTarget(group.copy(reason = NotAddedReason.NEVER_ADDED), listOf(archived)))
    }

    @Test
    fun `a debit card goes on your one bank account at its bank, and is a new account otherwise`() {
        val debit = NotAddedDigits(Bank.ICICI, Instrument.DEBIT_CARD, "9142", messages = 6, NotAddedReason.NEVER_ADDED)
        assertEquals(savings.toForm().copy(cardDigits = listOf("6064", "9142")), debit.addForm(listOf(savings)))
        // With two bank accounts there, or only an archived one, Kanakku cannot tell which has the card.
        val second = savings.copy(id = 2, name = "ICICI salary", digits = "1234", cardDigits = emptyList())
        assertEquals(debit.toForm(), debit.addForm(listOf(savings, second)))
        assertEquals(debit.toForm(), debit.addForm(listOf(savings.copy(archived = true))))
        // Other digits always get a new account's form.
        val card = NotAddedDigits(Bank.ICICI, Instrument.CREDIT_CARD, "4001", messages = 12, NotAddedReason.NEVER_ADDED)
        assertEquals(card.toForm(), card.addForm(listOf(savings)))
    }

    @Test
    fun `Add on a debit card opens your bank account with the card added, and Save keeps one account`() = runTest {
        val source = FakeAccountsSource(listOf(savings))
        val viewModel = AccountsAndCardsViewModel(source, appScope = this)

        viewModel.addOrRestore(NotAddedDigits(Bank.ICICI, Instrument.DEBIT_CARD, "9142", messages = 6, NotAddedReason.NEVER_ADDED))
        advanceUntilIdle()
        assertEquals(1L, viewModel.form?.id)
        assertEquals(listOf("6064", "9142"), viewModel.form?.cardDigits)

        viewModel.save()
        advanceUntilIdle()
        val saved = source.accounts.first().single()
        assertEquals("ICICI savings", saved.name)
        assertEquals(listOf("6064", "9142"), saved.cardDigits)
    }
}
