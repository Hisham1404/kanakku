package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.CategoryLayer
import io.github.hisham1404.kanakku.data.db.MessageSource
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.data.db.TxnKind
import io.github.hisham1404.kanakku.data.db.TxnSource
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.DateSource
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.ForeignAmount
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ParsedTransaction
import io.github.hisham1404.kanakku.parser.SmsOutcome
import io.github.hisham1404.kanakku.parser.TxnHint
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Every value is made up, in the shapes of the parser's fixtures. */
class TransactionWriterTest {
    private val writer = TransactionWriter(now = { 1_000L })

    private val message = RawMessageEntity(
        id = 7,
        sender = "AX-ICICIT-S",
        body = "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; ROHAN MEHRA credited. UPI:604512398765. " +
            "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000.",
        receivedAt = 1_795_000_000_000L,
        sentAt = 1_794_999_998_000L,
        subId = 1,
        source = MessageSource.LIVE,
        dedupeKey = "test-key",
    )

    private val debit = ParsedTransaction(
        instrument = Instrument.BANK_ACCOUNT,
        accountDigits = "512",
        amountPaise = 124_000,
        direction = Direction.DEBIT,
        channel = Channel.UPI,
        counterparty = "ROHAN MEHRA",
        vpa = "rohan.mehra@okexample",
        reference = "604512398765",
        date = LocalDate.of(2026, 11, 21),
        dateSource = DateSource.SMS_TEXT,
        balancePaise = 5_000_000,
        hints = setOf(TxnHint.AUTOPAY, TxnHint.COUNTERPARTY_IS_ACCOUNT),
    )

    private fun outcomeFor(txn: ParsedTransaction) = SmsOutcome.Recognised(
        bank = Bank.ICICI,
        templateSet = "icici-bank",
        template = "upi-debit",
        parserVersion = 2,
        message = BankMessage.Transaction(txn),
    )

    @Test
    fun `every fact on the row comes from the parser and the stored message`() {
        val row = writer.transactionFor(message, outcomeFor(debit), debit)

        assertEquals(7L, row.rawMessageId)
        assertEquals(TxnSource.SMS, row.source)
        assertEquals(Bank.ICICI, row.bank)
        assertEquals(Instrument.BANK_ACCOUNT, row.instrument)
        assertEquals("512", row.accountDigits)
        assertEquals(124_000L, row.amountPaise)
        assertEquals(Direction.DEBIT, row.direction)
        assertEquals(Channel.UPI, row.channel)
        assertEquals("ROHAN MEHRA", row.counterparty)
        assertEquals("rohan.mehra@okexample", row.vpa)
        assertEquals("604512398765", row.reference)
        assertEquals(setOf(TxnHint.AUTOPAY, TxnHint.COUNTERPARTY_IS_ACCOUNT), row.hints)
        assertEquals(LocalDate.of(2026, 11, 21), row.txnDate)
        assertEquals(message.receivedAt, row.receivedAt)
    }

    @Test
    fun `money out is spending and money in is income, both unsure and waiting for review`() {
        val spend = writer.transactionFor(message, outcomeFor(debit), debit)
        assertEquals(TxnKind.SPEND, spend.kind)

        val credit = debit.copy(direction = Direction.CREDIT, counterparty = "KAVYA REDDY", hints = emptySet())
        val income = writer.transactionFor(message, outcomeFor(credit), credit)
        assertEquals(TxnKind.INCOME, income.kind)

        listOf(spend, income).forEach { row ->
            assertFalse(row.kindSure)
            assertEquals("Not checked by the ledger yet", row.kindReason)
            assertTrue(row.needsReview)
        }
    }

    @Test
    fun `what the ledger decides later is left empty`() {
        val row = writer.transactionFor(message, outcomeFor(debit), debit)

        assertEquals(0L, row.id)
        assertNull(row.accountId)
        assertNull(row.merchantKey)
        assertNull(row.merchantName)
        assertNull(row.categoryKey)
        assertEquals(CategoryLayer.NONE, row.categoryLayer)
        assertNull(row.categoryScore)
        assertNull(row.linkedTxnId)
        assertFalse(row.derived)
        assertFalse(row.excluded)
        assertNull(row.note)
        assertEquals(1_000L, row.createdAt)
        assertEquals(1_000L, row.updatedAt)
    }

    @Test
    fun `a foreign spend with no rupee amount is kept at zero paise, flagged by its hint`() {
        val foreign = debit.copy(
            instrument = Instrument.CREDIT_CARD,
            accountDigits = "4001",
            amountPaise = 0,
            channel = Channel.CARD,
            counterparty = "STREAMBOX",
            vpa = null,
            reference = null,
            foreign = ForeignAmount("USD", 999),
            hints = setOf(TxnHint.FOREIGN_CURRENCY, TxnHint.INR_AMOUNT_MISSING),
        )
        val row = writer.transactionFor(message, outcomeFor(foreign), foreign)

        assertEquals(0L, row.amountPaise)
        assertTrue(TxnHint.INR_AMOUNT_MISSING in row.hints)
        assertTrue(row.needsReview)
    }
}
