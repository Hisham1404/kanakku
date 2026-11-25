package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ledger.Account
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.DigitsNotFound
import io.github.hisham1404.kanakku.parser.ledger.InferredAccounts
import io.github.hisham1404.kanakku.parser.ledger.JoinedCard
import io.github.hisham1404.kanakku.parser.ledger.NotFoundReason
import io.github.hisham1404.kanakku.ui.model.NotAddedDigits
import io.github.hisham1404.kanakku.ui.model.NotAddedReason
import org.junit.Test
import kotlin.test.assertEquals

/** The digits SMS named that are not one of your accounts (decision 43). Every digit is made up. */
class NotAddedTest {
    private val savings = Account(id = 1, name = "Savings", bank = Bank.ICICI, type = AccountType.BANK_ACCOUNT, digits = "1234")
    private val card = Account(id = 2, name = "Card", bank = Bank.ICICI, type = AccountType.CREDIT_CARD, digits = "9876")

    private val found = InferredAccounts(
        accounts = listOf(savings, card),
        seenIn = mapOf(1L to 40, 2L to 12),
        notFound = listOf(
            DigitsNotFound(Bank.SBI, Instrument.BANK_ACCOUNT, "5550", transactions = 3, reason = NotFoundReason.SEEN_TOO_RARELY),
            DigitsNotFound(Bank.SBI, Instrument.DEBIT_CARD, "4321", transactions = 7, reason = NotFoundReason.NO_SINGLE_BANK_ACCOUNT),
        ),
    )

    @Test
    fun `with no accounts added, every group is listed with its count and reason, most messages first`() {
        assertEquals(
            listOf(
                NotAddedDigits(Bank.ICICI, Instrument.BANK_ACCOUNT, "1234", 40, NotAddedReason.NEVER_ADDED),
                NotAddedDigits(Bank.ICICI, Instrument.CREDIT_CARD, "9876", 12, NotAddedReason.NEVER_ADDED),
                NotAddedDigits(Bank.SBI, Instrument.DEBIT_CARD, "4321", 7, NotAddedReason.NO_SINGLE_BANK_ACCOUNT),
                NotAddedDigits(Bank.SBI, Instrument.BANK_ACCOUNT, "5550", 3, NotAddedReason.SEEN_TOO_RARELY),
            ),
            notAddedDigits(found, yours = emptyList()),
        )
    }

    @Test
    fun `digits an account you use has on file are not listed, even in a longer form`() {
        val yours = listOf(
            savings.copy(id = 10, digits = "001234"),
            card.copy(id = 11),
            Account(id = 12, name = "SBI savings", bank = Bank.SBI, type = AccountType.BANK_ACCOUNT, digits = "5550", cardDigits = listOf("4321")),
        )
        assertEquals(emptyList(), notAddedDigits(found, yours))
    }

    @Test
    fun `digits only an archived account has say it was archived`() {
        val yours = listOf(savings.copy(id = 10, archived = true), card.copy(id = 11))
        assertEquals(
            listOf(NotAddedReason.ARCHIVED, NotAddedReason.NO_SINGLE_BANK_ACCOUNT, NotAddedReason.SEEN_TOO_RARELY),
            notAddedDigits(found, yours).map { it.reason },
        )
    }

    @Test
    fun `the same digits at another bank or on another kind of account are not yours`() {
        val yours = listOf(
            savings.copy(id = 10, bank = Bank.SBI),
            Account(id = 11, name = "Card", bank = Bank.ICICI, type = AccountType.BANK_ACCOUNT, digits = "9876"),
        )
        assertEquals(listOf("1234", "9876", "4321", "5550"), notAddedDigits(found, yours).map { it.digits })
    }

    // The scan joined debit card 7788, named in 6 transactions, to the savings account it found.
    private val withCard = found.copy(
        accounts = listOf(savings.copy(cardDigits = listOf("7788")), card),
        joinedCards = listOf(JoinedCard(accountId = 1, digits = "7788", transactions = 6)),
    )

    @Test
    fun `a debit card the scan joined to an account you have is listed until that account has it`() {
        val yours = listOf(savings.copy(id = 10), card.copy(id = 11))
        assertEquals(
            listOf(NotAddedDigits(Bank.ICICI, Instrument.DEBIT_CARD, "7788", 6, NotAddedReason.NEVER_ADDED)),
            notAddedDigits(withCard, yours).filter { it.bank == Bank.ICICI },
        )

        val withTheCard = listOf(savings.copy(id = 10, cardDigits = listOf("7788")), card.copy(id = 11))
        assertEquals(emptyList(), notAddedDigits(withCard, withTheCard).filter { it.bank == Bank.ICICI })
    }

    @Test
    fun `while the account a debit card joined is not yours, only the account is listed`() {
        assertEquals(listOf("1234", "9876", "4321", "5550"), notAddedDigits(withCard, yours = emptyList()).map { it.digits })

        val archived = listOf(savings.copy(id = 10, archived = true), card.copy(id = 11))
        assertEquals(
            listOf(NotAddedDigits(Bank.ICICI, Instrument.BANK_ACCOUNT, "1234", 40, NotAddedReason.ARCHIVED)),
            notAddedDigits(withCard, archived).filter { it.bank == Bank.ICICI },
        )
    }
}
