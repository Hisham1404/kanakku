package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.parser.OtpDetector
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.ui.model.AccountKind
import io.github.hisham1404.kanakku.ui.model.FoundAccount
import io.github.hisham1404.kanakku.ui.model.InboxReader
import io.github.hisham1404.kanakku.ui.model.ScanState
import io.github.hisham1404.kanakku.ui.model.ScanStatus
import io.github.hisham1404.kanakku.ui.model.TemplateVersion
import io.github.hisham1404.kanakku.work.FirstScanProgress
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/**
 * The first read of the SMS inbox, from the real scan (decision 14): CatchUpWorker reads the inbox,
 * and the progress comes from WorkManager and the settings. The read reports Done only once the
 * accounts it found have been made yours (decision 26), so onboarding's step 3 has them to name.
 *
 * Like the ledger source, each repository comes as a lambda that is only called on [io].
 *
 * @param startFirstScan queues the first scan (SmsSync.startFirstScan), which opens no database.
 * @param firstScanProgress the scan's progress (SmsSync.firstScanProgress), which reads the settings.
 * @param versions the parser's template sets and versions (SmsParser.versions).
 */
class DatabaseInboxReader(
    private val startFirstScan: () -> Unit,
    private val firstScanProgress: () -> Flow<FirstScanProgress>,
    private val settings: () -> SettingsRepository,
    private val accounts: () -> AccountRepository,
    private val messages: () -> RawMessageRepository,
    versions: Map<String, Int>,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : InboxReader {

    private fun <T> fromDatabase(read: () -> Flow<T>): Flow<T> = flow { emitAll(read()) }.flowOn(io)

    /** Your accounts and cards, without cash, in the order they were made. */
    private val yourAccounts = fromDatabase { accounts().active() }
        .map { list -> list.filter { it.account.type != AccountType.CASH }.sortedBy { it.account.id } }

    override val scan: StateFlow<ScanState> = combine(
        fromDatabase(firstScanProgress),
        fromDatabase { settings().observe(FoundAccounts.KEY_CREATED) },
        yourAccounts,
        fromDatabase { messages().countWithStatus(ParseStatus.TRANSACTION) },
    ) { progress, created, accounts, transactions ->
        scanState(progress, accountsMade = created != null, accounts = accounts.size, transactions = transactions)
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), ScanState())

    override fun startScan() = startFirstScan()

    override val foundAccounts: Flow<List<FoundAccount>> = yourAccounts.map { list ->
        list.map { stored ->
            val account = stored.account
            FoundAccount(
                id = account.id,
                kind = if (account.type == AccountType.CREDIT_CARD) AccountKind.Card else AccountKind.Bank,
                fullName = listOfNotNull(account.bank?.displayName ?: account.name, account.digits?.let { "••$it" }).joinToString(" "),
                name = account.name,
            )
        }
    }

    /** Saves the names in one transaction with one rebuild request; throws if that fails (decision 41). */
    override suspend fun nameAccounts(names: Map<Long, String>) = withContext(io) { accounts().rename(names) }

    /** The template sets, without the OTP detector, which is not a template (decision 14). */
    override val templates: Flow<List<TemplateVersion>> = flowOf(
        versions.filterKeys { it != OtpDetector.VERSION_KEY }.map { TemplateVersion(it.key, it.value) }.sortedBy { it.name },
    )
}

/**
 * The read as onboarding shows it. A finished scan reads as still Reading until the accounts it
 * found are made ([accountsMade]), so step 3 never opens on an empty list. If the work stopped
 * before it made them ([FirstScanProgress.DoneButStopped]), it reads as Stopped, which offers Try
 * again and Skip.
 */
fun scanState(progress: FirstScanProgress, accountsMade: Boolean, accounts: Int, transactions: Int): ScanState = when (progress) {
    FirstScanProgress.NotStarted -> ScanState()
    is FirstScanProgress.Reading -> ScanState(ScanStatus.Reading, progress.done, progress.total, accounts, transactions)
    FirstScanProgress.Done -> ScanState(
        status = if (accountsMade) ScanStatus.Done else ScanStatus.Reading,
        accountsFound = accounts,
        transactionsFound = transactions,
    )
    FirstScanProgress.DoneButStopped -> ScanState(
        status = if (accountsMade) ScanStatus.Done else ScanStatus.Stopped,
        accountsFound = accounts,
        transactionsFound = transactions,
    )
    is FirstScanProgress.Failed -> ScanState(ScanStatus.Stopped, accountsFound = accounts, transactionsFound = transactions)
}
