package io.github.hisham1404.kanakku.ui.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * The first read of the SMS inbox, as the setup steps and Settings see it. The data side
 * supplies the real reader (it reads the inbox with the parser); until then [FakeInboxReader]
 * stands in.
 *
 * An interface lists what a type can do without saying how, like an interface in TypeScript.
 */
interface InboxReader {

    /** How far the read has got. */
    val scan: StateFlow<ScanState>

    /**
     * Starts reading the inbox from the first message. It does nothing while a read is running.
     * The read belongs to the app, not to a screen, so it carries on when you leave the screen.
     */
    fun startScan()

    /** The bank accounts and cards found so far, each with its short name. */
    val foundAccounts: Flow<List<FoundAccount>>

    /** Saves the short names you gave on Onboarding 3, by account id. */
    suspend fun nameAccounts(names: Map<Long, String>)

    /** The SMS templates Kanakku reads with, and their versions (Settings, "Templates"). */
    val templates: Flow<List<TemplateVersion>>
}

/** Where a read of the inbox is. */
enum class ScanStatus {
    /** Not started yet. */
    NotStarted,

    /** Reading now. */
    Reading,

    /** Every message has been read. */
    Done,

    /** Stopped before the end, such as when SMS access was turned off. What was read is kept. */
    Stopped,
}

/**
 * A read of the inbox so far: "3,486 of 5,812 messages", and what it has found. These are counts
 * of messages, accounts and transactions, never money.
 */
data class ScanState(
    val status: ScanStatus = ScanStatus.NotStarted,
    val messagesRead: Int = 0,
    val messagesTotal: Int = 0,
    val accountsFound: Int = 0,
    val transactionsFound: Int = 0,
)

/** A bank account or a card. */
enum class AccountKind { Bank, Card }

/**
 * An account or card that the read found.
 *
 * @property fullName the name with the last digits, as Onboarding 3 shows it: "ICICI Bank Savings ••7302".
 * @property name the short name for rows: Kanakku's suggestion ("ICICI savings") until you give one.
 */
data class FoundAccount(
    val id: Long,
    val kind: AccountKind,
    val fullName: String,
    val name: String,
) {
    // A data class prints every property in toString(). This one prints no name or digits, so a
    // stray log line cannot leak them.
    override fun toString() = "FoundAccount(id=$id, kind=$kind)"
}

/** One SMS template and its version. Settings shows `TemplateVersion("ICICI", 3)` as "ICICI v3". */
data class TemplateVersion(val name: String, val version: Int)
