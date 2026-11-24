package io.github.hisham1404.kanakku.ui

import android.os.SystemClock
import io.github.hisham1404.kanakku.ui.lock.AppLock
import io.github.hisham1404.kanakku.ui.model.FakeInboxReader
import io.github.hisham1404.kanakku.ui.model.FakeLedgerSource
import io.github.hisham1404.kanakku.ui.model.InboxReader
import io.github.hisham1404.kanakku.ui.model.LedgerSource
import io.github.hisham1404.kanakku.ui.model.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.time.Clock

/**
 * The screens' hand-written dependency container: it makes the shared objects once and the
 * navigation hands them to each screen's ViewModel (CLAUDE.md: a hand-written container first,
 * Hilt later).
 *
 * An `object` is a singleton: one instance for as long as the app's process lives. So the
 * settings survive turning the phone, when Android rebuilds the activity.
 *
 * For now the ledger is [FakeLedgerSource], the inbox reader is [FakeInboxReader] and the clock
 * is pinned to the sample data's "today". When the database is ready, the app's own container
 * supplies a database-backed [LedgerSource], the real [InboxReader] and the real clock
 * (`Clock.systemDefaultZone()`) here instead, and its app-wide scope as [appScope].
 */
object UiDependencies {
    // `by lazy` makes the value the first time something reads it, then keeps that one.
    /** Where every screen reads the ledger from. */
    val ledger: LedgerSource by lazy { FakeLedgerSource() }

    /** Settings the screens share, such as hidden amounts and the app lock. */
    val settings: SettingsStore by lazy { SettingsStore() }

    /** What "now" is. */
    val clock: Clock = FakeLedgerSource.SampleClock

    /**
     * The app lock. Its clock is the time since the phone started, which only moves forward,
     * so changing the phone's time cannot skip the lock.
     */
    val appLock: AppLock by lazy { AppLock(settings, now = SystemClock::elapsedRealtime) }

    /**
     * A coroutine scope that lives as long as the app, unlike a ViewModel's own scope, which ends
     * when its screen leaves the back stack. Every change to the ledger or the inbox runs here,
     * so closing a screen (Back, a sheet swiped away) never cuts a save short. It runs on the
     * main thread and starts each change at once, as viewModelScope does. SupervisorJob keeps
     * one failed change from stopping the ones after it.
     */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * The first read of the SMS inbox. Its read runs in [appScope], so it carries on when you
     * leave the setup step that started it.
     */
    val inbox: InboxReader by lazy { FakeInboxReader(scope = appScope) }
}
