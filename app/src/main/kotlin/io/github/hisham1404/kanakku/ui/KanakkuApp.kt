package io.github.hisham1404.kanakku.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import io.github.hisham1404.kanakku.ui.lock.LockRoute
import io.github.hisham1404.kanakku.ui.navigation.KanakkuNavigation
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme

/**
 * Everything the app shows, inside the theme: the lock screen while Kanakku is locked, and the
 * navigation otherwise.
 *
 * The lock screen takes the navigation's place instead of covering it, so while it shows, no
 * other screen is drawn, read aloud by a screen reader or reachable with Back.
 */
@Composable
fun KanakkuApp(dependencies: UiDependencies, modifier: Modifier = Modifier) {
    val settings = dependencies.settings
    // collectAsState, not the lifecycle-aware version: these keep listening in the background,
    // so a lock made while the app was away is already in place when it comes back.
    val loaded by settings.loaded.collectAsState()
    val lockOn by settings.appLockEnabled.collectAsState()
    val locked by dependencies.appLock.isLocked.collectAsState()
    // Holds the navigation's saved state (the back stack, scroll positions) while the lock screen
    // replaces it, so unlocking returns to the same screen.
    val savedScreens = rememberSaveableStateHolder()

    when {
        // Until the settings are read, the app cannot know whether the lock is on: show nothing.
        // Modifiers apply in order, left to right, like CSS rules: size, then fill.
        !loaded -> Box(
            modifier
                .fillMaxSize()
                .background(KanakkuTheme.colors.page),
        )
        lockOn && locked -> LockRoute(appLock = dependencies.appLock, modifier = modifier)
        else -> savedScreens.SaveableStateProvider(key = "app") {
            KanakkuNavigation(dependencies = dependencies, modifier = modifier)
        }
    }
}
