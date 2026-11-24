package io.github.hisham1404.kanakku.ui.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hisham1404.kanakku.ui.model.AccountsUiState
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.buildAccountsUiState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate

/** The Accounts tab's state holder: the cards with their bills, then the bank accounts. */
class AccountsViewModel(
    ledger: LedgerSource,
    private val clock: Clock,
) : ViewModel() {

    /**
     * What the tab shows, or null until the ledger's first answer arrives (see HomeViewModel for
     * how `combine` and `stateIn` work).
     */
    val uiState: StateFlow<AccountsUiState?> = combine(
        ledger.cards,
        ledger.bankAccounts,
    ) { cards, banks ->
        buildAccountsUiState(cards, banks, LocalDate.now(clock))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue = null)
}
