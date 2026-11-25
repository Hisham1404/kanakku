package io.github.hisham1404.kanakku.parser.ledger

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Channel
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.parser.ParsedTransaction
import io.github.hisham1404.kanakku.parser.TxnHint
import java.time.Instant
import java.time.LocalDate

/**
 * One row of the ledger, as the matching, pairing, duplicate and spendline rules see it. The app
 * stores the same fields in its transactions table.
 *
 * @property id the row's id in the app's database.
 * @property rawSmsId the raw SMS the row came from (CLAUDE.md rule 4: keep the evidence). A derived
 *   row shares the SMS of the row it was derived from. Null only for a row you entered by hand, such
 *   as a cash spend from Quick add ([isManual], decisions 20 and 42), which has no SMS.
 * @property bank the bank or issuer that sent the SMS; null only for rows entered by hand.
 * @property accountId the account the row belongs to, or null when no account matched. Such a row
 *   is kept with the digits its SMS printed, so a rebuild matches it once you add the account.
 * @property accountType the type of that account, or null with no account.
 * @property accountDigits the account or card digits as the SMS printed them, if any.
 * @property amountPaise the amount in paise, never negative; [direction] says which way it went.
 * @property date the transaction's day in IST.
 * @property receivedAt when the phone received the SMS.
 * @property reference the UPI reference, RRN, UTR or transaction number, if any.
 * @property counterparty the merchant, person or narration as the SMS wrote it.
 * @property vpa the other side's UPI ID, if the SMS gave it.
 * @property linkedId the row on the other side (the transactions table's linked_txn_id), for each
 *   [PairType]: a transfer between your accounts, a card bill payment and the card's credit, an ATM
 *   withdrawal and its reversal, or a failed payment and the money that came back for it. Also the
 *   card side that [deriveCardLeg] makes for a bank credit, and that bank credit.
 * @property derived true for a row Kanakku made itself because no SMS reports that side, such as
 *   the card side of slice's refund sweep (see [deriveCardLeg]).
 * @property excluded true when the pipeline set the row aside: a sure duplicate alert, or a row kept
 *   set aside ([LedgerRow.keptAside]). What you said by hand is not in it: whether a row counts is
 *   [counts], which reads both.
 * @property balancePaise the account balance the SMS printed after this money moved, if any.
 * @property availableLimitPaise the card's available limit the SMS printed after this money
 *   moved, if any. With [balancePaise] it tells two equal payments apart (see [findDuplicate]).
 * @property instrument where the SMS says the money moved: a bank account, a debit card or a
 *   credit card. A derived card row has [Instrument.CREDIT_CARD]. Null only for rows entered by
 *   hand. [LedgerPipeline] needs it to match a row's account again when a duplicate alert fills in
 *   its digits.
 */
data class LedgerEntry(
    val id: Long,
    val rawSmsId: Long?,
    val bank: Bank?,
    val accountId: Long?,
    val accountType: AccountType?,
    val accountDigits: String?,
    val amountPaise: Long,
    val direction: Direction,
    val kind: Kind,
    val date: LocalDate,
    val receivedAt: Instant,
    val channel: Channel = Channel.OTHER,
    val reference: String? = null,
    val counterparty: String? = null,
    val vpa: String? = null,
    val hints: Set<TxnHint> = emptySet(),
    val linkedId: Long? = null,
    val derived: Boolean = false,
    val excluded: Boolean = false,
    val balancePaise: Long? = null,
    val availableLimitPaise: Long? = null,
    val instrument: Instrument? = null,
) {
    init {
        require(amountPaise >= 0) { "An amount is never negative; the direction says which way it went" }
    }

    /**
     * True for a row you entered by hand, which has no SMS: the pipeline never takes it as a
     * duplicate, as the row a duplicate repeats or as one side of a pair, and a rebuild keeps it as
     * it is, with what you set on it (decision 42). A property with a getter, like a JavaScript
     * getter: it is worked out each time from [rawSmsId] and is not stored.
     */
    val isManual: Boolean get() = rawSmsId == null

    // A companion object holds what belongs to the class rather than to one row, like a static
    // method in a JavaScript class: call it as LedgerEntry.fromParsed(...).
    companion object {
        /**
         * A new row for a parsed transaction, from [bank]'s SMS number [rawSmsId] received at
         * [receivedAt], in [account] (or none) with the [kind] that [resolveKind] chose. A blank
         * reference is stored as null.
         */
        fun fromParsed(
            id: Long,
            rawSmsId: Long,
            bank: Bank,
            txn: ParsedTransaction,
            receivedAt: Instant,
            account: Account?,
            kind: Kind,
        ): LedgerEntry = LedgerEntry(
            id = id,
            rawSmsId = rawSmsId,
            bank = bank,
            accountId = account?.id,
            accountType = account?.type,
            accountDigits = txn.accountDigits,
            amountPaise = txn.amountPaise,
            direction = txn.direction,
            kind = kind,
            date = txn.date,
            receivedAt = receivedAt,
            channel = txn.channel,
            reference = txn.reference?.trim()?.takeIf { it.isNotEmpty() },
            counterparty = txn.counterparty,
            vpa = txn.vpa,
            hints = txn.hints,
            balancePaise = txn.balancePaise,
            availableLimitPaise = txn.availableLimitPaise,
            instrument = txn.instrument,
        )
    }
}
