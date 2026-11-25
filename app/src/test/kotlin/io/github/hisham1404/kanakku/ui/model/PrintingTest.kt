package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import org.junit.Test
import java.time.LocalDateTime
import kotlin.test.assertEquals

/**
 * The screens' models listed below print no SMS text, amount, name, UPI ID or digits, like the
 * database's entities (EntityRulesTest), so a stray log line cannot leak them. Every value is made
 * up.
 */
class PrintingTest {
    @Test
    fun `printing what a screen holds shows no SMS text, amount, name, UPI ID or digits`() {
        val sms = OriginalSms(
            sender = "AX-ICICIT-S",
            receivedAt = LocalDateTime.of(2026, 11, 21, 10, 0),
            body = "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; ROHAN MEHRA credited.",
            templateName = "icici-bank",
            templateVersion = 3,
        )
        val transaction = waitingSpend(1, "rohan@okexample").copy(title = "ROHAN MEHRA", amountPaise = 124_000, sms = sms)
        val held = listOf(
            sms,
            transaction,
            UnknownMessage(1, sms.sender, sms.receivedAt, sms.body),
            UnknownMessageRow(1, sms.sender, "Today, 10:00 am", sms.body, kept = false),
            YourAccount(1, "ROHAN MEHRA savings", AccountType.BANK_ACCOUNT, Bank.ICICI, "512", listOf("4001"), null, null, archived = false),
            AccountDraft("ROHAN MEHRA savings", AccountType.BANK_ACCOUNT, Bank.ICICI, "512", listOf("4001")),
            NotAddedDigits(Bank.ICICI, Instrument.DEBIT_CARD, "4001", messages = 7, NotAddedReason.NEVER_ADDED),
            ReviewItem(transaction, details = "Today, 10:00 am, ICICI ••512, UPI", suggestion = null, smsTimeText = "21 Nov, 10:00 am"),
            AccountForm(id = 1, name = "ROHAN MEHRA savings", bank = Bank.ICICI, digits = "512", cardDigits = listOf("4001")),
            FoundAccount(1, AccountKind.Bank, "ICICI Bank Savings ••512", "ROHAN MEHRA savings"),
        )
        val secrets = listOf("124000", "1,240", "ROHAN", "okexample", "512", "4001", "ICICIT", "debited")
        // Every leak, with the class that printed it, so one run names them all.
        val leaks = held.flatMap { value ->
            val printed = value.toString()
            secrets.filter { it in printed }.map { secret -> "${value.javaClass.simpleName} printed $secret" }
        }
        assertEquals(emptyList(), leaks)
    }
}
