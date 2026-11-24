package io.github.hisham1404.kanakku.ui.navigation

import io.github.hisham1404.kanakku.ui.model.MainTab

/**
 * Moves around the app by changing the back stack: the list of routes whose last entry is on
 * screen. It is plain Kotlin, so its rules are unit tested.
 *
 * Home always stays at the bottom, so Back from any tab goes to Home, and Back on Home leaves
 * the app, as Android users expect.
 */
class Navigator(private val backStack: MutableList<Route>) {

    /** The route on screen. */
    val current: Route get() = backStack.last()

    /**
     * Shows [tab] from the bottom navigation: everything above Home goes, then the tab is added.
     * Tapping the tab already on screen does nothing, even when it is open on another filter.
     */
    fun selectTab(tab: MainTab) {
        if (current.tab == tab) return
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        if (backStack[0] != Route.Home) backStack[0] = Route.Home
        if (tab != MainTab.Home) backStack.add(tab.route)
    }

    /** Opens [route] on top of the current screen. A second tap on the same thing does nothing. */
    fun open(route: Route) {
        if (current != route) backStack.add(route)
    }

    /** Goes back one screen. On the first screen it does nothing, so Back leaves the app. */
    fun goBack() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    /**
     * Swaps the screen on top for [route], so Back skips the one it replaced: a finished read of
     * the inbox is not worth going back to.
     */
    fun replace(route: Route) {
        backStack[backStack.lastIndex] = route
    }

    /** Leaves [route] alone on the back stack: the end of setup opens Home with nothing behind it. */
    fun resetTo(route: Route) {
        // The bottom entry changes first and the rest go after, so the list is never empty on
        // the way: Navigation 3 needs at least one route at all times.
        backStack[0] = route
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }
}
