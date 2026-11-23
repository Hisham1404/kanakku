package io.github.hisham1404.kanakku.parser

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * All messages here are made up. Each names an amount and a word for money moving, so only the
 * account, or a UPI reference, decides.
 */
class TransactionLikenessTest {

    @Test
    fun `sees masked account digits however the bank writes them`() {
        listOf(
            "Rs 250.00 debited from your A/c XX1234 on 21-11-26 via UPI.",
            "Rs 250.00 debited from A/c X4001 on 21Nov26.",
            "Rs 250.00 debited from A/c.x4001 on 21Nov26.",
            // SBI glues the mask to "A/c".
            "Rs.2000 withdrawn at HILL ATM HB000123 from A/cX4001 on 21Nov26.",
            "Rs 250.00 spent on your card ending 4001.",
            // Masked with stars and no word for an account before it.
            "Rs 250.00 debited from **4001 on 21Nov26 via UPI.",
            // Stars glued to the word before them, from a bank Kanakku has no templates for.
            "Rs 2,000.00 debited from your Savings No**4001 on 21-11-26.",
            "Rs 2,000.00 debited from your AC**4001 on 21-11-26.",
        ).forEach { assertTrue(TransactionLikeness.looksLikeBankTransaction(it), it) }
    }

    @Test
    fun `does not take two digits or advert wording for an account`() {
        listOf(
            "Rs 250.00 debited from A/cXX12 on 21Nov26.",
            "Get a card with 5X cashback: Rs 250 credited on your first spend.",
        ).forEach { assertFalse(TransactionLikeness.looksLikeBankTransaction(it), it) }
    }

    @Test
    fun `a UPI payment with a 12-digit reference counts without an account`() {
        assertTrue(
            TransactionLikeness.looksLikeBankTransaction(
                "You have sent Rs.250.00 to KAVYA VERMA using Mango Pay app. UPI Reference: 604512398792",
            ),
        )
        listOf(
            // No "UPI".
            "Refund of Rs.1,250.00 for booking TRP1234 has been credited to your source account. Ref No 604512398793",
            // 11 or 13 digits are not a UPI reference.
            "You have sent Rs.250.00 to KAVYA VERMA via UPI. Ref 60451239879",
            "You have sent Rs.250.00 to KAVYA VERMA via UPI. Ref 6045123987921",
        ).forEach { assertFalse(TransactionLikeness.looksLikeBankTransaction(it), it) }
    }

    @Test
    fun `a money word glued to a garbled @ still counts`() {
        // SBI's "debited@SBI UPI" can arrive as "debitedàSBI UPI". On the phone, \b does not end
        // "debited" there, because "à" counts as a letter.
        assertTrue(TransactionLikeness.mentionsMoneyMoved("Rs45.0 debitedàSBI UPI to MANGO MART frm A/cX4001 on 02Jan26."))
    }
}
