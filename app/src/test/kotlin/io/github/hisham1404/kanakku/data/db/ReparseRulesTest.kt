package io.github.hisham1404.kanakku.data.db

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals

/**
 * What survives when a bill SMS is parsed again: joinBill. Ledger rows parsed again are
 * LedgerWriterTest's. Every value is made up.
 */
class ReparseRulesTest {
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
