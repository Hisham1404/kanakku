package io.github.hisham1404.kanakku.ui.onboarding

import androidx.lifecycle.ViewModel
import io.github.hisham1404.kanakku.ui.model.InboxReader
import io.github.hisham1404.kanakku.ui.model.ScanState
import io.github.hisham1404.kanakku.ui.model.ScanStatus
import kotlinx.coroutines.flow.StateFlow

/**
 * Step 2's state holder: the first read of the inbox. The read itself runs in the [inbox]
 * reader, which lives as long as the app, so stepping back to step 1 does not stop it.
 */
class ScanViewModel(private val inbox: InboxReader) : ViewModel() {

    /** How far the read has got. */
    val scan: StateFlow<ScanState> = inbox.scan

    // init runs once, when the ViewModel is made: opening this step starts the read, if it has
    // not started already.
    init {
        if (inbox.scan.value.status == ScanStatus.NotStarted) inbox.startScan()
    }

    /** Reads again after a read that stopped early. */
    fun tryAgain() {
        inbox.startScan()
    }
}
