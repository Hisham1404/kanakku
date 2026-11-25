package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.parser.TxnHint
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.ByHand
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.LedgerEntry
import io.github.hisham1404.kanakku.parser.ledger.LedgerRow
import io.github.hisham1404.kanakku.parser.ledger.LeftOut
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The screens' ledger model: what counts and what lists show (decision 40), how a row's amount
 * looks, its category line, its payee and its date. Every row here is invented.
 */
class LedgerModelTest {

    /** ₹500, the amount of every row here. */
    private val amount = 50_000L

    /** In for income and refunds, out for every other kind. */
    private fun usualDirection(kind: Kind): Direction = when (kind) {
        Kind.INCOME, Kind.REFUND -> Direction.CREDIT
        Kind.SPEND, Kind.FEE, Kind.CASH_WITHDRAWAL, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT -> Direction.DEBIT
    }

    /**
     * A row of [kind] for ₹500, read from an SMS that came on 10 November 2026 at 9:14 am.
     *
     * @param direction which way the money went. The side of a transfer that received it is a
     * credit.
     */
    private fun row(
        kind: Kind,
        id: Long = 1,
        byHand: ByHand = ByHand.NONE,
        excluded: Boolean = false,
        notAdded: Boolean = false,
        hints: Set<TxnHint> = emptySet(),
        linkedId: Long? = null,
        direction: Direction = usualDirection(kind),
    ): LedgerRow {
        val entry = LedgerEntry(
            id = id,
            rawSmsId = id,
            bank = null,
            accountId = 1,
            accountType = AccountType.BANK_ACCOUNT,
            accountDigits = "7302",
            amountPaise = amount,
            direction = direction,
            kind = kind,
            date = LocalDate.of(2026, 11, 10),
            receivedAt = LocalDateTime.of(2026, 11, 10, 9, 14).atZone(IST).toInstant(),
            hints = hints,
            linkedId = linkedId,
            excluded = excluded,
        )
        return LedgerRow(entry, "Invented", kindSure = true, byHand = byHand, notAdded = notAdded)
    }

    /** [row] as the screens read it, counted as the ledger counts it. */
    private fun transaction(row: LedgerRow, countCashWithdrawals: Boolean = true) = LedgerTransaction(
        id = row.entry.id,
        dateTime = rowDateTime(row.entry),
        title = "Nimbus Stores",
        kind = row.entry.kind,
        category = null,
        amountPaise = row.entry.amountPaise,
        accountLabel = "ICICI ••7302",
        counting = counting(row, linked = null, countCashWithdrawals = countCashWithdrawals),
    )

    @Test
    fun aSpendAddsItsAmountAndARefundTakesItOff() {
        assertEquals(
            Counting(leftOut = null, showsInLists = true, spendPaise = amount, leftOutByYouPaise = 0),
            counting(row(Kind.SPEND), linked = null, countCashWithdrawals = true),
        )
        val refund = counting(row(Kind.REFUND), linked = null, countCashWithdrawals = true)
        assertEquals(-amount, refund.spendPaise)
        assertTrue(refund.countsInSpend)
        val income = counting(row(Kind.INCOME), linked = null, countCashWithdrawals = true)
        assertTrue(income.counts)
        assertFalse(income.countsInSpend)
    }

    @Test
    fun cashIsSpendWhileTheSettingIsOnOrWhenYouCountedIt() {
        assertEquals(amount, counting(row(Kind.CASH_WITHDRAWAL), null, countCashWithdrawals = true).spendPaise)
        val settingOff = counting(row(Kind.CASH_WITHDRAWAL), null, countCashWithdrawals = false)
        assertTrue(settingOff.counts)
        assertFalse(settingOff.countsInSpend)
        val countedByYou = row(Kind.CASH_WITHDRAWAL, byHand = ByHand(counted = true))
        assertEquals(amount, counting(countedByYou, null, countCashWithdrawals = false).spendPaise)
    }

    @Test
    fun whatYouLeftOutKeepsWhatItWouldHaveAdded() {
        val spend = counting(row(Kind.SPEND, byHand = ByHand(counted = false)), null, countCashWithdrawals = true)
        assertEquals(LeftOut.BY_YOU, spend.leftOut)
        assertTrue(spend.showsInLists)
        assertEquals(0L, spend.spendPaise)
        assertEquals(amount, spend.leftOutByYouPaise)
        // A refund you left out would have taken its amount off.
        val refund = counting(row(Kind.REFUND, byHand = ByHand(counted = false)), null, countCashWithdrawals = true)
        assertEquals(-amount, refund.leftOutByYouPaise)
        // Cash while the setting is off would have added nothing anyway.
        val cash = counting(row(Kind.CASH_WITHDRAWAL, byHand = ByHand(counted = false)), null, countCashWithdrawals = false)
        assertEquals(0L, cash.leftOutByYouPaise)
    }

