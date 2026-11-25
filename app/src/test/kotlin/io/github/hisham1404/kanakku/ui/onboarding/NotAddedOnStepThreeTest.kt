package io.github.hisham1404.kanakku.ui.onboarding

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.ui.model.FakeAccountsSource
import io.github.hisham1404.kanakku.ui.model.FakeInboxReader
import io.github.hisham1404.kanakku.ui.model.NotAddedDigits
import io.github.hisham1404.kanakku.ui.model.NotAddedReason
import io.github.hisham1404.kanakku.ui.model.YourAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

/**
 * Step 3 lists the digits SMS named that are not one of your accounts, each with Add (decision
 * 43). Every value here is invented.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NotAddedOnStepThreeTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val sliceCard = NotAddedDigits(Bank.SLICE, Instrument.CREDIT_CARD, "6064", messages = 4, NotAddedReason.SEEN_TOO_RARELY)

    @Test
    fun `step 3 shows the digits not added, and Add makes them one of your accounts`() = runTest {
        val accounts = FakeAccountsSource(notAdded = listOf(sliceCard))
        val viewModel = NameAccountsViewModel(FakeInboxReader(backgroundScope), accounts, appScope = this)
        backgroundScope.launch { viewModel.notAdded.collect {} }
        advanceUntilIdle()
        assertEquals(listOf(sliceCard), viewModel.notAdded.value)

        viewModel.add(sliceCard)
        advanceUntilIdle()

        val added = accounts.accounts.first().single()
        assertEquals(AccountType.CREDIT_CARD, added.type)
        assertEquals(Bank.SLICE, added.bank)
        assertEquals("6064", added.digits)
    }

    @Test
    fun `Add on an archived account's digits brings that account back`() = runTest {
        val archived = YourAccount(1, "slice card", AccountType.CREDIT_CARD, Bank.SLICE, "6064", emptyList(), 5, 21, archived = true)
        val accounts = FakeAccountsSource(listOf(archived), listOf(sliceCard.copy(reason = NotAddedReason.ARCHIVED)))
        val viewModel = NameAccountsViewModel(FakeInboxReader(backgroundScope), accounts, appScope = this)

        viewModel.add(sliceCard.copy(reason = NotAddedReason.ARCHIVED))
        advanceUntilIdle()

        val list = accounts.accounts.first()
        assertEquals(1, list.size)
        assertFalse(list.single().archived)
    }

    @Test
    fun `Add on a debit card puts it on your one bank account at that bank`() = runTest {
        val savings = YourAccount(1, "ICICI savings", AccountType.BANK_ACCOUNT, Bank.ICICI, "7302", listOf("6064"), null, null, archived = false)
        val accounts = FakeAccountsSource(listOf(savings))
        val viewModel = NameAccountsViewModel(FakeInboxReader(backgroundScope), accounts, appScope = this)

        viewModel.add(NotAddedDigits(Bank.ICICI, Instrument.DEBIT_CARD, "9142", messages = 6, NotAddedReason.NEVER_ADDED))
        advanceUntilIdle()

        val saved = accounts.accounts.first().single()
        assertEquals("ICICI savings", saved.name)
        assertEquals(listOf("6064", "9142"), saved.cardDigits)
    }
}
