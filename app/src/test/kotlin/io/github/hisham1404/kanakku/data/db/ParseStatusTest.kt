package io.github.hisham1404.kanakku.data.db

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.DateSource
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.NoticeType
import io.github.hisham1404.kanakku.parser.ParsedTransaction
import io.github.hisham1404.kanakku.parser.SmsOutcome
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Every value here is made up. */
class ParseStatusTest {
    private fun recognised(message: BankMessage) =
        SmsOutcome.Recognised(Bank.ICICI, templateSet = "icici-bank", template = "test", parserVersion = 1, message = message)

    @Test
    fun `each kind of recognised message gets its own status`() {
        val txn = ParsedTransaction(
            instrument = Instrument.BANK_ACCOUNT,
            accountDigits = "512",
            amountPaise = 124_000,
            direction = Direction.DEBIT,
            channel = Channel.UPI,
            date = LocalDate.of(2026, 11, 21),
            dateSource = DateSource.SMS_TEXT,
        )
        assertEquals(ParseStatus.TRANSACTION, ParseStatus.of(recognised(BankMessage.Transaction(txn))))
        assertEquals(ParseStatus.NOTICE, ParseStatus.of(recognised(BankMessage.Notice(NoticeType.MANDATE))))
        assertEquals(
            ParseStatus.CARD_BILL,
            ParseStatus.of(recognised(BankMessage.CardBill("4001", 1_000_000, 50_000, LocalDate.of(2026, 12, 5)))),
        )
        assertEquals(
            ParseStatus.DECLINED,
            ParseStatus.of(recognised(BankMessage.Declined(Instrument.CREDIT_CARD, "4001", 45_000, reason = null))),
        )
    }

    @Test
    fun `unknown messages and adverts keep their own statuses`() {
        assertEquals(ParseStatus.UNKNOWN, ParseStatus.of(SmsOutcome.Unknown(Bank.SBI)))
        assertEquals(ParseStatus.UNKNOWN, ParseStatus.of(SmsOutcome.Unknown(bank = null)))
        assertEquals(ParseStatus.PROMOTION, ParseStatus.of(SmsOutcome.Promotion(Bank.SLICE)))
    }

    @Test
    fun `an OTP or a non-financial message has no status, because it must not be kept`() {
        assertNull(ParseStatus.of(SmsOutcome.Otp))
        assertNull(ParseStatus.of(SmsOutcome.NotFinancial))
    }
}