    @Test
    fun aSureDuplicateCountsNowhereAndNoListShowsIt() {
        assertEquals(
            Counting(LeftOut.DUPLICATE, showsInLists = false, spendPaise = 0, leftOutByYouPaise = 0),
            counting(row(Kind.SPEND, excluded = true), null, countCashWithdrawals = true),
        )
    }

    @Test
    fun aRowWhoseAccountIsNotAddedShowsButCountsNowhere() {
        assertEquals(
            Counting(LeftOut.NOT_ADDED, showsInLists = true, spendPaise = 0, leftOutByYouPaise = 0),
            counting(row(Kind.SPEND, notAdded = true), null, countCashWithdrawals = true),
        )
    }

    @Test
    fun anAmountWithNoRupeeValueAddsNothingToSpend() {
        val hints = setOf(TxnHint.FOREIGN_CURRENCY, TxnHint.INR_AMOUNT_MISSING)
        val foreign = counting(row(Kind.SPEND, hints = hints), null, countCashWithdrawals = true)
        assertNull(foreign.leftOut)
        assertEquals(0L, foreign.spendPaise)
        assertFalse(foreign.countsInSpend)
    }

    @Test
    fun moneyBackForASelfTransferIsNotSpend() {
        val transfer = row(Kind.SELF_TRANSFER, id = 1)
        val moneyBack = row(Kind.REFUND, id = 2, linkedId = 1)
        assertEquals(0L, counting(moneyBack, linked = transfer, countCashWithdrawals = true).spendPaise)
        assertEquals(-amount, counting(moneyBack, linked = null, countCashWithdrawals = true).spendPaise)
    }

    @Test
    fun moneyThatIsNotSpendAddsToNotCountedOnlyWhileItCounts() {
        fun notSpendOf(ledgerRow: LedgerRow) = counting(ledgerRow, linked = null, countCashWithdrawals = true).notSpendPaise
        // Income adds its amount to Insights' "Not counted in spend"; a spend adds nothing there.
        assertEquals(amount, notSpendOf(row(Kind.INCOME)))
        assertEquals(0L, notSpendOf(row(Kind.SPEND)))
        // A row that counts nowhere adds nothing either: income on an account you have not added
        // (decision 26), a transfer set aside as a sure duplicate, a card bill you left out.
        assertEquals(0L, notSpendOf(row(Kind.INCOME, notAdded = true)))
        assertEquals(0L, notSpendOf(row(Kind.SELF_TRANSFER, excluded = true)))
        assertEquals(0L, notSpendOf(row(Kind.CARD_PAYMENT, byHand = ByHand(counted = false))))
        // Nor does an amount with no rupee value.
        val noRupees = setOf(TxnHint.FOREIGN_CURRENCY, TxnHint.INR_AMOUNT_MISSING)
        assertEquals(0L, notSpendOf(row(Kind.INVESTMENT, hints = noRupees)))
    }

    @Test
    fun aTransferBetweenYourAccountsAddsItsAmountOnceOnTheSideThatSentIt() {
        val sent = row(Kind.SELF_TRANSFER, id = 1, linkedId = 2)
        val received = row(Kind.SELF_TRANSFER, id = 2, linkedId = 1, direction = Direction.CREDIT)
        fun notSpendOf(side: LedgerRow, otherSide: LedgerRow) =
            counting(side, linked = otherSide, countCashWithdrawals = true).notSpendPaise
        // Both sides are rows, but the money moved once: the debit adds it, the credit nothing.
        assertEquals(amount, notSpendOf(sent, received))
        assertEquals(0L, notSpendOf(received, sent))
        // A credit whose account is not added adds nothing, and the debit still counts the move.
        val receivedNotAdded = received.copy(notAdded = true)
        assertEquals(0L, notSpendOf(receivedNotAdded, sent))
        assertEquals(amount, notSpendOf(sent, receivedNotAdded))
        // When the debit counts nowhere, here because its account is not added, the credit counts
        // the move instead.
        val sentNotAdded = sent.copy(notAdded = true)
        assertEquals(0L, notSpendOf(sentNotAdded, received))
        assertEquals(amount, notSpendOf(received, sentNotAdded))
    }

