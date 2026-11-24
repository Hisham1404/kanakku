package io.github.hisham1404.kanakku.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Kanakku's colour tokens (design kit, section 3). One navy ink carries text, numbers and icons.
 * Marigold appears only where something needs you, peach only means "selected", and red only
 * marks an overdue bill. There is no green, blue or purple, and no gradients.
 *
 * In a composable, read them with `KanakkuTheme.colors`, for example `KanakkuTheme.colors.ink`.
 */
@Immutable // Tells Compose this never changes after it is made, so it can skip work.
data class KanakkuColors(
    /** The screen background and sheets. */
    val page: Color,
    /** Glyph tiles, unselected chips, the search field, wells (Original SMS), the progress track. */
    val inset: Color,
    /** Insights category bars only. */
    val bar: Color,
    /** Hairlines, the nav's top line, the chart baseline. */
    val line: Color,
    /** Text, numbers, icons, this month's spendline, primary buttons. */
    val ink: Color,
    /** Secondary text, inactive nav icons and labels, muted not-spend amounts. */
    val ink2: Color,
    /** Decoration only: chevrons, last month's line, the today guide, field borders. Never text. */
    val ink3: Color,
    /** Marigold fills only: the today dot and review dots. Never text, never a stroke. */
    val accent: Color,
    /** "Selected": the nav indicator and the selected chip; also the small FAB's container. */
    val accentSoft: Color,
    /** The overdue bill only: its text and icon. */
    val danger: Color,
    /** The overdue bill's band behind its row. */
    val dangerSoft: Color,
    /** Behind a modal sheet. */
    val scrim: Color,
    /** Content drawn on an ink fill: primary button text, the switch thumb, the checkbox tick. */
    val onInk: Color,
    /** The ring around a marigold dot: ink on the light page, page colour on the dark one. */
    val accentRing: Color,
    /** The small FAB's shadow, the only shadow in the app; transparent in dark, which has none. */
    val fabShadow: Color,
    /** True for the dark palette. A few parts are drawn differently in dark (the review dot). */
    val isDark: Boolean,
)

/** The light palette. */
val LightColors = KanakkuColors(
    page = Color(0xFFFFFFFF),
    inset = Color(0xFFF3F4F8),
    bar = Color(0xFFE8EAF2),
    line = Color(0xFFE2E4EC),
    ink = Color(0xFF1D2440),
    ink2 = Color(0xFF585E7D),
    ink3 = Color(0xFF7C819C),
    accent = Color(0xFFF2A33A),
    accentSoft = Color(0xFFFDEBD3),
    danger = Color(0xFFB93A31),
    dangerSoft = Color(0xFFFBE4E1),
    scrim = Color(0xFF0F1324).copy(alpha = 0.45f),
    onInk = Color(0xFFFFFFFF),
    accentRing = Color(0xFF1D2440),
    fabShadow = Color(0xFF1D2440).copy(alpha = 0.12f),
    isDark = false,
)

/** The dark palette, composed for dark rather than inverted. */
val DarkColors = KanakkuColors(
    page = Color(0xFF0F1324),
    inset = Color(0xFF1F2540),
    bar = Color(0xFF262C4A),
    line = Color(0xFF2A3050),
    ink = Color(0xFFEEF0F6),
    ink2 = Color(0xFFA7ACC4),
    ink3 = Color(0xFF7A809C),
    accent = Color(0xFFF4AE4E),
    accentSoft = Color(0xFF3A2E1C),
    danger = Color(0xFFFF8A80),
    dangerSoft = Color(0xFF3A1F22),
    scrim = Color(0xFF0F1324).copy(alpha = 0.45f),
    onInk = Color(0xFF0F1324),
    accentRing = Color(0xFF0F1324),
    fabShadow = Color.Transparent,
    isDark = true,
)

/**
 * The palette in use. A CompositionLocal hands a value down the UI tree without passing it
 * through every function, much like React context. [KanakkuTheme] sets it.
 */
val LocalKanakkuColors = staticCompositionLocalOf { LightColors }
