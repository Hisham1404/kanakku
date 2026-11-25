package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.CardCycleEntity
import io.github.hisham1404.kanakku.data.db.MessageSource
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.DateSource
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.NoticeType
import io.github.hisham1404.kanakku.parser.ParsedTransaction
import io.github.hisham1404.kanakku.parser.SmsOutcome
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.SmsTransaction
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Every value is made up. The texts do not matter here: each test hands over the parser's verdict directly. */
class ParseDecisionTest {
    private val pending = RawMessageEntity(
        id = 11,
        sender = "AD-ICICIT-S",
        body = "made-up text; the verdict below is what counts",
        receivedAt = 1_795_000_000_000L,
        sentAt = null,
        subId = null,
        source = MessageSource.INBOX_SCAN,
        dedupeKey = "test-key",
    )

    private val iciciCard = AccountEntity(
        id = 3,
        name = "ICICI card",
        type = AccountType.CREDIT_CARD,
        bank = Bank.ICICI,
        digits = "4001",
        createdAt = 0,
    )

    private val txn = ParsedTransaction(
        instrument = Instrument.BANK_ACCOUNT,
        accountDigits = "512",
        amountPaise = 124_000,
        direction = Direction.DEBIT,
        channel = Channel.UPI,
        counterparty = "ROHAN MEHRA",
        reference = "604512398765",
        date = LocalDate.of(2026, 11, 21),
        dateSource = DateSource.SMS_TEXT,
    )
    private val bill = BankMessage.CardBill(
        accountDigits = "4001",
        totalDuePaise = 1_234_500,
        minimumDuePaise = 62_000,
        dueDate = LocalDate.of(2026, 12, 2),
    )

    private fun recognised(message: BankMessage, set: String = "icici-bank", version: Int = 2) =
        SmsOutcome.Recognised(Bank.ICICI, templateSet = set, template = "test", parserVersion = version, message = message)

    private fun decide(outcome: SmsOutcome, message: RawMessageEntity = pending, accounts: List<AccountEntity> = listOf(iciciCard)) =
        ParseDecision.of(message, outcome, accounts)

    @Test
    fun `an OTP or a message that is not financial is forgotten`() {
        assertEquals(ParseDecision.Forget, decide(SmsOutcome.Otp))
        assertEquals(ParseDecision.Forget, decide(SmsOutcome.NotFinancial))
    }

    @Test
    fun `a stored message from a header that sends only OTPs is forgotten, whatever the parser made of it`() {
        val fromOtpHeader = pending.copy(sender = "VM-SBIOTP-S", parseStatus = ParseStatus.UNKNOWN, parsedAt = 500)
        assertEquals(ParseDecision.Forget, decide(SmsOutcome.Unknown(Bank.SBI), message = fromOtpHeader))
        assertEquals(ParseDecision.Forget, decide(SmsOutcome.Unknown(Bank.ICICI), message = pending.copy(sender = "JX-ICICIO-S")))
    }

    @Test
    fun `adverts and messages no template understood only record their status`() {
        assertEquals(ParseDecision.Save(ParseStatus.PROMOTION, null, null), decide(SmsOutcome.Promotion(Bank.ICICI)))
        assertEquals(ParseDecision.Save(ParseStatus.UNKNOWN, null, null), decide(SmsOutcome.Unknown(Bank.ICICI)))
        assertEquals(ParseDecision.Save(ParseStatus.UNKNOWN, null, null), decide(SmsOutcome.Unknown(bank = null)))
    }

    @Test
    fun `notices and declined payments record their status and the parser, with no rows`() {
        assertEquals(
            ParseDecision.Save(ParseStatus.NOTICE, "icici-card", 2),
            decide(recognised(BankMessage.Notice(NoticeType.EMI_CONVERSION, "4001", 2_400_000), set = "icici-card")),
        )
        assertEquals(
            ParseDecision.Save(ParseStatus.DECLINED, "icici-bank", 2),
            decide(recognised(BankMessage.Declined(Instrument.DEBIT_CARD, "7788", 150_000, "incorrect PIN"))),
        )
    }

