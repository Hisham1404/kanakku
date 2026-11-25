package io.github.hisham1404.kanakku.ui.navigation

import androidx.navigation3.runtime.NavKey
import io.github.hisham1404.kanakku.ui.model.MainTab
import io.github.hisham1404.kanakku.ui.model.TransactionFilter
import kotlinx.serialization.Serializable

/**
 * Every screen the app can show, one route each. The back stack is a plain list of these: the
 * last one is on screen, and Back removes it. Like URL paths in a web app, but typed.
 *
 * `@Serializable` lets the back stack be saved and restored when Android stops and restarts
 * the app in the background (kotlinx.serialization writes each route out). A route holds only
 * small values such as ids, never whole objects.
 *
 * A sealed interface is a closed set of cases, so a `when` over a Route must handle every
 * screen, and the compiler checks that. A `data object` is a route with no arguments.
 */
@Serializable
sealed interface Route : NavKey {
    // The four tabs, with the bottom navigation.

    /** The Home tab. */
    @Serializable
    data object Home : Route

    /** The Transactions tab, opened on [filter]. */
    @Serializable
    data class Transactions(val filter: TransactionFilter = TransactionFilter.All) : Route

    /** The Accounts tab. */
    @Serializable
    data object Accounts : Route

    /** The Insights tab. */
    @Serializable
    data object Insights : Route

    // Pushed screens: a back arrow (or close) and no bottom navigation.

    /** One transaction, its original SMS and why its category was chosen. */
    @Serializable
    data class TransactionDetail(val transactionId: Long) : Route

    /**
     * The review inbox, one transaction at a time. When nothing is left it shows "All caught
     * up" (the ReviewDone board) in place, so that board needs no route of its own.
     */
    @Serializable
    data object Review : Route

    /** The bank SMS no template could read (the unknown queue). */
    @Serializable
    data object UnknownMessages : Route

    /** Settings, from the gear on Home. */
    @Serializable
    data object Settings : Route

    /** Counts from the database, for checking the phone (decision 11), from Settings. */
    @Serializable
    data object DataCheck : Route

    /** Your names on bank messages and your own UPI IDs (decision 16), from Settings. */
    @Serializable
    data object You : Route

    /**
     * Your accounts and cards, and the digits SMS named that are not one of them (decisions 26
     * and 43), from Settings. Its add and edit form opens in place, so it needs no route.
     */
    @Serializable
    data object AccountsAndCards : Route

    // A bottom sheet over the screen below it.

    /** Adding a cash spend, from the small button on Home. */
    @Serializable
    data object QuickAdd : Route

    // Before the app proper. The lock screen is not a route: KanakkuApp shows it in place of
    // the navigation, so Back can never step past it.

    /**
     * One of the four setup steps, numbered from 1: SMS access, the first read of the inbox,
     * naming what was found, and the lock.
     */
    @Serializable
    data class Onboarding(val step: Int) : Route
}

/** The tab a route belongs to, or null for a screen that is not a tab. */
val Route.tab: MainTab?
    get() = when (this) {
        Route.Home -> MainTab.Home
        is Route.Transactions -> MainTab.Transactions
        Route.Accounts -> MainTab.Accounts
        Route.Insights -> MainTab.Insights
        else -> null
    }

/** The route that opens a tab from the bottom navigation. */
val MainTab.route: Route
    get() = when (this) {
        MainTab.Home -> Route.Home
        MainTab.Transactions -> Route.Transactions()
        MainTab.Accounts -> Route.Accounts
        MainTab.Insights -> Route.Insights
    }
