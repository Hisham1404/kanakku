package io.github.hisham1404.kanakku.parser

import io.github.hisham1404.kanakku.parser.templates.TemplateSets

/**
 * Decides what one SMS is. The steps, in order:
 *
 * 1. An OTP or verification code, from any sender, is [SmsOutcome.Otp] and is never stored.
 * 2. A sender that is not one of our banks is [SmsOutcome.NotFinancial], unless the text
 *    clearly reports money moving in an account, which makes it [SmsOutcome.Unknown].
 * 3. Each template set for that bank tries the message in turn.
 * 4. Anything left is an advert ([SmsOutcome.Promotion]) or goes to the unknown queue. A message
 *    that names an amount and uses a word for money moving, such as "debited" or "sent", always
 *    goes to the unknown queue, even when it also has advert wording such as "click" or "offer"
 *    (CLAUDE.md rule 5: lose nothing). It need not name an account: many alerts, such as
 *    Federal Bank's UPI alerts, do not.
 *
 * Parsing is pure: no clock, no database, no Android. The same SMS always gives the same result.
 */
class SmsParser(private val sets: List<TemplateSet> = TemplateSets.all) {

    fun parse(sms: Sms): SmsOutcome {
        if (OtpDetector.isOtp(sms.text)) return SmsOutcome.Otp

        val bank = SenderIds.bankOf(sms.sender)
        if (bank == null) {
            val looksLikeMoney = !SenderIds.isPhoneNumber(sms.sender) &&
                TransactionLikeness.looksLikeBankTransaction(sms.text)
            return if (looksLikeMoney) SmsOutcome.Unknown(bank = null) else SmsOutcome.NotFinancial
        }

        for (set in sets) {
            if (set.bank != bank) continue
            val (template, message) = set.recognise(sms) ?: continue
            return SmsOutcome.Recognised(bank, set.id, template.name, set.version, message)
        }

        val advert = PromotionDetector.isPromotion(sms) && !TransactionLikeness.mentionsMoneyMoved(sms.text)
        return if (advert) SmsOutcome.Promotion(bank) else SmsOutcome.Unknown(bank)
    }

    /**
     * The version of each template set, keyed by its id, and the OTP detector's, keyed by
     * [OtpDetector.VERSION_KEY]. The app reads a stored message again when the set that recognised
     * it has a new version, and every stored message no template recognised when any version here
     * changes. The detector runs before every set, so when its version changes the app reads every
     * stored message again, whichever set recognised it. (`+` with a pair gives a copy of the map
     * with one more entry.)
     */
    fun versions(): Map<String, Int> =
        sets.associate { it.id to it.version } + (OtpDetector.VERSION_KEY to OtpDetector.VERSION)
}
