package io.github.hisham1404.kanakku

import android.content.Context
import android.util.Log
import androidx.work.WorkManager
import io.github.hisham1404.kanakku.data.AccountRepository
import io.github.hisham1404.kanakku.data.CategoryRepository
import io.github.hisham1404.kanakku.data.LedgerRepository
import io.github.hisham1404.kanakku.data.ParseRunner
import io.github.hisham1404.kanakku.data.ParserUpgrade
import io.github.hisham1404.kanakku.data.RawMessageRepository
import io.github.hisham1404.kanakku.data.SettingsRepository
import io.github.hisham1404.kanakku.data.db.KanakkuDatabase
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.sms.InboxReader
import io.github.hisham1404.kanakku.sms.InboxScanner
import io.github.hisham1404.kanakku.work.ParseQueue
import io.github.hisham1404.kanakku.work.SmsSync
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The app's hand-written dependency container (CLAUDE.md: Hilt comes later, if ever). It makes
 * each shared object once and hands the same one to every screen, receiver and worker. Reach it
 * with `context.appContainer`.
 *
 * Every property is `by lazy`: Kotlin builds it on first use, once, even when two threads ask at
 * the same moment. Nothing touches the Keystore or the database until something needs them.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /**
     * The encrypted database. The first use unwraps its key with the Android Keystore, which takes
     * a few milliseconds, and throws DatabaseKeyException if the key cannot be read.
     */
    val database: KanakkuDatabase by lazy { KanakkuDatabase.open(appContext) }

    /** Schedules background work: parsing, catch-up scans and reminder checks. */
    val workManager: WorkManager by lazy { WorkManager.getInstance(appContext) }

    /**
     * For work that must outlive the code that started it, such as the SMS receiver's save. It
     * lasts as long as the app's process. SupervisorJob keeps one failed task from cancelling the
     * others, and a failure is logged by its class name only.
     */
    val appScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, error ->
            Log.w(TAG, "A background task failed: ${error.javaClass.simpleName}")
        },
    )

    /** Stored SMS: the only way messages get in, the unknown queue, and the parse bookkeeping. */
    val rawMessages: RawMessageRepository by lazy { RawMessageRepository(database.rawMessages()) }

    /** The ledger for the screens. */
    val ledger: LedgerRepository by lazy { LedgerRepository(database.transactions()) }

    /**
     * Accounts, cards, cash and card statements. Adding or changing a card sends the card bills
     * that have no statement yet back to the parser, so they find their card.
     */
    val accounts: AccountRepository by lazy {
        AccountRepository(
            database.accounts(),
            database.cardCycles(),
            afterCardChange = { parseQueue.enqueue(parseRunner.resetBillsWithoutStatement()) },
        )
    }

    /** Categories, rules and correction memory. */
    val categories: CategoryRepository by lazy {
        CategoryRepository(database.categories(), database.rules(), database.merchantMemory())
    }

    /** Settings. */
    val settings: SettingsRepository by lazy { SettingsRepository(database.settings()) }

    /** Queues the parsing of stored SMS, by row id. */
    val parseQueue: ParseQueue by lazy { ParseQueue(workManager) }

    /** The SMS parser. The parse step and the parser-update check share it, so both see the same template versions. */
    private val parser: SmsParser by lazy { SmsParser() }

    /** Parses stored SMS and saves the results. The parse workers share this one, and its lock. */
    val parseRunner: ParseRunner by lazy { ParseRunner(database.parseResults(), parser) }

    /** Has stored messages read again after a parser update. CatchUpWorker runs its check. */
    val parserUpgrade: ParserUpgrade by lazy {
        ParserUpgrade(rawMessages, settings, versions = parser.versions(), queueParse = parseQueue::enqueue)
    }

    /** Reads the phone's SMS inbox into the database: the first full scan and the catch-ups. */
    val inboxScanner: InboxScanner by lazy {
        InboxScanner(
            readInbox = InboxReader(appContext.contentResolver)::readBankMessages,
            rawMessages = rawMessages,
            settings = settings,
            queueParse = parseQueue::enqueue,
        )
    }

    /**
     * Schedules the inbox scans and reports the first scan's progress, for onboarding. Safe to use
     * while the app starts: it opens the database only when the progress is watched.
     */
    val smsSync: SmsSync by lazy { SmsSync(workManager, lazy { settings }) }

    private companion object {
        const val TAG = "AppContainer"
    }
}
