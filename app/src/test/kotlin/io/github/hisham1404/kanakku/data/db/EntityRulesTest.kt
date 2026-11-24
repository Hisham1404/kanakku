package io.github.hisham1404.kanakku.data.db

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.categories.MemoryKeyType
import io.github.hisham1404.kanakku.parser.categories.RuleField
import io.github.hisham1404.kanakku.parser.categories.RuleMatch
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.ReviewReason
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/** The rules each entity checks when it is made. Every value is made up. */
class EntityRulesTest {
    private fun account(type: AccountType = AccountType.BANK_ACCOUNT, bank: Bank? = Bank.ICICI, digits: String? = "512") =
        AccountEntity(name = "ICICI savings", type = type, bank = bank, digits = digits, createdAt = 0)

    private fun smsTxn(rawMessageId: Long? = 1, source: TxnSource = TxnSource.SMS, amountPaise: Long = 124_000) =
        TransactionEntity(
            rawMessageId = rawMessageId,
            source = source,
            bank = Bank.ICICI,
            instrument = Instrument.BANK_ACCOUNT,
            accountDigits = "512",
            amountPaise = amountPaise,
            direction = Direction.DEBIT,
            kind = Kind.SPEND,
            kindReason = "A payment to a person",
            kindSure = true,
            channel = Channel.UPI,
            counterparty = "ROHAN MEHRA",
            vpa = "rohan@okexample",
            txnDate = LocalDate.of(2026, 11, 21),
            receivedAt = 0,
            createdAt = 0,
            updatedAt = 0,
        )

    @Test
    fun `account digits are 3 to 6 ASCII digits`() {
        listOf("512", "4001", "123456").forEach { assertEquals(it, account(digits = it).digits) }
        listOf("12", "1234567", "12a4", "", "४००१").forEach { digits ->
            assertFailsWith<IllegalArgumentException>(digits) { account(digits = digits) }
        }
        assertEquals(null, account(digits = null).digits)
    }

    @Test
    fun `cash has no bank and no digits`() {
        account(type = AccountType.CASH, bank = null, digits = null)
        assertFailsWith<IllegalArgumentException> { account(type = AccountType.CASH, bank = null, digits = "512") }
        assertFailsWith<IllegalArgumentException> { account(type = AccountType.CASH, bank = Bank.SBI, digits = null) }
    }

    @Test
    fun `statement and due days are days of a month`() {
        AccountEntity(name = "Card", type = AccountType.CREDIT_CARD, bank = Bank.ICICI, digits = "4001", statementDay = 1, dueDay = 31, createdAt = 0)
        assertFailsWith<IllegalArgumentException> {
            AccountEntity(name = "Card", type = AccountType.CREDIT_CARD, bank = Bank.ICICI, digits = "4001", statementDay = 0, createdAt = 0)
        }
        assertFailsWith<IllegalArgumentException> {
            AccountEntity(name = "Card", type = AccountType.CREDIT_CARD, bank = Bank.ICICI, digits = "4001", dueDay = 32, createdAt = 0)
        }
    }

    @Test
    fun `debit card digits follow the same rule`() {
        AccountCardEntity(accountId = 1, digits = "4001")
        assertFailsWith<IllegalArgumentException> { AccountCardEntity(accountId = 1, digits = "40") }
    }

    @Test
    fun `an SMS transaction keeps its raw message and a manual one has none`() {
        smsTxn()
        smsTxn(rawMessageId = null, source = TxnSource.MANUAL)
        assertFailsWith<IllegalArgumentException> { smsTxn(rawMessageId = null, source = TxnSource.SMS) }
        assertFailsWith<IllegalArgumentException> { smsTxn(rawMessageId = 1, source = TxnSource.MANUAL) }
    }

    @Test
    fun `amounts are never negative`() {
        smsTxn(amountPaise = 0)
        assertFailsWith<IllegalArgumentException> { smsTxn(amountPaise = -100) }
    }

    @Test
    fun `a row waits for review exactly when it has a reason to`() {
        smsTxn().copy(reviewReasons = setOf(ReviewReason.CATEGORY), needsReview = true)
        assertFailsWith<IllegalArgumentException> { smsTxn().copy(reviewReasons = setOf(ReviewReason.CATEGORY), needsReview = false) }
        assertFailsWith<IllegalArgumentException> { smsTxn().copy(needsReview = true) }
    }

    @Test
    fun `a row is linked by hand or unlinked by hand, never both`() {
        smsTxn().copy(handLinkedId = 7)
        smsTxn().copy(handUnlinked = true)
        assertFailsWith<IllegalArgumentException> { smsTxn().copy(handLinkedId = 7, handUnlinked = true) }
    }

    @Test
    fun `printing an entity shows no SMS text, amount, name, UPI ID or digits`() {
        val printed = listOf(
            smsTxn().toString(),
            account().toString(),
            AccountCardEntity(accountId = 1, digits = "4001").toString(),
            RawMessageEntity(
                sender = "AX-ICICIT-S",
                body = "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; ROHAN MEHRA credited.",
                receivedAt = 0,
                sentAt = null,
                subId = null,
                source = MessageSource.LIVE,
                dedupeKey = "k",
            ).toString(),
            CardCycleEntity(
                accountId = 1,
                statementDate = LocalDate.of(2026, 11, 15),
                totalDuePaise = 1_000_000,
                minDuePaise = 50_000,
                dueDate = LocalDate.of(2026, 12, 5),
                rawMessageId = 1,
            ).toString(),
            MerchantMemoryEntity(
                keyType = MemoryKeyType.VPA,
                key = "rohan@okexample",
                givenKey = "rohan@okexample",
                categoryKey = "people",
                labelledOn = LocalDate.of(2026, 11, 21),
                updatedAt = 0,
            ).toString(),
            RuleEntity(field = RuleField.COUNTERPARTY, match = RuleMatch.EQUALS, pattern = "ROHAN MEHRA", categoryKey = "people", createdAt = 0).toString(),
        ).joinToString(" ")
        listOf("124000", "1,240", "1000000", "50000", "ROHAN", "okexample", "512", "4001", "ICICIT", "debited").forEach { secret ->
            assertFalse(secret in printed, "toString() printed $secret")
        }
    }
}
