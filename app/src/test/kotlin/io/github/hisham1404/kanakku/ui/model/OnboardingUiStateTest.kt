package io.github.hisham1404.kanakku.ui.model

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The setup steps' small rules: what a refused SMS question means, headlines, names, the
 * notifications switch and the progress bar.
 */
class OnboardingUiStateTest {

    private val found = listOf(
        FoundAccount(1, AccountKind.Bank, "ICICI Bank Savings ••7302", "ICICI savings"),
        FoundAccount(4, AccountKind.Card, "ICICI Bank Credit Card ••5518", "ICICI card"),
    )

    @Test
    fun theHeadlineFollowsWhatWasFound() {
        assertEquals(FoundHeadline.AccountsAndCards, foundHeadline(found.map { it.kind }))
        assertEquals(FoundHeadline.BankAccounts, foundHeadline(listOf(AccountKind.Bank, AccountKind.Bank)))
        assertEquals(FoundHeadline.Cards, foundHeadline(listOf(AccountKind.Card)))
    }

    @Test
    fun aFieldShowsTheSuggestionUntilYouType() {
        val rows = buildAccountNameRows(found, typed = mapOf(4L to "ICICI card ••5518"))
        assertEquals(listOf("ICICI savings", "ICICI card ••5518"), rows.map { it.name })
        assertEquals("ICICI Bank Savings ••7302", rows.first().fullName)
    }

    @Test
    fun aFieldYouEmptiedShowsEmptyWhileYouType() {
        val rows = buildAccountNameRows(found, typed = mapOf(1L to ""))
        assertEquals("", rows.first().name)
    }

    @Test
    fun savingTrimsNamesAndKeepsTheSuggestionForAnEmptyField() {
        val names = chosenNames(found, typed = mapOf(1L to "   ", 4L to " ICICI card ••5518 "))
        assertEquals(mapOf(1L to "ICICI savings", 4L to "ICICI card ••5518"), names)
    }

    @Test
    fun noAmountsInNotificationsIsTheOneSettingTurnedOver() {
        val amountsHidden = buildLockSetupUiState(lockChoice = true, hideAmounts = false, amountsInNotifications = false)
        assertTrue(amountsHidden.noAmountsInNotifications)
        val amountsShown = buildLockSetupUiState(lockChoice = true, hideAmounts = false, amountsInNotifications = true)
        assertFalse(amountsShown.noAmountsInNotifications)
    }

    @Test
    fun theFirstDontAllowLetsAndroidAskAgain() {
        assertEquals(SmsAccess.Denied, smsRefusal(explainedBefore = false, explainsNow = true, refusedBefore = false))
    }

    @Test
    fun theSecondDontAllowIsForGood() {
        assertEquals(SmsAccess.DeniedForGood, smsRefusal(explainedBefore = true, explainsNow = false, refusedBefore = true))
    }

    @Test
    fun closingTheQuestionTheFirstTimeLetsAndroidAskAgain() {
        assertEquals(SmsAccess.Denied, smsRefusal(explainedBefore = false, explainsNow = false, refusedBefore = false))
        // Closed again after one "Don't allow": Android still explains, so it still asks.
        assertEquals(SmsAccess.Denied, smsRefusal(explainedBefore = true, explainsNow = true, refusedBefore = true))
    }

    @Test
    fun aSecondQuietRefusalInARowIsForGood() {
        // Android showed nothing, or the question was closed twice: only App info is left.
        assertEquals(SmsAccess.DeniedForGood, smsRefusal(explainedBefore = false, explainsNow = false, refusedBefore = true))
    }

    @Test
    fun progressIsTheShareOfMessagesRead() {
        assertEquals(0f, ScanState().fraction)
        assertEquals(0.5f, ScanState(messagesRead = 2_906, messagesTotal = 5_812).fraction)
        assertEquals(1f, ScanState(messagesRead = 5_812, messagesTotal = 5_812).fraction)
    }
}
