package io.github.hisham1404.kanakku.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import io.github.hisham1404.kanakku.ui.components.KanakkuBottomSheet

/**
 * Slides the sheet down, then removes its route. A sheet's Save or Close button calls it
 * (design kit 6.18). A CompositionLocal hands a value down the UI tree without passing it
 * through every function, like React context.
 */
val LocalCloseSheet = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * Shows a route whose entry carries [bottomSheet] metadata as a modal bottom sheet over the
 * screen below it, instead of replacing that screen (QuickAdd over Home).
 *
 * Navigation 3 asks each scene strategy in turn how to show the back stack; this one answers
 * only when the last entry is a sheet, and the next strategy handles everything else.
 */
class BottomSheetSceneStrategy<T : Any> : SceneStrategy<T> {

    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val last = entries.lastOrNull() ?: return null
        if (last.metadata[SHEET_KEY] != true) return null
        val below = entries.dropLast(1)
        return BottomSheetScene(
            key = last.contentKey,
            entry = last,
            previousEntries = below,
            overlaidEntries = below,
            onBack = onBack,
        )
    }

    // A companion object holds what belongs to the class itself, like static members in Java.
    companion object {
        private const val SHEET_KEY = "kanakku.bottomSheet"

        /** Entry metadata that marks a route as a bottom sheet. */
        fun bottomSheet(): Map<String, Any> = mapOf(SHEET_KEY to true)
    }
}

/**
 * One sheet over the entries below it. Back, a swipe down or a tap on the scrim closes it
 * through [onBack], which removes its route from the back stack.
 */
private class BottomSheetScene<T : Any>(
    override val key: Any,
    private val entry: NavEntry<T>,
    override val previousEntries: List<NavEntry<T>>,
    override val overlaidEntries: List<NavEntry<T>>,
    private val onBack: () -> Unit,
) : OverlayScene<T> {

    override val entries: List<NavEntry<T>> = listOf(entry)

    override val content: @Composable () -> Unit = {
        // The sheet lives in its own window. Hand the entry the screen's lifecycle owner, as
        // Navigation 3's own dialog scene does, so the entry starts and stops with the screen.
        val lifecycleOwner = LocalLifecycleOwner.current
        KanakkuBottomSheet(onDismissRequest = onBack) { close ->
            CompositionLocalProvider(
                LocalLifecycleOwner provides lifecycleOwner,
                LocalCloseSheet provides close,
            ) {
                entry.Content()
            }
        }
    }

    // Navigation 3 compares scenes to tell whether the screen changed, so two sheets for the
    // same entry over the same entries count as one.
    override fun equals(other: Any?): Boolean =
        other is BottomSheetScene<*> &&
            key == other.key &&
            entry == other.entry &&
            previousEntries == other.previousEntries &&
            overlaidEntries == other.overlaidEntries

    override fun hashCode(): Int =
        listOf(key, entry, previousEntries, overlaidEntries).hashCode()
}