    @Test
    fun aCreditLinkedToADebitOfAnotherKindAddsItsOwnAmount() {
        // A transfer out of savings, linked to a card's "payment received" that is a card bill,
        // as when you set one side's kind by hand. Insights lists the two kinds on rows of their
        // own, so each side adds its amount to its own row.
        val transfer = row(Kind.SELF_TRANSFER, id = 1, linkedId = 2)
        val cardBill = row(Kind.CARD_PAYMENT, id = 2, linkedId = 1, direction = Direction.CREDIT)
        assertEquals(amount, counting(transfer, linked = cardBill, countCashWithdrawals = true).notSpendPaise)
        assertEquals(amount, counting(cardBill, linked = transfer, countCashWithdrawals = true).notSpendPaise)
    }

    @Test
    fun feesAndCashShowAsMoneyOutWhileTheyCountInSpend() {
        assertEquals(DisplayAmount.Rupees(amount, AmountKind.Out), transaction(row(Kind.FEE)).displayAmount())
        assertEquals(DisplayAmount.Rupees(amount, AmountKind.Out), transaction(row(Kind.CASH_WITHDRAWAL)).displayAmount())
        assertEquals(
            DisplayAmount.Rupees(amount, AmountKind.NotSpend),
            transaction(row(Kind.CASH_WITHDRAWAL), countCashWithdrawals = false).displayAmount(),
        )
    }

    @Test
    fun aRowThatCountsNowhereLooksLikeMoneyThatIsNotSpend() {
        assertEquals(DisplayAmount.Rupees(amount, AmountKind.In), transaction(row(Kind.REFUND)).displayAmount())
        assertEquals(DisplayAmount.Rupees(amount, AmountKind.In), transaction(row(Kind.INCOME)).displayAmount())
        assertEquals(DisplayAmount.Rupees(amount, AmountKind.NotSpend), transaction(row(Kind.CARD_PAYMENT)).displayAmount())
        assertEquals(
            DisplayAmount.Rupees(amount, AmountKind.NotSpend),
            transaction(row(Kind.SPEND, byHand = ByHand(counted = false))).displayAmount(),
        )
        assertEquals(
            DisplayAmount.Rupees(amount, AmountKind.NotSpend),
            transaction(row(Kind.INCOME, notAdded = true)).displayAmount(),
        )
    }

    @Test
    fun theCategoryLineNamesTheCategoryUncategorisedOrTheKind() {
        val groceries = category(Categories.GROCERIES)
        assertEquals(CategoryLabel.Named(groceries), categoryLabel(Kind.SPEND, groceries))
        for (kind in listOf(Kind.SPEND, Kind.REFUND, Kind.FEE, Kind.CASH_WITHDRAWAL)) {
            assertEquals(CategoryLabel.Uncategorised, categoryLabel(kind, null), "$kind")
        }
        for (kind in listOf(Kind.INCOME, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT)) {
            assertEquals(CategoryLabel.OfKind(kind), categoryLabel(kind, null), "$kind")
        }
    }

    @Test
    fun aPayeeIsItsMerchantKeyElseItsUpiIdElseNone() {
        assertEquals("RIVERSIDE CAFE", payeeKey("RIVERSIDE CAFE", null, Channel.CARD))
        // The name comes first even when a UPI ID comes with it.
        assertEquals("RIVERSIDE CAFE", payeeKey("RIVERSIDE CAFE", "riversidecafe@okexample", Channel.UPI))
        // A mobile number names no one, so the UPI ID itself is the payee.
        assertEquals("9000000000@okexample", payeeKey(null, "9000000000@okexample", Channel.UPI))
        // An ATM withdrawal names no payee at all: it is a question of its own.
        assertNull(payeeKey(null, null, Channel.ATM))
    }

    @Test
    fun aRowHappensOnItsTransactionDateAtTheTimeItsSmsCame() {
        // The SMS came at 12:20 am on 10 November, for a payment the bank dated 9 November. In UTC it
        // came at 6:50 pm on the 9th, so the time must be read in India's zone.
        val entry = row(Kind.SPEND).entry.copy(
            date = LocalDate.of(2026, 11, 9),
            receivedAt = LocalDateTime.of(2026, 11, 10, 0, 20).atZone(IST).toInstant(),
        )
        assertEquals(LocalDateTime.of(2026, 11, 9, 0, 20), rowDateTime(entry))
    }
}
