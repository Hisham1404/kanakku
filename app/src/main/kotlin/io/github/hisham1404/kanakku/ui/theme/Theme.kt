package io.github.hisham1404.kanakku.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import io.github.hisham1404.kanakku.ui.format.LocalHideAmounts

/**
 * Wraps the whole app (and every preview). It picks the light or dark palette from the phone's
 * setting, provides the hide-amounts switch, and sets up Material 3 so its built-in parts (text
 * fields, switches, sheets, ripples) draw in Kanakku's colours and type.
 *
 * @param hideAmounts the one hidden-amounts switch (design kit, section 5); see [LocalHideAmounts].
 */
@Composable
fun KanakkuTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    hideAmounts: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    // remember keeps a value across redraws, so the Material colours are built once per palette.
    val materialColors = remember(colors) { colors.toMaterialColors() }

    // CompositionLocalProvider hands these values to everything inside it, like a React context provider.
    CompositionLocalProvider(
        LocalKanakkuColors provides colors,
        LocalHideAmounts provides hideAmounts,
    ) {
        MaterialTheme(colorScheme = materialColors, typography = KanakkuMaterialTypography) {
            CompositionLocalProvider(
                LocalContentColor provides colors.ink,
                LocalTextStyle provides KanakkuType.body,
                content = content,
            )
        }
    }
}

/** Shortcuts to the current theme, like `MaterialTheme.colorScheme`: `KanakkuTheme.colors.ink`. */
object KanakkuTheme {
    /** The current palette, light or dark. */
    val colors: KanakkuColors
        @Composable @ReadOnlyComposable get() = LocalKanakkuColors.current

    /** True while amounts are hidden; see [LocalHideAmounts]. */
    val hideAmounts: Boolean
        @Composable @ReadOnlyComposable get() = LocalHideAmounts.current
}

// Maps the kit's tokens onto Material's colour roles. Every role is set, so no stock Material
// part can show its default purple, and every surface is the plain page colour (no tinting).
private fun KanakkuColors.toMaterialColors(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = ink,
        onPrimary = onInk,
        primaryContainer = accentSoft,
        onPrimaryContainer = ink,
        inversePrimary = page,
        secondary = ink,
        onSecondary = onInk,
        secondaryContainer = accentSoft,
        onSecondaryContainer = ink,
        tertiary = accent,
        onTertiary = accentRing,
        tertiaryContainer = accentSoft,
        onTertiaryContainer = ink,
        background = page,
        onBackground = ink,
        surface = page,
        onSurface = ink,
        surfaceVariant = inset,
        onSurfaceVariant = ink2,
        surfaceTint = page,
        inverseSurface = ink,
        inverseOnSurface = page,
        error = danger,
        onError = page,
        errorContainer = dangerSoft,
        onErrorContainer = danger,
        outline = ink3,
        outlineVariant = line,
        scrim = scrim,
        surfaceBright = page,
        surfaceDim = page,
        surfaceContainer = page,
        surfaceContainerHigh = page,
        surfaceContainerHighest = inset,
        surfaceContainerLow = page,
        surfaceContainerLowest = page,
    )
}
