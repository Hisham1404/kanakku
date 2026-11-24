package io.github.hisham1404.kanakku.ui.unknown

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.UnknownMessageRow
import io.github.hisham1404.kanakku.ui.model.buildUnknownMessageRows
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

/**
 * The "Couldn’t read" screen's state holder: the unknown queue, and your answers to it.
 *
 * @param appScope a coroutine scope that lives as long as the app. Your answers are written
 * there, so going Back straight after one does not cut it short.
 */
class UnknownMessagesViewModel(
    private val ledger: LedgerSource,
    private val clock: Clock,
    private val appScope: CoroutineScope,
) : ViewModel() {

    /** The queue's rows, newest first, or null until the ledger's first answer arrives. */
    val rows: StateFlow<List<UnknownMessageRow>?> = ledger.unknownMessages
        .map { messages -> buildUnknownMessageRows(messages, LocalDate.now(clock)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /** "Not money": the message leaves the queue. */
    fun markNotMoney(messageId: Long) {
        appScope.launch { ledger.markNotMoney(messageId) }
    }

    /** "Keep": the message stays for a future template, and stops asking. */
    fun keep(messageId: Long) {
        appScope.launch { ledger.keepMessage(messageId) }
    }
}
