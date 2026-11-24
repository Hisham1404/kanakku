package io.github.hisham1404.kanakku.parser.categories

import io.github.hisham1404.kanakku.parser.Channel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MerchantCleaningTest {

    // Merchant keys

    @Test
    fun `processor prefixes, legal suffixes, cities and country codes are stripped`() {
        assertEquals("RIVERSIDE CAFE", merchantKey("PAY*RIVERSIDE CAFE PVT LTD PUNE IN"))
        assertEquals("RIVERSIDE CAFE", merchantKey("RAZ*Riverside Cafe Private Limited"))
        assertEquals("NIMBUS CLOUD", merchantKey("VSI*NIMBUS CLOUD LLP SG"))
        assertEquals("MANGO MART", merchantKey("POS MANGO MART LIMI"))
    }

    @Test
    fun `payment words and titles are stripped from the start`() {
        assertEquals("ROHAN MEHRA", merchantKey("MR ROHAN MEHRA"))
        assertEquals("ROHAN MEHRA", merchantKey("UPI-TO ROHAN MEHRA"))
        assertEquals("KAVYA REDDY", merchantKey("NEFT KAVYA REDDY"))
    }

    @Test
    fun `a city is stripped, also when written as two words`() {
        assertEquals("MANGO MART", merchantKey("MANGO MART PUNE"))
        assertEquals("MANGO MART", merchantKey("MANGO MART NEW DELHI"))
        assertEquals("RIVERSIDE CAFE", merchantKey("RIVERSIDE CAFE NAVI MUMBAI IND"))
    }

    @Test
    fun `a place stays when too little of the name would be left`() {
        assertEquals("SKY INDIA", merchantKey("SKY INDIA"))
        assertEquals("MANGO", merchantKey("MANGO OF INDIA"))
        assertEquals("PUNE", merchantKey("PUNE"))
    }

    @Test
    fun `references, masked accounts and digits are dropped`() {
        assertEquals("ROHAN MEHRA", merchantKey("ROHAN MEHRA XX0001"))
        assertEquals("MANGO MART", merchantKey("MANGO2MART 000000000001"))
        assertNull(merchantKey("000000000001"))
    }

    @Test
    fun `a narration keeps the part that holds the name`() {
        assertEquals("ROHAN MEHRA", merchantKey("UPI/DR/000000000001/ROHAN MEHRA/XYZB"))
    }

    @Test
    fun `a short name keeps its place in a UPI narration, however long the bank code after it`() {
        assertEquals("OYO", merchantKey("UPI/DR/000000000001/OYO/XYZB"))
        assertEquals("ANU", merchantKey("UPI/CR/000000000002/ANU/XYZB"))
    }

    @Test
    fun `an IMPS narration keeps the name after the remark`() {
        assertEquals("KAVYA", merchantKey("MMT/IMPS/604512398803/PAYMENT/KAVYA"))
        assertEquals("ROHAN MEHRA", merchantKey("MMT/IMPS/604512398803/FUND TRANSFER/ROHAN MEHRA"))
    }

    @Test
    fun `an empty or digits-only name slot in a UPI narration gives no key`() {
        // The bank code at the end must not stand in for the missing name.
        assertNull(merchantKey("UPI/DR/000000000003/9000000000/OKEX"))
        assertNull(merchantKey("UPI/DR/000000000004//OKEX"))
    }

    @Test
    fun `a stray letter after the reference keeps the name's place`() {
        // Some phones show a letter such as "à" glued to the reference.
        assertEquals("MANGO", merchantKey("UPI/DR/000000000001à/MANGO/OKEXAMPLE"))
    }

    @Test
    fun `a part that only says what happened to a payment names no payee`() {
        // SBI's narration for a returned UPI payment. Every reversal would otherwise share the key REVERSAL.
        assertNull(merchantKey("UPI/000000000005/REVERSAL"))
        assertNull(merchantKey("REFUND"))
        assertEquals("REVERSE ATM WDL", merchantKey("REVERSE ATM WDL"))
    }

    @Test
    fun `a place stays when only business words would be left`() {
        // Here the city is the name: HOTEL alone would be the key of every hotel.
        assertEquals("HOTEL SURAT", merchantKey("HOTEL SURAT"))
        assertEquals("CAFE MUMBAI", merchantKey("CAFE MUMBAI"))
        assertEquals("MANGO CAFE", merchantKey("MANGO CAFE PUNE"))
    }

    @Test
    fun `a country code after one word stays, unless the payment was by card or autopay`() {
        // On a UPI payment, a word and a code such as DE may be a person whose surname is also a
        // country code. Card statements print the code after a merchant's name.
        val upi = cleanMerchant("NIMBUS DE", null, Channel.UPI)
        assertEquals("NIMBUS DE", upi.key)
        assertTrue(upi.isPerson)
        assertEquals("NIMBUS", cleanMerchant("NIMBUS DE", null, Channel.CARD).key)
        assertEquals("NIMBUS", cleanMerchant("NIMBUS DE", null, Channel.AUTOPAY).key)
        assertEquals("NIMBUS", merchantKey("NIMBUS DE"))
    }

    @Test
    fun `a UPI ID inside a name loses its handle`() {
        assertEquals("RIVERSIDECAFE", merchantKey("riversidecafe@okexample"))
        assertEquals("ROHAN MEHRA", merchantKey("rohan.mehra@okexample"))
    }

    @Test
    fun `apostrophes are dropped and letters outside A to Z split words`() {
        assertEquals("KAVYAS BAKERY", merchantKey("Kavya's Bakery"))
        assertEquals("RIVERSIDE CAFE", merchantKey("नमस्ते RIVERSIDE-CAFE"))
    }

    @Test
    fun `nothing usable gives no key`() {
        assertNull(merchantKey(null))
        assertNull(merchantKey(""))
        assertNull(merchantKey("   "))
        assertNull(merchantKey("UPI"))
        assertNull(merchantKey("*** / ---"))
    }

    // Whole payees

    @Test
    fun `a counterparty gives the key and the display name`() {
        val merchant = cleanMerchant("PAY*RIVERSIDE CAFE PVT LTD PUNE IN", null)
        assertEquals("RIVERSIDE CAFE", merchant.key)
        assertEquals("Riverside Cafe", merchant.displayName)
        assertNull(merchant.upiId)
        assertFalse(merchant.isPerson)
    }

    @Test
    fun `a UPI ID is split at the at sign and its handle ignored`() {
        val merchant = cleanMerchant(null, "riversidecafe@okexample")
        assertEquals("RIVERSIDECAFE", merchant.key)
        assertEquals("riversidecafe@okexample", merchant.upiId)
        assertFalse(merchant.isPerson)
    }

    @Test
    fun `the UPI ID is kept in lower case`() {
        assertEquals("rohan.mehra@okexample", cleanMerchant(null, " Rohan.Mehra@OKEXAMPLE ").upiId)
    }

    @Test
    fun `the counterparty names the payee before the UPI ID does`() {
        val merchant = cleanMerchant("RIVERSIDE CAFE", "riversidecafe@okexample")
        assertEquals("RIVERSIDE CAFE", merchant.key)
        assertEquals("riversidecafe@okexample", merchant.upiId)
    }

    @Test
    fun `a counterparty that is itself a UPI ID counts as the UPI ID`() {
        val merchant = cleanMerchant("rohan.mehra@okexample", null)
        assertEquals("rohan.mehra@okexample", merchant.upiId)
        assertEquals("ROHAN MEHRA", merchant.key)
        assertTrue(merchant.isPerson)
    }

    @Test
    fun `a personal UPI ID names a person`() {
        val merchant = cleanMerchant(null, "rohan.mehra@okexample")
        assertEquals("ROHAN MEHRA", merchant.key)
        assertEquals("Rohan Mehra", merchant.displayName)
        assertTrue(merchant.isPerson)
    }

    @Test
    fun `a two to four word name with no sign of a business is a person`() {
        assertTrue(cleanMerchant("KAVYA REDDY", null).isPerson)
        assertTrue(cleanMerchant("Mr Rohan Verma Mehra", null).isPerson)
        assertFalse(cleanMerchant("KAVYA", null).isPerson)
        assertFalse(cleanMerchant("KAVYA ROHAN NIKHIL MEERA REDDY", null).isPerson)
    }

    @Test
    fun `a mobile number UPI ID is a person even with no name`() {
        val merchant = cleanMerchant(null, "9000000000@okexample")
        assertNull(merchant.key)
        assertEquals("9000000000@okexample", merchant.upiId)
        assertTrue(merchant.isPerson)
        assertTrue(cleanMerchant("ROHAN MEHRA", "9000000000@okexample").isPerson)
    }

    @Test
    fun `ten digits that are not a mobile number are not a person`() {
        val merchant = cleanMerchant(null, "1800000000@okexample")
        assertNull(merchant.key)
        assertFalse(merchant.isPerson)
    }

    @Test
    fun `a merchant QR code takes its name from the counterparty and is never a person`() {
        val shop = cleanMerchant("RIVERSIDE CAFE", "paytmqrexample01@okexample")
        assertEquals("RIVERSIDE CAFE", shop.key)
        assertFalse(shop.isPerson)

        // A QR code with a person's name beside it is still a shop's terminal.
        assertFalse(cleanMerchant("ROHAN MEHRA", "paytmqrexample01@okexample").isPerson)
        assertFalse(cleanMerchant("ROHAN MEHRA", "q900000009@okexample").isPerson)

        // With no counterparty, a QR code names no one.
        val nameless = cleanMerchant(null, "bharatpe.example01@okexample")
        assertNull(nameless.key)
        assertEquals("bharatpe.example01@okexample", nameless.upiId)
        assertFalse(nameless.isPerson)
    }

    @Test
    fun `a business sign stops a payee being a person`() {
        assertFalse(cleanMerchant("MANGO STORES", null).isPerson)
        assertFalse(cleanMerchant("NIMBUS CLOUD PRIVA", null).isPerson)
        assertFalse(cleanMerchant("PAY*KAVYA REDDY", null).isPerson)
        assertEquals("NIMBUS CLOUD", cleanMerchant("NIMBUS CLOUD PRIVA", null).key)
    }

    @Test
    fun `a two word business name with no sign looks like a person, so the dictionary goes first`() {
        assertTrue(cleanMerchant("NIMBUS CLOUD", null).isPerson)
    }

    @Test
    fun `card and autopay payments always go to a business`() {
        assertFalse(cleanMerchant("ROHAN MEHRA", null, Channel.CARD).isPerson)
        assertFalse(cleanMerchant("ROHAN MEHRA", null, Channel.AUTOPAY).isPerson)
        assertTrue(cleanMerchant("ROHAN MEHRA", null, Channel.UPI).isPerson)
    }

    @Test
    fun `bank narrations and ATM rows are never a person`() {
        // Narrations from the fixtures: overdraft interest at SBI and ICICI, a failed ATM withdrawal
        // returned, and slice's cashback.
        assertFalse(cleanMerchant("INTEREST ON OD AC", null, Channel.OTHER).isPerson)
        assertFalse(cleanMerchant("OD INTEREST 01-07-26 TO 30-09-26", null, Channel.OTHER).isPerson)
        assertFalse(cleanMerchant("REVERSE ATM WDL", null, Channel.ATM).isPerson)
        assertFalse(cleanMerchant("offer-internal", null, Channel.OTHER).isPerson)
        assertFalse(cleanMerchant("ROHAN MEHRA", null, Channel.ATM).isPerson)
    }

    @Test
    fun `a handle only businesses use stops a payee being a person`() {
        assertFalse(cleanMerchant(null, "rohan.mehra@okex", merchantHandles = setOf("OKEX")).isPerson)
        assertTrue(cleanMerchant(null, "rohan.mehra@okexample", merchantHandles = setOf("okex")).isPerson)
    }

    @Test
    fun `empty inputs give an empty payee`() {
        val empty = CleanMerchant(key = null, displayName = null, upiId = null, isPerson = false)
        assertEquals(empty, cleanMerchant(null, null))
        assertEquals(empty, cleanMerchant("", ""))
        assertEquals(empty, cleanMerchant("   ", "  "))
        assertEquals(empty, cleanMerchant("000000000001", "@okexample"))
    }
}
