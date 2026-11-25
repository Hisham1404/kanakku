package io.github.hisham1404.kanakku.ui.components

import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.theme.KanakkuShapes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import kotlinx.coroutines.launch

/**
 * Where a screen's short messages show, above the bottom bar: "Couldn’t save that. Try again.",
 * or "Marked paid" with Undo. A bar in ink with its words in onInk, like a primary button, with
 * the field's 12 dp corners. Pass it to [KanakkuScreen] or [TabScreen].
 *
 * [hostState] is the message queue. A screen keeps one with `remember { SnackbarHostState() }`
 * and calls its `showSnackbar`, which waits until the message has gone.
 */
@Composable
fun KanakkuSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    val colors = KanakkuTheme.colors
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        Snackbar(
            snackbarData = data,
            shape = KanakkuShapes.field,
            containerColor = colors.ink,
            contentColor = colors.onInk,
            actionColor = colors.onInk,
            actionContentColor = colors.onInk,
        )
    }
}

/**
 * Says "Couldn’t save that. Try again." once each time [saveFailed] turns true (decision 41), then
 * calls [onShown] so the ViewModel can clear it. Whatever you typed stays where it was: the screen
 * changes nothing else.
 *
 * It draws nothing itself; the message shows in [hostState]'s [KanakkuSnackbarHost].
 */
@Composable
fun SaveFailedMessage(saveFailed: Boolean, hostState: SnackbarHostState, onShown: () -> Unit) {
    val message = stringResource(R.string.save_failed)
    // rememberUpdatedState keeps the latest onShown without starting the effect again.
    val currentOnShown by rememberUpdatedState(onShown)
    // The screen's own scope: clearing the flag starts the effect again, which would otherwise
    // take the message away as soon as it showed.
    val scope = rememberCoroutineScope()
    // LaunchedEffect runs its block after drawing, again whenever saveFailed changes, like
    // useEffect in React.
    LaunchedEffect(saveFailed) {
        if (saveFailed) {
            scope.launch { hostState.showSnackbar(message) }
            currentOnShown()
        }
    }
}
