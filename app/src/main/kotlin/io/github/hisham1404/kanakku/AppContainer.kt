package io.github.hisham1404.kanakku

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.room3.withWriteTransaction
import androidx.work.WorkManager
import io.github.hisham1404.kanakku.data.AccountRepository
import io.github.hisham1404.kanakku.data.CategoryRepository
import io.github.hisham1404.kanakku.data.DataCheck
import io.github.hisham1404.kanakku.data.DatabaseAccountsSource
import io.github.hisham1404.kanakku.data.DatabaseInboxReader
import io.github.hisham1404.kanakku.data.DatabaseLedgerSource
import io.github.hisham1404.kanakku.data.FoundAccounts
import io.github.hisham1404.kanakku.data.LedgerInputs
import io.github.hisham1404.kanakku.data.LedgerRepository
import io.github.hisham1404.kanakku.data.LedgerWriter
import io.github.hisham1404.kanakku.data.ManualRowLabels
import io.github.hisham1404.kanakku.data.ParseRunner
import io.github.hisham1404.kanakku.data.ParserUpgrade
import io.github.hisham1404.kanakku.data.RawMessageRepository
import io.github.hisham1404.kanakku.data.SavedSettingsStore
import io.github.hisham1404.kanakku.data.SettingsRepository
import io.github.hisham1404.kanakku.data.db.KanakkuDatabase
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.parser.categories.MerchantDictionary
import io.github.hisham1404.kanakku.sms.InboxReader
import io.github.hisham1404.kanakku.sms.InboxScanner
import io.github.hisham1404.kanakku.ui.AppClock
import io.github.hisham1404.kanakku.ui.UiDependencies
import io.github.hisham1404.kanakku.ui.lock.AppLock
import io.github.hisham1404.kanakku.work.ParseQueue
import io.github.hisham1404.kanakku.work.RebuildWorker
import io.github.hisham1404.kanakku.work.SmsSync
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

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

    /** The ledger for the screens, and what you set by hand on it. */
    val ledger: LedgerRepository by lazy {
        LedgerRepository(database.transactions(), ledgerWriter, ledgerInputs::pipeline, categories)
    }

    /**
     * Accounts, cards, cash and card statements. Adding or changing a card sends the card bills
     * that have no statement yet back to the parser, so they find their card. Any change to an
     * account asks for a ledger rebuild (decision 3).
     */
    val accounts: AccountRepository by lazy {
        AccountRepository(
            database.accounts(),
            database.cardCycles(),
            settings,
            afterCardChange = { parseQueue.enqueue(parseRunner.resetBillsWithoutStatement()) },
        )
    }

    /** Categories, rules and correction memory. */
    val categories: CategoryRepository by lazy {
        CategoryRepository(database.categories(), database.rules(), database.merchantMemory())
    }

    /** Settings, with the ledger rebuild request, which queues RebuildWorker. */
    val settings: SettingsRepository by lazy {
        SettingsRepository(database.settings(), inWriteTransaction, queueRebuildWork = { RebuildWorker.enqueue(workManager) })
    }

    /** Queues the parsing of stored SMS, by row id. */
    val parseQueue: ParseQueue by lazy { ParseQueue(workManager) }

    /** The SMS parser. The parse step and the parser-update check share it, so both see the same template versions. */
    private val parser: SmsParser by lazy { SmsParser() }

    /** The bundled merchant dictionary, read once, on first use. */
    private val dictionary: Lazy<MerchantDictionary> = lazy { MerchantDictionary.bundled() }

    /** Builds the ledger pipeline from your accounts, names, rules and labels. */
    private val ledgerInputs: LedgerInputs by lazy {
        LedgerInputs(database.accounts(), database.rules(), database.merchantMemory(), settings, dictionary)
    }

    /**
     * Runs a block in one Room write transaction: the DAO calls inside it share its connection, so
     * they are saved together or not at all.
     */
    private val inWriteTransaction: suspend (suspend () -> Unit) -> Unit = { block -> database.withWriteTransaction { block() } }

    /** Saves the ledger pipeline's rows, each save in one write transaction. */
    private val ledgerWriter: LedgerWriter by lazy {
        LedgerWriter(database.parseResults(), settings, inTransaction = inWriteTransaction)
    }

    /**
     * Parses stored SMS and saves the results. The parse workers share this one, and its lock, and
     * so does RebuildWorker. A batch that asks for a rebuild queues RebuildWorker.
     */
    val parseRunner: ParseRunner by lazy {
        ParseRunner(database.parseResults(), ledgerWriter, ledgerInputs, parser, queueRebuild = settings::queueLedgerRebuild)
    }

    /**
     * The accounts the stored SMS show (decision 43). CatchUpWorker makes them yours once the first
     * scan is done (decision 26); a card it makes sends the card bills back to the parser.
     */
    val foundAccounts: FoundAccounts by lazy {
        FoundAccounts(
            database.parseResults(),
            database.accounts(),
            settings,
            parser,
            afterCardChange = { parseQueue.enqueue(parseRunner.resetBillsWithoutStatement()) },
        )
    }

    /** Has stored messages read again after a parser update. CatchUpWorker runs its check. */
    val parserUpgrade: ParserUpgrade by lazy {
        ParserUpgrade(rawMessages, settings, versions = parser.versions(), queueParse = parseQueue::enqueue)
    }

    /** Reads the phone's SMS inbox into the database: the first full scan and the catch-ups. */
    val inboxScanner: InboxScanner by lazy {
        InboxScanner(
            readInbox = InboxReader(appContext.contentResolver)::readPages,
            rawMessages = rawMessages,
            settings = settings,
            queueParse = parseQueue::enqueue,
        )
    }

    /**
     * The counts for Settings > Data check, as they change (decision 11). Calling this opens
     * nothing: the database is opened, and its key unwrapped, on the thread pool for disk work when
     * the screen starts watching (`flowOn` moves the work above it to that pool).
     */
    fun dataCheck(): Flow<DataCheck> = flow {
        val counts = database.dataCheck()
        val lastScan = settings.observe(InboxScanner.KEY_LAST_SCANNED_AT)
        emitAll(
            combine(
                counts.messagesByStatus(),
                counts.ledgerCounts(),
                counts.setAsideFlags(),
                counts.pairCounts(),
                lastScan,
            ) { statuses, ledger, setAside, pairs, scannedAt ->
                DataCheck.from(statuses, ledger, setAside, pairs, scannedAt)
            },
        )
    }.flowOn(Dispatchers.IO)

    /**
     * Schedules the inbox scans and reports the first scan's progress, for onboarding. Safe to use
     * while the app starts: it opens the database only when the progress is watched.
     */
    val smsSync: SmsSync by lazy { SmsSync(workManager, lazy { settings }) }

    /**
     * What the screens need (decision 14): the database-backed ledger, the inbox reader and the
     * saved settings, with the app lock and a scope for the screens' changes.
     *
     * Making it opens nothing. Each source opens the database, and unwraps its key, on the thread
     * pool for disk work the first time it is read (decision 27): they are handed lambdas such as
     * `{ settings }`, which they call only there, never on the main thread.
     */
    val ui: UiDependencies by lazy {
        // The screens' changes start on the main thread at once, as viewModelScope's do, and move
        // to the disk pool inside. SupervisorJob keeps one failed change from stopping the others,
        // and the handler logs a failure that a screen did not catch instead of crashing the app
        // (decision 41).
        val screensScope = CoroutineScope(
            SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, error ->
                Log.w(TAG, "A change from a screen failed: ${error.javaClass.simpleName}")
            },
        )
        val store = SavedSettingsStore(repository = { settings }, scope = screensScope)
        UiDependencies(
            ledger = DatabaseLedgerSource(
                ledger = { ledger },
                accounts = { accounts },
                categoryList = { categories },
                settings = { settings },
                messages = { rawMessages },
                clock = AppClock,
                scope = screensScope,
                manualLabels = ManualRowLabels(
                    title = appContext.getString(R.string.cash_spend_title),
                    account = appContext.getString(R.string.cash_account),
                ),
            ),
            settings = store,
            clock = AppClock,
            appLock = AppLock(store, now = SystemClock::elapsedRealtime),
            appScope = screensScope,
            inbox = DatabaseInboxReader(
                startFirstScan = { smsSync.startFirstScan() },
                firstScanProgress = { smsSync.firstScanProgress() },
                settings = { settings },
                accounts = { accounts },
                messages = { rawMessages },
                versions = parser.versions(),
                scope = screensScope,
            ),
            accounts = DatabaseAccountsSource(repository = { accounts }, found = { foundAccounts }),
        )
    }

    private companion object {
        const val TAG = "AppContainer"
    }
}
