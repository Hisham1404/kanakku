package io.github.hisham1404.kanakku.ui

import io.github.hisham1404.kanakku.parser.IST
import io.github.hisham1404.kanakku.ui.lock.AppLock
import io.github.hisham1404.kanakku.ui.model.AccountsSource
import io.github.hisham1404.kanakku.ui.model.FakeLedgerSource
import io.github.hisham1404.kanakku.ui.model.InboxReader
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.MonthChoice
import io.github.hisham1404.kanakku.ui.model.SettingsStore
import kotlinx.coroutines.CoroutineScope
import java.time.Clock

/**
 * The clock the app runs on: the phone's own, read in India's time zone (decision 25). The ledger
 * takes a local date and time as India's (a cash spend's, in LedgerRepository.addCashSpend), so
 * "now" is read in the same zone whatever zone the phone is set to. Previews and tests use
 * [FakeLedgerSource.SampleClock] instead.
 */
val AppClock: Clock = Clock.system(IST)

/**
 * What the screens need, handed to each screen's ViewModel by the navigation (CLAUDE.md: a
 * hand-written container first, Hilt later). The app's container (AppContainer.ui) makes the one
 * the app uses, with the database-backed sources (decision 14); a test can make one from fakes.
 *
 * The container keeps it for as long as the app's process lives, so the settings and the lock
 * survive turning the phone, when Android rebuilds the activity.
 *
 * @property ledger where every screen reads the ledger from.
 * @property settings settings the screens share, such as hidden amounts and the app lock.
 * @property clock what "now" is: the system clock in the app, never the sample's (decision 25).
 * @property appLock the app lock. Its clock is the time since the phone started, which only moves
 * forward, so changing the phone's time cannot skip the lock.
 * @property appScope a coroutine scope that lives as long as the app, unlike a ViewModel's own
 * scope, which ends when its screen leaves the back stack. Every change to the ledger or the inbox
 * runs here, so closing a screen (Back, a sheet swiped away) never cuts a save short.
 * @property inbox the first read of the SMS inbox and the accounts it found.
 * @property accounts your accounts and cards, and the digits SMS named that are not one of them.
 * @property month the month Home, Transactions and Insights show (decision 17), one for all three.
 */
class UiDependencies(
    val ledger: LedgerSource,
    val settings: SettingsStore,
    val clock: Clock,
    val appLock: AppLock,
    val appScope: CoroutineScope,
    val inbox: InboxReader,
    val accounts: AccountsSource,
    val month: MonthChoice = MonthChoice(),
)
