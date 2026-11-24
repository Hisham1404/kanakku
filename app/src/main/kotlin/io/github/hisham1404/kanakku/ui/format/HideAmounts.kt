package io.github.hisham1404.kanakku.ui.format

import androidx.compose.runtime.compositionLocalOf

/**
 * True while the user has hidden amounts with the eye button on Home (design kit, section 5).
 *
 * This is the one switch for hidden mode. `KanakkuTheme(hideAmounts = ...)` sets it, and every
 * amount component (RowAmount, HeroAmount, DayTotal, the spendline and the rest) reads it, so
 * screens pass plain paise and never decide for themselves. Counts and dates stay visible.
 *
 * A CompositionLocal hands a value down the UI tree without threading it through every
 * function, much like React context. `compositionLocalOf` redraws only the parts that read it
 * when it changes.
 */
val LocalHideAmounts = compositionLocalOf { false }
