package io.github.hisham1404.kanakku.ui.model

// An enum class is a fixed list of values, like a TypeScript string union.
/**
 * The four tab screens in the bottom navigation (design kit 6.5), in their order on screen.
 * Pushed screens (a transaction, Settings, Review) are not tabs: they show no navigation bar.
 */
enum class MainTab {
    Home,
    Transactions,
    Accounts,
    Insights,
}
