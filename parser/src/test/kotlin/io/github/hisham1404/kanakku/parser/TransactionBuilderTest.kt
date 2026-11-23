package io.github.hisham1404.kanakku.parser

import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/** The shared rules in [TemplateSet.transaction] for zero and foreign amounts. */
class TransactionBuilderTest {

    /** A one-template set that reads "USD 12.50 | Rs. 1050.75 spent on card XX4321", the foreign part optional. */
    private object TestSet : TemplateSet(id = "test", bank = Bank.SLICE, version = 1) {
        override val templates = listOf(
            Template(
                "spend",
                """(?:(?<fcur>[A-Z]{3}) (?<famount>[\d.]+) \| )?Rs\. (?<amount>[\d.]+) spent on card XX(?<digits>\d{4})""",
            ) { f, sms -> transaction(f, sms, Instrument.CREDIT_CARD, Direction.DEBIT, Channel.CARD) },
        )
    }

    private fun read(text: String): BankMessage? =
        TestSet.recognise(Sms("XX-SLCBNK-S", text, Instant.parse("2026-11-21T06:30:00Z")))?.second

    private fun spend(amountPaise: Long, foreign: ForeignAmount?, hints: Set<TxnHint>) = BankMessage.Transaction(
        ParsedTransaction(
            instrument = Instrument.CREDIT_CARD,
            accountDigits = "4321",
            amountPaise = amountPaise,
            direction = Direction.DEBIT,
            channel = Channel.CARD,
            date = LocalDate.of(2026, 11, 21),
            dateSource = DateSource.RECEIVED_TIME,
            foreign = foreign,
            hints = hints,
        ),
    )

    @Test
    fun `rupee and foreign amounts are both kept`() {
        assertEquals(
            spend(105075, ForeignAmount("USD", 1250), setOf(TxnHint.FOREIGN_CURRENCY)),
            read("USD 12.50 | Rs. 1050.75 spent on card XX4321"),
        )
    }

    @Test
    fun `a rupee amount of 0 next to a foreign amount means the rupee amount is missing`() {
        assertEquals(
            spend(0, ForeignAmount("USD", 1250), setOf(TxnHint.FOREIGN_CURRENCY, TxnHint.INR_AMOUNT_MISSING)),
            read("USD 12.50 | Rs. 0.00 spent on card XX4321"),
        )
    }

    @Test
    fun `an alert for 0 rupees is a zero-amount notice`() {
        assertEquals(BankMessage.Notice(NoticeType.ZERO_AMOUNT, "4321", 0), read("Rs. 0.00 spent on card XX4321"))
    }

    @Test
    fun `an alert for 0 in both currencies is a zero-amount notice`() {
        assertEquals(BankMessage.Notice(NoticeType.ZERO_AMOUNT, "4321", 0), read("USD 0.00 | Rs. 0.00 spent on card XX4321"))
    }
}
