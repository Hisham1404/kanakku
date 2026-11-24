package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Instrument

/**
 * The card side of money moved from one of your credit cards into a bank account, which no SMS
 * reports, and the bank row linked to it. [LedgerPipeline] makes it: [cardDebit] becomes a second
 * row for the same SMS, and [bankCredit] is the SMS's own row with its new link.
 */
data class DerivedCardLeg(val cardDebit: LedgerEntry, val bankCredit: LedgerEntry)

/**
 * Makes the missing card side of a bank credit that came from one of your credit cards (template
 * review note 3). slice moves a card refund into the savings account, and only the savings side
 * gets an SMS: "received in savings a/c ... from credit card ending xx4001". Without the card side
 * the card's balance and bill would be wrong.
 *
 * It applies when [bankCredit] is a bank account credit that [decision] made a
 * [Kind.SELF_TRANSFER] by rule g against one of your credit cards, the credit is not yet linked,
 * and no card-side debit among [recent] pairs with it (see [findPair]). The new row is a debit on
 * that card with the same amount, date, arrival time and raw SMS as the bank credit, the same
 * reference and channel, kind [Kind.SELF_TRANSFER] and `derived = true`, linked both ways with the
 * bank credit. The bank credit stays a self-transfer, never income. [newId] is the id the app gives
 * the new row. Returns null when the rule does not apply.
 */
fun deriveCardLeg(
    bankCredit: LedgerEntry,
    decision: KindDecision,
    recent: List<LedgerEntry>,
    context: LedgerContext,
    newId: Long,
): DerivedCardLeg? {
    val card = decision.ownAccount ?: return null
    if (decision.rule != KindRule.OWN_ACCOUNT || card.type != AccountType.CREDIT_CARD) return null
    val isOpenBankCredit = bankCredit.accountType == AccountType.BANK_ACCOUNT &&
        bankCredit.direction == Direction.CREDIT &&
        bankCredit.kind == Kind.SELF_TRANSFER &&
        bankCredit.linkedId == null &&
        !bankCredit.excluded
    if (!isOpenBankCredit) return null
    val cardDebits = recent.filter { it.accountId == card.id && it.direction == Direction.DEBIT }
    if (findPair(bankCredit, cardDebits, context) != null) return null

    val cardDebit = LedgerEntry(
        id = newId,
        rawSmsId = bankCredit.rawSmsId,
        bank = card.bank,
        accountId = card.id,
        accountType = AccountType.CREDIT_CARD,
        accountDigits = card.digits,
        amountPaise = bankCredit.amountPaise,
        direction = Direction.DEBIT,
        kind = Kind.SELF_TRANSFER,
        date = bankCredit.date,
        receivedAt = bankCredit.receivedAt,
        channel = bankCredit.channel,
        reference = bankCredit.reference,
        linkedId = bankCredit.id,
        derived = true,
        instrument = Instrument.CREDIT_CARD,
    )
    return DerivedCardLeg(cardDebit, bankCredit.copy(linkedId = newId))
}