    @Test
    fun `a transaction goes to the ledger with its message and the time it was received`() {
        val outcome = recognised(BankMessage.Transaction(txn))
        val decision = assertIs<ParseDecision.Save>(decide(outcome))

        assertEquals(ParseStatus.TRANSACTION, decision.status)
        assertEquals("icici-bank", decision.parserSet)
        assertEquals(2, decision.parserVersion)
        assertEquals(SmsTransaction(11, Bank.ICICI, txn, Instant.ofEpochMilli(1_795_000_000_000L)), decision.transaction)
        assertNull(decision.cardCycle)
    }

    @Test
    fun `a card bill for a known card gets a statement with the bill's values`() {
        val decision = assertIs<ParseDecision.Save>(decide(recognised(bill, set = "icici-card")))

        assertEquals(ParseStatus.CARD_BILL, decision.status)
        assertNull(decision.transaction)
        val expected = CardCycleEntity(
            accountId = 3,
            statementDate = null,
            totalDuePaise = 1_234_500,
            minDuePaise = 62_000,
            dueDate = LocalDate.of(2026, 12, 2),
            rawMessageId = 11,
        )
        assertEquals(expected, assertNotNull(decision.cardCycle))
    }

    @Test
    fun `a card bill for a card you have not added only records its status`() {
        val decision = assertIs<ParseDecision.Save>(decide(recognised(bill, set = "icici-card"), accounts = emptyList()))
        assertEquals(ParseStatus.CARD_BILL, decision.status)
        assertNull(decision.cardCycle)
    }

    @Test
    fun `a message you marked not money stays so whatever a newer parser reads, but an OTP verdict still forgets it`() {
        val notMoney = pending.copy(parseStatus = ParseStatus.NOT_MONEY, parsedAt = 500)
        assertEquals(ParseDecision.Unchanged, decide(recognised(BankMessage.Transaction(txn)), message = notMoney))
        assertEquals(ParseDecision.Unchanged, decide(SmsOutcome.Unknown(Bank.ICICI), message = notMoney))
        assertEquals(ParseDecision.Forget, decide(SmsOutcome.Otp, message = notMoney))
    }

    @Test
    fun `a message already parsed the same way is left unchanged`() {
        val parsed = pending.copy(parseStatus = ParseStatus.TRANSACTION, parserSet = "icici-bank", parserVersion = 2, parsedAt = 500)
        assertEquals(ParseDecision.Unchanged, decide(recognised(BankMessage.Transaction(txn)), message = parsed))

        val unknown = pending.copy(parseStatus = ParseStatus.UNKNOWN, parsedAt = 500)
        assertEquals(ParseDecision.Unchanged, decide(SmsOutcome.Unknown(Bank.ICICI), message = unknown))
    }

    @Test
    fun `a newer parser version, or a different verdict, is saved again`() {
        val olderVersion = pending.copy(parseStatus = ParseStatus.TRANSACTION, parserSet = "icici-bank", parserVersion = 1, parsedAt = 500)
        assertIs<ParseDecision.Save>(decide(recognised(BankMessage.Transaction(txn)), message = olderVersion))

        val wasUnknown = pending.copy(parseStatus = ParseStatus.UNKNOWN, parsedAt = 500)
        val nowRecognised = assertIs<ParseDecision.Save>(decide(recognised(BankMessage.Transaction(txn)), message = wasUnknown))
        assertEquals(ParseStatus.TRANSACTION, nowRecognised.status)
    }

    @Test
    fun `a message set back to pending is always saved`() {
        val reset = pending.copy(parseStatus = ParseStatus.PENDING, parserSet = "icici-bank", parserVersion = 2, parsedAt = 500)
        assertIs<ParseDecision.Save>(decide(recognised(BankMessage.Transaction(txn)), message = reset))
    }
}
