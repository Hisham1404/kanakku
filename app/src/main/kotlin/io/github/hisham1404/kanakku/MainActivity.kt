package io.github.hisham1404.kanakku

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.ui.KanakkuApp
import io.github.hisham1404.kanakku.ui.UiDependencies
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme

/** The app's only activity. Every screen is a Compose function shown inside it. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Draw behind the status bar and the gesture area; each screen keeps its content clear.
        enableEdgeToEdge()
        // The recent-apps list shows a plain card for Kanakku instead of a picture of its screen.
        setRecentsScreenshotEnabled(false)

        val appLock = UiDependencies.appLock
        // Follow the whole app going to the background and coming back. ProcessLifecycleOwner
        // reports the app as a whole, so moving between screens inside it does not count.
        appLock.watch(ProcessLifecycleOwner.get().lifecycle)
        // A fresh open always asks. Turning the phone rebuilds this activity with its saved
        // state (savedInstanceState is not null then), and that does not ask again.
        if (savedInstanceState == null) appLock.lock()

        setContent {
            // The one hide-amounts switch (design kit 5). collectAsStateWithLifecycle turns the
            // setting's stream into Compose state, so flipping it redraws every amount, and it
            // stops listening while the app is in the background. `by` reads the state's value.
            val hideAmounts by UiDependencies.settings.hideAmounts.collectAsStateWithLifecycle()
            // Light or dark follows the phone's setting.
            KanakkuTheme(hideAmounts = hideAmounts) {
                KanakkuApp(dependencies = UiDependencies)
            }
        }
    }
}
