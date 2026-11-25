package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.hisham1404.kanakku.ui.model.MainTab

/**
 * The frame of the four tab screens: [KanakkuScreen] with the bottom navigation, [selectedTab]
 * marked. Pushed screens use [KanakkuScreen] alone, with no navigation.
 *
 * Draw it even while a screen's data is still loading (with empty [content]), so switching
 * tabs never flashes a blank page: the top bar and the navigation stay put. [snackbarHost] shows
 * a short message above the navigation, as on [KanakkuScreen].
 */
@Composable
fun TabScreen(
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    topBar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit = {},
) {
    KanakkuScreen(
        modifier = modifier,
        topBar = topBar,
        bottomBar = { KanakkuBottomNav(selected = selectedTab, onSelect = onSelectTab) },
        snackbarHost = snackbarHost,
        content = content,
    )
}
