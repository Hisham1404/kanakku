package io.github.hisham1404.kanakku.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.runtime.serialization.NavBackStackSerializer
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.ui.NavDisplay
import io.github.hisham1404.kanakku.appContainer
import io.github.hisham1404.kanakku.ui.UiDependencies
import io.github.hisham1404.kanakku.ui.accounts.AccountsRoute
import io.github.hisham1404.kanakku.ui.accounts.AccountsViewModel
import io.github.hisham1404.kanakku.ui.home.HomeRoute
import io.github.hisham1404.kanakku.ui.home.HomeViewModel
import io.github.hisham1404.kanakku.ui.insights.InsightsRoute
import io.github.hisham1404.kanakku.ui.insights.InsightsViewModel
import io.github.hisham1404.kanakku.ui.model.MainTab
import io.github.hisham1404.kanakku.ui.model.TransactionFilter
import io.github.hisham1404.kanakku.ui.onboarding.LockSetupRoute
import io.github.hisham1404.kanakku.ui.onboarding.LockSetupViewModel
import io.github.hisham1404.kanakku.ui.onboarding.NameAccountsRoute
import io.github.hisham1404.kanakku.ui.onboarding.NameAccountsViewModel
import io.github.hisham1404.kanakku.ui.onboarding.ScanRoute
import io.github.hisham1404.kanakku.ui.onboarding.ScanViewModel
import io.github.hisham1404.kanakku.ui.onboarding.SmsAccessRoute
import io.github.hisham1404.kanakku.ui.quickadd.QuickAddRoute
import io.github.hisham1404.kanakku.ui.quickadd.QuickAddViewModel
import io.github.hisham1404.kanakku.ui.review.ReviewRoute
import io.github.hisham1404.kanakku.ui.review.ReviewViewModel
import io.github.hisham1404.kanakku.ui.settings.AccountsAndCardsRoute
import io.github.hisham1404.kanakku.ui.settings.AccountsAndCardsViewModel
import io.github.hisham1404.kanakku.ui.settings.DataCheckRoute
import io.github.hisham1404.kanakku.ui.settings.DataCheckViewModel
import io.github.hisham1404.kanakku.ui.settings.SettingsRoute
import io.github.hisham1404.kanakku.ui.settings.SettingsViewModel
import io.github.hisham1404.kanakku.ui.settings.YouRoute
import io.github.hisham1404.kanakku.ui.settings.YouViewModel
import io.github.hisham1404.kanakku.ui.transaction.TransactionDetailRoute
import io.github.hisham1404.kanakku.ui.transaction.TransactionDetailViewModel
import io.github.hisham1404.kanakku.ui.transactions.TransactionsRoute
import io.github.hisham1404.kanakku.ui.transactions.TransactionsViewModel
import io.github.hisham1404.kanakku.ui.unknown.UnknownMessagesRoute
import io.github.hisham1404.kanakku.ui.unknown.UnknownMessagesViewModel

/**
 * The app's navigation: one back stack of [Route]s, shown by Navigation 3's NavDisplay. The
 * last route is on screen; system Back (the button or the edge swipe) removes it.
 */
@Composable
fun KanakkuNavigation(
    dependencies: UiDependencies,
    modifier: Modifier = Modifier,
) {
    // The back stack is saved with kotlinx.serialization, so it survives turning the phone and
    // Android stopping the app in the background. It starts on setup step 1 until setup has
    // been finished once, and on Home after that.
    val backStack = rememberSerializable(serializer = NavBackStackSerializer(Route.serializer())) {
        val start = if (dependencies.settings.setupFinished.value) Route.Home else Route.Onboarding(step = 1)
        NavBackStack<Route>(start)
    }
    // remember keeps one Navigator across redraws, made again only if the back stack changes.
    val navigator = remember(backStack) { Navigator(backStack) }
    val sheetStrategy = remember { BottomSheetSceneStrategy<Route>() }

    NavDisplay(
        backStack = backStack,
        modifier = modifier,
        onBack = navigator::goBack,
        // Each entry keeps its own saved UI state (scroll positions) and its own ViewModels,
        // and both are dropped when its route leaves the back stack.
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        // A sheet route shows over the screen below it; every other route fills the screen.
        sceneStrategies = listOf(sheetStrategy, SinglePaneSceneStrategy()),
        entryProvider = { route -> entryFor(route, navigator, dependencies) },
    )
}

