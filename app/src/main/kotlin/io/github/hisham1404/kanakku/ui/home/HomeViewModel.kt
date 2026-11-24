package io.github.hisham1404.kanakku.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.format.monthName
import io.github.hisham1404.kanakku.ui.model.HomeUiState
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.SettingsStore
import io.github.hisham1404.kanakku.ui.model.buildHomeUiState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth

/**
 * Home's state holder. A ViewModel outlives the screen being rebuilt (turning the phone, for
 * one), so the state is not worked out again each time. Data flows one way: the ledger goes in,
 * [uiState] comes out, and the screen sends events back through the functions below.
 */
class HomeViewModel(
    ledger: LedgerSource,
    private val settings: SettingsStore,
    private val clock: Clock,
) : ViewModel() {

    /** This month's name ("November"), known before the data arrives, for the header. */
    val monthName: String = monthName(LocalDate.now(clock))

    /**
     * What Home shows, or null until the ledger's first answer arrives.
     *
     * `combine` waits for a value from each stream and builds the state again whenever any of
     * them changes. `stateIn` keeps the latest result in a StateFlow, working while the screen
     * watches and for 5 seconds after (so turning the phone does not start over).
     * `viewModelScope` stops that work when the ViewModel is cleared.
     */
    val uiState: StateFlow<HomeUiState?> = combine(
        ledger.transactions,
        ledger.cards,
        ledger.unknownMessageCount,
        ledger.cumulativeSpend(YearMonth.now(clock).minusMonths(1)),
    ) { transactions, cards, unknownCount, previousMonth ->
        buildHomeUiState(transactions, cards, unknownCount, previousMonth, LocalDate.now(clock))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)

    /** The eye button: hides every amount in the app, or shows them again. */
    fun toggleHideAmounts() {
        settings.setHideAmounts(!settings.hideAmounts.value)
    }
}
