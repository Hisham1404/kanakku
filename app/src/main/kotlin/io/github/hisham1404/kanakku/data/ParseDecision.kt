package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.CardCycleEntity
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.SmsOutcome
import io.github.hisham1404.kanakku.parser.ledger.SmsTransaction
import java.time.Instant

/**
 * What one parse of a stored SMS changes in the database. Deciding is pure (no database, no
 * Android), so every case can be tested on the laptop; ParseRunner then saves the decision.
 */
sealed interface ParseDecision {
    /**
     * The message was already parsed this way: same status, same template set, same version.
     * Nothing changes, so a message parsed twice by accident keeps its ledger row and your edits.
     */
    data object Unchanged : ParseDecision

    /**
     * This message must not be kept (CLAUDE.md rule 5): the parser reads it as an OTP or as not a
     * financial message at all, or it comes from a bank header that sends only OTPs. The message
     * goes, with anything read from it.
     */
    data object Forget : ParseDecision

    /**
     * Record [status] and the parser that decided it, with what the message reports: LedgerWriter
     * puts [transaction] in the ledger, and the card statement read from the message earlier, if
     * any, is replaced by [cardCycle].
     *
     * @property transaction the transaction the parser read, for [ParseStatus.TRANSACTION] only.
     *   Every number in it is the parser's (CLAUDE.md rule 3).
     * @property cardCycle the card statement, for [ParseStatus.CARD_BILL] when its card is known.
     */
    data class Save(
        val status: ParseStatus,
        val parserSet: String?,
        val parserVersion: Int?,
        val transaction: SmsTransaction? = null,
        val cardCycle: CardCycleEntity? = null,
    ) : ParseDecision

    companion object {
        /**
         * Decides what the parser's [outcome] for the stored [message] changes.
         *
         * Notices, declined payments, adverts and messages no template understood only record their
         * status; [ParseStatus.UNKNOWN] messages are the unknown queue. A transaction goes to the
         * ledger, with the time the message was received, and a card bill gets a statement when
         * [CardMatcher] finds its card in [accounts].
         *
         * A message waiting for its first parse ([ParseStatus.PENDING]) is always saved. To make a
         * parsed message be read again by the same parser version, set it back to PENDING.
         */
        fun of(
            message: RawMessageEntity,
            outcome: SmsOutcome,
            accounts: List<AccountEntity>,
        ): ParseDecision {
            // The store gate keeps these out; this also clears any stored before the gate did.
            if (RawMessageGate.isOtpOnlySender(message.sender)) return Forget
            val status = ParseStatus.of(outcome) ?: return Forget
            // You said it holds no money (decision 19): a newer parser does not undo that. An OTP
            // verdict, just above, still deletes it.
            if (message.parseStatus == ParseStatus.NOT_MONEY) return Unchanged
            // `as?` is a cast that gives null instead of failing, so these are null unless a template recognised it.
            val recognised = outcome as? SmsOutcome.Recognised
            val parserSet = recognised?.templateSet
            val parserVersion = recognised?.parserVersion

            val sameAsBefore = message.parseStatus != ParseStatus.PENDING &&
                message.parseStatus == status &&
                message.parserSet == parserSet &&
                message.parserVersion == parserVersion
            if (sameAsBefore) return Unchanged

            // An advert, or a message no template understood: only its status is recorded.
            if (recognised == null) return Save(status, parserSet = null, parserVersion = null)

            val transaction = (recognised.message as? BankMessage.Transaction)?.let { found ->
                SmsTransaction(message.id, recognised.bank, found.txn, Instant.ofEpochMilli(message.receivedAt))
            }
            val cardCycle = (recognised.message as? BankMessage.CardBill)?.let { bill ->
                CardMatcher.cardFor(recognised.bank, bill.accountDigits, accounts)?.let { card -> cardCycleFor(message, card, bill) }
            }
            return Save(status, parserSet, parserVersion, transaction, cardCycle)
        }

        /**
         * The card statement for [bill] on [card]. Every value comes from the bill SMS (CLAUDE.md
         * rule 3), and a bill SMS gives no statement date, so that stays empty.
         */
        private fun cardCycleFor(message: RawMessageEntity, card: AccountEntity, bill: BankMessage.CardBill) = CardCycleEntity(
            accountId = card.id,
            statementDate = null,
            totalDuePaise = bill.totalDuePaise,
            minDuePaise = bill.minimumDuePaise,
            dueDate = bill.dueDate,
            rawMessageId = message.id,
        )
    }
}
