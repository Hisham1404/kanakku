package io.github.hisham1404.kanakku.ui.navigation

import io.github.hisham1404.kanakku.ui.model.MainTab
import io.github.hisham1404.kanakku.ui.model.TransactionFilter
import org.junit.Test
import kotlin.test.assertEquals

/** The back stack rules: Home stays at the bottom, double taps add nothing, Back stops at Home. */
class NavigatorTest {

    private val backStack = mutableListOf<Route>(Route.Home)
    private val navigator = Navigator(backStack)

    @Test
    fun aTabSitsOnTopOfHome() {
        navigator.selectTab(MainTab.Insights)
        assertEquals(listOf(Route.Home, Route.Insights), backStack)
    }

    @Test
    fun switchingTabsKeepsOnlyHomeBelow() {
        navigator.selectTab(MainTab.Insights)
        navigator.open(Route.Transactions(TransactionFilter.NotSpend))
        navigator.selectTab(MainTab.Accounts)
        assertEquals(listOf(Route.Home, Route.Accounts), backStack)
    }

    @Test
    fun homeTabGoesBackToHomeAlone() {
        navigator.selectTab(MainTab.Accounts)
        navigator.selectTab(MainTab.Home)
        assertEquals(listOf<Route>(Route.Home), backStack)
    }

    @Test
    fun theTabOnScreenDoesNothingEvenOnAnotherFilter() {
        navigator.open(Route.Transactions(TransactionFilter.Spend))
        navigator.selectTab(MainTab.Transactions)
        assertEquals(listOf(Route.Home, Route.Transactions(TransactionFilter.Spend)), backStack)
    }

    @Test
    fun aDoubleTapOpensOneScreen() {
        navigator.open(Route.TransactionDetail(7))
        navigator.open(Route.TransactionDetail(7))
        assertEquals(listOf(Route.Home, Route.TransactionDetail(7)), backStack)
    }

    @Test
    fun backReturnsToTheScreenThatOpenedIt() {
        navigator.selectTab(MainTab.Insights)
        navigator.open(Route.Transactions(TransactionFilter.NotSpend))
        navigator.goBack()
        assertEquals(Route.Insights, navigator.current)
    }

    @Test
    fun backOnHomeDoesNothing() {
        navigator.goBack()
        assertEquals(listOf<Route>(Route.Home), backStack)
    }

    @Test
    fun replaceSwapsOnlyTheTopScreen() {
        val setup = mutableListOf<Route>(Route.Onboarding(1), Route.Onboarding(2))
        Navigator(setup).replace(Route.Onboarding(3))
        assertEquals(listOf<Route>(Route.Onboarding(1), Route.Onboarding(3)), setup)
    }

    @Test
    fun backFromAReplacementSkipsTheReplacedScreen() {
        val setup = mutableListOf<Route>(Route.Onboarding(1), Route.Onboarding(2))
        val setupNavigator = Navigator(setup)
        setupNavigator.replace(Route.Onboarding(3))
        setupNavigator.goBack()
        assertEquals(Route.Onboarding(1), setupNavigator.current)
    }

    @Test
    fun resetToLeavesOneScreen() {
        val setup = mutableListOf<Route>(Route.Onboarding(1), Route.Onboarding(3), Route.Onboarding(4))
        Navigator(setup).resetTo(Route.Home)
        assertEquals(listOf<Route>(Route.Home), setup)
    }

    @Test
    fun resetToNeverEmptiesTheBackStack() {
        // A list that fails the test if it is ever left empty, as Navigation 3 requires.
        val setup = object : ArrayList<Route>(listOf(Route.Onboarding(1), Route.Onboarding(4))) {
            override fun removeAt(index: Int): Route {
                val removed = super.removeAt(index)
                check(isNotEmpty()) { "The back stack was left empty" }
                return removed
            }
        }
        Navigator(setup).resetTo(Route.Home)
        assertEquals(listOf<Route>(Route.Home), setup)
    }

    @Test
    fun routesKnowTheirTab() {
        assertEquals(MainTab.Transactions, Route.Transactions(TransactionFilter.ToReview).tab)
        assertEquals(null, Route.Settings.tab)
        assertEquals(Route.Transactions(), MainTab.Transactions.route)
    }
}