/**
 * Tabs switch in place, with no slide, so the bottom navigation stays still. Pushed screens
 * keep NavDisplay's own animation. Navigation 3 takes these from the screen on top: the tab
 * being opened, or the one being left.
 */
private val TabTransitions: Map<String, Any> =
    NavDisplay.transitionSpec { EnterTransition.None togetherWith ExitTransition.None } +
        NavDisplay.popTransitionSpec { EnterTransition.None togetherWith ExitTransition.None } +
        NavDisplay.predictivePopTransitionSpec { _ -> EnterTransition.None togetherWith ExitTransition.None }

/**
 * What each route shows. The `when` must cover every route, and the compiler checks it.
 *
 * `viewModel { ... }` makes a screen's ViewModel the first time and hands back the same one
 * after that. Each entry has its own ViewModel store (the decorator above), so the ViewModel
 * lives until its route leaves the back stack.
 */
private fun entryFor(
    route: Route,
    navigator: Navigator,
    dependencies: UiDependencies,
): NavEntry<Route> = when (route) {
    Route.Home -> NavEntry(route, metadata = TabTransitions) {
        HomeRoute(
            viewModel = viewModel {
                // One month choice for Home, Transactions and Insights (decision 17).
                HomeViewModel(dependencies.ledger, dependencies.settings, dependencies.clock, dependencies.month)
            },
            onSelectTab = navigator::selectTab,
            // The hero is the month's spend, so it opens the list that adds up to it.
            onOpenTransactions = { navigator.open(Route.Transactions(TransactionFilter.Spend)) },
            onOpenReview = { navigator.open(Route.Review) },
            // Cards have no screen of their own yet: a bill opens the Accounts tab.
            onOpenCard = { navigator.selectTab(MainTab.Accounts) },
            onOpenUnknownMessages = { navigator.open(Route.UnknownMessages) },
            onOpenSettings = { navigator.open(Route.Settings) },
            onAddCashSpend = { navigator.open(Route.QuickAdd) },
        )
    }
    is Route.Transactions -> NavEntry(route, metadata = TabTransitions) {
        TransactionsRoute(
            viewModel = viewModel {
                TransactionsViewModel(dependencies.ledger, dependencies.clock, route.filter, dependencies.month)
            },
            onSelectTab = navigator::selectTab,
            onOpenTransaction = { id -> navigator.open(Route.TransactionDetail(id)) },
        )
    }
    Route.Accounts -> NavEntry(route, metadata = TabTransitions) {
        AccountsRoute(
            viewModel = viewModel {
                AccountsViewModel(dependencies.ledger, dependencies.clock, dependencies.appScope)
            },
            onSelectTab = navigator::selectTab,
        )
    }
    Route.Insights -> NavEntry(route, metadata = TabTransitions) {
        InsightsRoute(
            viewModel = viewModel {
                InsightsViewModel(dependencies.ledger, dependencies.clock, dependencies.month)
            },
            onSelectTab = navigator::selectTab,
            onOpenNotSpend = { navigator.open(Route.Transactions(TransactionFilter.NotSpend)) },
        )
    }
    is Route.TransactionDetail -> NavEntry(route) {
        TransactionDetailRoute(
            viewModel = viewModel {
                TransactionDetailViewModel(dependencies.ledger, route.transactionId, dependencies.appScope)
            },
            onBack = navigator::goBack,
        )
    }
    Route.Review -> NavEntry(route) {
        ReviewRoute(
            viewModel = viewModel {
                ReviewViewModel(dependencies.ledger, dependencies.clock, dependencies.appScope)
            },
            onClose = navigator::goBack,
            onBackToHome = { navigator.selectTab(MainTab.Home) },
        )
    }
    Route.UnknownMessages -> NavEntry(route) {
        UnknownMessagesRoute(
            viewModel = viewModel {
                UnknownMessagesViewModel(dependencies.ledger, dependencies.clock, dependencies.appScope)
            },
            onBack = navigator::goBack,
        )
    }
    Route.Settings -> NavEntry(route) {
        SettingsRoute(
            viewModel = viewModel {
                SettingsViewModel(
                    settings = dependencies.settings,
                    appLock = dependencies.appLock,
                    ledger = dependencies.ledger,
                    inbox = dependencies.inbox,
                )
            },
            onBack = navigator::goBack,
            onOpenYou = { navigator.open(Route.You) },
            onOpenAccountsAndCards = { navigator.open(Route.AccountsAndCards) },
            onOpenUnknownMessages = { navigator.open(Route.UnknownMessages) },
            onOpenDataCheck = { navigator.open(Route.DataCheck) },
        )
    }
    Route.You -> NavEntry(route) {
        YouRoute(
            viewModel = viewModel { YouViewModel(dependencies.settings, dependencies.appScope) },
            onBack = navigator::goBack,
        )
    }
    Route.AccountsAndCards -> NavEntry(route) {
        AccountsAndCardsRoute(
            viewModel = viewModel {
                AccountsAndCardsViewModel(dependencies.accounts, dependencies.appScope)
            },
            onBack = navigator::goBack,
        )
    }
    Route.DataCheck -> NavEntry(route) {
        // The one screen on the real database while the others show sample data, so it reads the
        // app's container rather than [dependencies]. The database opens on a background thread
        // when the counts are first watched (AppContainer.dataCheck).
        val container = LocalContext.current.appContainer
        DataCheckRoute(
            viewModel = viewModel { DataCheckViewModel(container.dataCheck()) },
            onBack = navigator::goBack,
        )
    }
    Route.QuickAdd -> NavEntry(route, metadata = BottomSheetSceneStrategy.bottomSheet()) {
        QuickAddRoute(
            viewModel = viewModel {
                QuickAddViewModel(dependencies.ledger, dependencies.clock, dependencies.appScope)
            },
        )
    }
    is Route.Onboarding -> NavEntry(route) {
        OnboardingEntry(step = route.step, navigator = navigator, dependencies = dependencies)
    }
}

