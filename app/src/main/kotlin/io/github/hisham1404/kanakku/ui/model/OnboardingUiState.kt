package io.github.hisham1404.kanakku.ui.model

// The plain state behind the four setup steps (the Onboarding boards), worked out by small
// functions so the rules are unit tested.

/** Where step 1 stands with SMS access. */
enum class SmsAccess {
    /** Not asked yet in this visit to the step. */
    NotAsked,

    /** Allowed. */
    Granted,

    /** Refused, and Android should still show its question again ([smsRefusal] says how we tell). */
    Denied,

    /** Refused, and Android will not ask again: it can only be turned on in App info. */
    DeniedForGood,
}

/**
 * What a "no" to Android's SMS question means. Android only says whether it would explain the
 * question first (its "rationale"), so this reads that just before asking and just after.
 *
 * - It would explain now: one "Don't allow", and Android will ask again.
 * - It would explain before but not now: the second "Don't allow", so Android stops asking.
 * - Neither: the question was closed without an answer (Back, or a tap beside it), or Android
 *   did not show it because it stopped asking earlier. The first time, ask again; the second
 *   time in a row, only App info can help. Two closes in a row also end there, and App info
 *   can still turn SMS access on.
 *
 * @param explainedBefore whether Android would explain the question just before asking.
 * @param explainsNow whether it would explain it now, after the "no".
 * @param refusedBefore true when the answer before this one was [SmsAccess.Denied].
 */
fun smsRefusal(explainedBefore: Boolean, explainsNow: Boolean, refusedBefore: Boolean): SmsAccess =
    when {
        explainsNow -> SmsAccess.Denied
        explainedBefore -> SmsAccess.DeniedForGood
        refusedBefore -> SmsAccess.DeniedForGood
        else -> SmsAccess.Denied
    }

/**
 * How far a read has got, from 0 to 1, for the progress bar. It is a share of messages, not
 * money, so a Float is fine here.
 */
val ScanState.fraction: Float
    get() = if (messagesTotal <= 0) 0f else messagesRead.toFloat() / messagesTotal

/** Which headline Onboarding 3 shows for what the read found. */
enum class FoundHeadline {
    /** "We found 6 accounts and cards". */
    AccountsAndCards,

    /** "We found 3 bank accounts". */
    BankAccounts,

    /** "We found 2 cards". */
    Cards,
}

/** Picks Onboarding 3's headline from the kinds of what was found. */
fun foundHeadline(kinds: List<AccountKind>): FoundHeadline {
    val hasBanks = AccountKind.Bank in kinds
    val hasCards = AccountKind.Card in kinds
    return when {
        hasBanks && hasCards -> FoundHeadline.AccountsAndCards
        hasCards -> FoundHeadline.Cards
        else -> FoundHeadline.BankAccounts
    }
}

/**
 * One account on Onboarding 3: its tile, its full name (the field's label) and the name in
 * its field.
 */
data class AccountNameRow(
    val id: Long,
    val kind: AccountKind,
    val fullName: String,
    val name: String,
)

/**
 * The rows for Onboarding 3. A field shows what you typed into it, or the suggested name until
 * you type.
 *
 * @param typed what you have typed so far, by account id.
 */
fun buildAccountNameRows(
    accounts: List<FoundAccount>,
    typed: Map<Long, String>,
): List<AccountNameRow> = accounts.map { account ->
    AccountNameRow(
        id = account.id,
        kind = account.kind,
        fullName = account.fullName,
        name = typed[account.id] ?: account.name,
    )
}

/**
 * The names to save when you press Continue: what you typed, without spaces at the ends, or the
 * suggested name for a field you left empty.
 */
fun chosenNames(accounts: List<FoundAccount>, typed: Map<Long, String>): Map<Long, String> =
    accounts.associate { account ->
        val name = typed[account.id]?.trim().orEmpty()
        account.id to name.ifEmpty { account.name }
    }

/**
 * Onboarding 4's three switches.
 *
 * @property lockOn the "Lock when I open Kanakku" choice. It is only a choice until you press
 * "Turn on lock" and the fingerprint passes.
 * @property noAmountsInNotifications "No amounts in notifications".
 */
data class LockSetupUiState(
    val lockOn: Boolean,
    val hideAmounts: Boolean,
    val noAmountsInNotifications: Boolean,
)

/**
 * Builds Onboarding 4's state. Settings stores one setting, "Amounts in notifications" (off by
 * default). This step asks the other way round, "No amounts in notifications" (on), so its
 * switch is that setting turned over.
 */
fun buildLockSetupUiState(
    lockChoice: Boolean,
    hideAmounts: Boolean,
    amountsInNotifications: Boolean,
): LockSetupUiState = LockSetupUiState(
    lockOn = lockChoice,
    hideAmounts = hideAmounts,
    noAmountsInNotifications = !amountsInNotifications,
)
