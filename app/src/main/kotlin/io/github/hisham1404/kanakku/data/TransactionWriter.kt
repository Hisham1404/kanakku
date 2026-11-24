package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.CategoryLayer
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.data.db.TransactionEntity
import io.github.hisham1404.kanakku.data.db.TxnKind
import io.github.hisham1404.kanakku.data.db.TxnSource
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.ParsedTransaction
import io.github.hisham1404.kanakku.parser.SmsOutcome

/**
 * Turns one parsed transaction into a ledger row. A stand-in until the ledger exists: the step that
 * adds the ledger replaces this class, and nothing else in the parse step has to change.
 *
 * Every number and fact comes from the parser (CLAUDE.md rule 3): the amount, date, digits,
 * direction, channel, counterparty, UPI ID, reference and hints. What the ledger will decide later
 * is only a placeholder here:
 * - [TxnKind.SPEND] for money out and [TxnKind.INCOME] for money in, marked as not sure, with
 *   [KIND_REASON] as the reason. Self-transfers, card bill payments and refunds need the ledger
 *   (rule 6).
 * - No account, no merchant, no category and no link.
 * - The row waits in the review inbox.
 *
 * @param now the clock, in epoch milliseconds. Tests pass a fixed one.
 */
class TransactionWriter(private val now: () -> Long = System::currentTimeMillis) {

    /** The ledger row for [txn], read from the stored [message] that the parser [outcome] recognised. */
    fun transactionFor(message: RawMessageEntity, outcome: SmsOutcome.Recognised, txn: ParsedTransaction): TransactionEntity {
        val time = now()
        // `when` on an enum must name every value, so a new Direction would not build until it is handled here.
        val kind = when (txn.direction) {
            Direction.DEBIT -> TxnKind.SPEND
            Direction.CREDIT -> TxnKind.INCOME
        }
        return TransactionEntity(
            rawMessageId = message.id,
            source = TxnSource.SMS,
            accountId = null,
            bank = outcome.bank,
            instrument = txn.instrument,
            accountDigits = txn.accountDigits,
            amountPaise = txn.amountPaise,
            direction = txn.direction,
            kind = kind,
            kindReason = KIND_REASON,
            kindSure = false,
            channel = txn.channel,
            counterparty = txn.counterparty,
            vpa = txn.vpa,
            reference = txn.reference,
            hints = txn.hints,
            txnDate = txn.date,
            receivedAt = message.receivedAt,
            categoryKey = null,
            categoryLayer = CategoryLayer.NONE,
            needsReview = true,
            linkedTxnId = null,
            createdAt = time,
            updatedAt = time,
        )
    }

    companion object {
        /** Why the row has the kind it has, shown on the detail screen until the ledger decides. */
        const val KIND_REASON = "Not checked by the ledger yet"
    }
}
