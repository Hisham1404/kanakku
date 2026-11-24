package io.github.hisham1404.kanakku.ui.model

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * A pretend [InboxReader] for building the screens before the real one exists. Its read counts
 * through the board's numbers ("3,486 of 5,812 messages" at 60%) in about six seconds, and it
 * finds the data sheet's six accounts and cards. Every value here is invented (CLAUDE.md rule 8).
 *
 * @param scope where the pretend read runs. In the app it is a scope that lives as long as the
 * app, so the read carries on when you step back; tests pass their own.
 * @param tickMillis the pause between two steps of the read.
 */
class FakeInboxReader(
    private val scope: CoroutineScope,
    private val tickMillis: Long = 150,
) : InboxReader {

    private val scanFlow = MutableStateFlow(ScanState())
    override val scan: StateFlow<ScanState> = scanFlow.asStateFlow()

    private val accountsFlow = MutableStateFlow(SampleFoundAccounts)
    override val foundAccounts: Flow<List<FoundAccount>> = accountsFlow.asStateFlow()

    override val templates: Flow<List<TemplateVersion>> = flowOf(SampleTemplates)

    // The read in progress, if any. A Job is a handle on a running coroutine (Kotlin's version of
    // an async task): it can say whether that coroutine is still running.
    private var reading: Job? = null

    override fun startScan() {
        if (reading?.isActive == true) return
        reading = scope.launch {
            var read = 0
            scanFlow.value = fakeScanState(read)
            while (read < SampleMessageTotal) {
                // delay pauses this coroutine without blocking the main thread, like awaiting a timer.
                delay(tickMillis)
                read = minOf(SampleMessageTotal, read + MessagesPerTick)
                scanFlow.value = fakeScanState(read)
            }
        }
    }

    override suspend fun nameAccounts(names: Map<Long, String>) {
        accountsFlow.value = accountsFlow.value.map { account ->
            val name = names[account.id]
            if (name != null) account.copy(name = name) else account
        }
    }
}

/** How many messages the pretend phone holds. */
internal const val SampleMessageTotal = 5_812

/** About forty steps from the first message to the last. */
private const val MessagesPerTick = SampleMessageTotal / 40

/**
 * The pretend read after [read] messages. Transactions grow in step with the board (1,204 when
 * 3,486 are read), one more account turns up every 500 messages until all six are found, and
 * the read is done at the last message.
 */
internal fun fakeScanState(read: Int): ScanState = ScanState(
    status = if (read >= SampleMessageTotal) ScanStatus.Done else ScanStatus.Reading,
    messagesRead = read,
    messagesTotal = SampleMessageTotal,
    accountsFound = minOf(SampleFoundAccounts.size, (read + 499) / 500),
    transactionsFound = 1_204 * read / 3_486,
)

/** The data sheet's accounts and cards in the board's order, with the board's suggested names. */
private val SampleFoundAccounts = listOf(
    FoundAccount(1, AccountKind.Bank, "ICICI Bank Savings ••7302", "ICICI savings"),
    FoundAccount(2, AccountKind.Bank, "SBI Savings ••2649", "SBI savings"),
    FoundAccount(3, AccountKind.Bank, "slice Savings ••8831", "slice savings"),
    FoundAccount(4, AccountKind.Card, "ICICI Bank Credit Card ••5518", "ICICI card"),
    FoundAccount(5, AccountKind.Card, "slice card ••6064", "slice card"),
    FoundAccount(6, AccountKind.Card, "Edge+ card ••9142", "Edge+ card"),
)

/** The template versions the Settings board lists. */
private val SampleTemplates = listOf(
    TemplateVersion("ICICI", 3),
    TemplateVersion("SBI", 2),
    TemplateVersion("slice", 2),
    TemplateVersion("Edge+", 1),
)
