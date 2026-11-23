package io.github.hisham1404.kanakku.parser

import java.time.LocalDate

/**
 * What the parser decided about one SMS. The app stores only [Recognised] and [Unknown]
 * messages. [Otp] messages are never stored (CLAUDE.md rule 5).
 *
 * A sealed interface is Kotlin's closed set of cases: a `when` over it must handle every
 * case, so adding a new outcome makes the compiler point at every place that must change.
 */
sealed interface SmsOutcome {
    /** Not from a bank or card issuer, and does not look like one. Not stored. */
    data object NotFinancial : SmsOutcome

    /** A one-time password or verification code, from any sender. Never stored. */
    data object Otp : SmsOutcome

    /** An advert from a bank. Not stored. */
    data class Promotion(val bank: Bank?) : SmsOutcome

    /** A template understood the message. */
    data class Recognised(
        val bank: Bank,
        val templateSet: String,
        val template: String,
        val parserVersion: Int,
        val message: BankMessage,
    ) : SmsOutcome

    /**
     * From one of our banks, or shaped like a bank transaction, but no template understood it.
     * It goes to the unknown queue so nothing is lost.
     */
    data class Unknown(val bank: Bank?) : SmsOutcome
}

/** The kinds of bank message a template can recognise. */
sealed interface BankMessage {
    /** Money moved. This becomes a ledger transaction. */
    data class Transaction(val txn: ParsedTransaction) : BankMessage

    /** A payment that failed or was declined. No money moved. */
    data class Declined(
        val instrument: Instrument,
        val accountDigits: String?,
        val amountPaise: Long?,
        val reason: String?,
    ) : BankMessage

    /** A card statement or a payment-due reminder. Used later for the card centre. */
    data class CardBill(
        val accountDigits: String?,
        val totalDuePaise: Long?,
        val minimumDuePaise: Long?,
        val dueDate: LocalDate?,
    ) : BankMessage

    /**
     * A bank message about money that is not itself a transaction: an autopay mandate being
     * set up, a collect request, an EMI conversion, a card setting change, a balance notice.
     */
    data class Notice(
        val type: NoticeType,
        val accountDigits: String? = null,
        val amountPaise: Long? = null,
    ) : BankMessage
}

enum class NoticeType {
    /** An autopay or UPI mandate created, changed, revoked or about to run */
    MANDATE,
    /** Someone asked you for money; nothing moved yet */
    COLLECT_REQUEST,
    /** A card purchase turned into EMIs */
    EMI_CONVERSION,
    /** Card limits, usage settings, PIN, activation, blocking */
    CARD_SETTINGS,
    /** Account opening, KYC, nominee, app registration and other service messages */
    ACCOUNT_SERVICE,
    /** Balance or limit information without a transaction */
    BALANCE,
    /** Money moved in an account Kanakku does not track, such as an old Federal Bank account */
    UNTRACKED_ACCOUNT,
    /** An alert for ₹0, usually a merchant checking a card or a mandate. No money moved. */
    ZERO_AMOUNT,
    /** Anything else the bank sends that is not an advert */
    OTHER,
}
