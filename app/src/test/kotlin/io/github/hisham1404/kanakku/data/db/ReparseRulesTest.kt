package io.github.hisham1404.kanakku.data.db

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.TxnHint
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** What survives when a message is parsed again: reparsedRow and joinBill. Every value is made up. */
class ReparseRulesTest {
    private val existing = TransactionEntity(
        id = 9,
        rawMessageId = 1,
        source = TxnSource.SMS,
        accountId = 4,
        bank = Bank.ICICI,
        instrument = Instrument.BANK_ACCOUNT,
        accountDigits = "512",
        amountPaise = 12_400,
        direction = Direction.DEBIT,
        kind = TxnKind.SPEND,
        kindReason = "Not checked by the ledger yet",
        kindSure = false,
        channel = Channel.UPI,
        counterparty = "ROHAN MEHRA",
        vpa = "rohan@okexample",
        reference = "604512398765",
        txnDate = LocalDate.of(2026, 11, 21),
        receivedAt = 1_000,
        merchantKey = "rohan mehra",
        categoryKey = "food",
        categoryLayer = CategoryLayer.MANUAL,
        needsReview = false,
        linkedTxnId = 12,
        excluded = true,
        note = "lunch",
        createdAt = 100,
        updatedAt = 100,
    )

    /** The row a newer parser makes from the same SMS: new values, and none of your edits. */
    private val fresh = TransactionEntity(
        rawMessageId = 1,
        source = TxnSource.SMS,
        bank = Bank.ICICI,
        instrument = Instrument.BANK_ACCOUNT,
        accountDigits = "512",
        amountPaise = 124_000,
        direction = Direction.CREDIT,
        kind = TxnKind.INCOME,
        kindReason = "Not checked by the ledger yet",
        channel = Channel.UPI,
        counterparty = "ROHAN MEHRA",
        vpa = "rohan@okexample",
        reference = "604512398765",
        hints = setOf(TxnHint.REFUND),
        txnDate = LocalDate.of(2026, 11, 22),
        receivedAt = 1_000,
        needsReview = true,
        createdAt = 500,
        updatedAt = 500,
    )

    @Test
    fun `a row parsed again takes the parser's values and keeps everything you and the ledger decided`() {
        val row = reparsedRow(existing, fresh)

        assertEquals(124_000L, row.amountPaise)
        assertEquals(Direction.CREDIT, row.direction)
        assertEquals(setOf(TxnHint.REFUND), row.hints)
        assertEquals(LocalDate.of(2026, 11, 22), row.txnDate)
        // The kind was only a placeholder, so it follows the new direction.
        assertEquals(TxnKind.INCOME, row.kind)

        assertEquals(9L, row.id)
        assertEquals(4L, row.accountId)
        assertEquals("food", row.categoryKey)
        assertEquals(CategoryLayer.MANUAL, row.categoryLayer)
        assertEquals(false, row.needsReview)
        assertEquals(12L, row.linkedTxnId)
        assertEquals(true, row.excluded)
        assertEquals("lunch", row.note)
        assertEquals("rohan mehra", row.merchantKey)
        assertEquals(100L, row.createdAt)
        assertEquals(500L, row.updatedAt)
    }

    @Test
    fun `a kind the ledger is sure of stays`() {
        val settled = existing.copy(kind = TxnKind.SELF_TRANSFER, kindReason = "Both sides found", kindSure = true)

        val row = reparsedRow(settled, fresh)

        assertEquals(TxnKind.SELF_TRANSFER, row.kind)
        assertEquals("Both sides found", row.kindReason)
        assertEquals(true, row.kindSure)
    }

    @Test
    fun `when the parser read nothing new, the row comes back as it was`() {
        val same = fresh.copy(amountPaise = existing.amountPaise, direction = existing.direction, kind = existing.kind, hints = existing.hints, txnDate = existing.txnDate)
        assertSame(existing, reparsedRow(existing, same))
    }

    private val statement = CardCycleEntity(
        id = 2,
        accountId = 5,
        statementDate = null,
        totalDuePaise = 500_000,
        minDuePaise = null,
        dueDate = LocalDate.of(2026, 12, 5),
        paidOn = LocalDate.of(2026, 12, 1),
        rawMessageId = 8,
    )
    private val bill = statement.copy(id = 0, totalDuePaise = 1_234_500, minDuePaise = 62_000, paidOn = null, rawMessageId = 7)

    @Test
    fun `an earlier bill becomes the evidence and its amounts come first`() {
        assertEquals(
            statement.copy(rawMessageId = 7, totalDuePaise = 1_234_500, minDuePaise = 62_000),
            joinBill(statement, bill, billIsEvidence = true),
        )
    }

    @Test
    fun `a later bill only fills in what the statement lacks`() {
        assertEquals(statement.copy(minDuePaise = 62_000), joinBill(statement, bill, billIsEvidence = false))
    }

    @Test
    fun `a statement you typed in keeps your amounts and takes the bill as its evidence`() {
        val typed = statement.copy(rawMessageId = null)
        assertEquals(typed.copy(rawMessageId = 7, minDuePaise = 62_000), joinBill(typed, bill, billIsEvidence = false))
    }
}