/**
 * The four setup steps. Steps 1 to 2 and 3 to 4 are pushed, so Back returns to the step before.
 * The finished read (step 2) is replaced by the next step, so Back skips it. The end of setup
 * leaves Home alone on the back stack.
 */
@Composable
private fun OnboardingEntry(step: Int, navigator: Navigator, dependencies: UiDependencies) {
    when (step) {
        1 -> SmsAccessRoute(
            onGranted = { navigator.open(Route.Onboarding(step = 2)) },
            // Without SMS access there is nothing to read or name yet, so on to the lock.
            onNotNow = { navigator.open(Route.Onboarding(step = 4)) },
        )
        2 -> ScanRoute(
            viewModel = viewModel { ScanViewModel(dependencies.inbox) },
            onDone = { foundAccounts ->
                // Only while this step is still on top: Back may have left it during the read.
                if (navigator.current == Route.Onboarding(step = 2)) {
                    navigator.replace(Route.Onboarding(step = if (foundAccounts) 3 else 4))
                }
            },
            onSkip = { navigator.replace(Route.Onboarding(step = 4)) },
        )
        3 -> NameAccountsRoute(
            viewModel = viewModel {
                NameAccountsViewModel(dependencies.inbox, dependencies.accounts, dependencies.appScope)
            },
            onContinue = { navigator.open(Route.Onboarding(step = 4)) },
        )
        else -> LockSetupRoute(
            viewModel = viewModel { LockSetupViewModel(dependencies.settings, dependencies.appLock) },
            onFinished = { navigator.resetTo(Route.Home) },
        )
    }
}
