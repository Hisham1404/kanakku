package io.github.hisham1404.kanakku.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

// The design boards are HTML at 412 x 892 CSS px, and 1 CSS px is 1 dp on the phone.
// Layouts never hard-code that width: they fill the screen and keep the 20 dp gutter.

// An object is a single shared instance, here used like a module of named constants.
/** Spacing steps from the design kit (section 4). Each name gives its size: `s12` is 12 dp. */
object Spacing {
    val s4 = 4.dp
    val s8 = 8.dp
    val s12 = 12.dp
    val s16 = 16.dp
    val s20 = 20.dp
    val s24 = 24.dp

    /** Every left edge sits 20 dp in from the screen's edge, and every right edge too. */
    val gutter = 20.dp
}

/** Sizes that recur across screens (design kit, sections 4 and 6). */
object KanakkuSizes {
    /** A two-line row (title and second line). */
    val rowTwoLine = 64.dp

    /** A one-line row. */
    val rowOneLine = 56.dp

    /** A card bill row on Home. */
    val billRow = 60.dp

    /** A glyph tile in a row. */
    val tile = 40.dp

    /** The bigger glyph tile at the top of a detail or review screen. */
    val tileLarge = 56.dp

    /** The gap between a row's tile and its text. */
    val tileGap = 14.dp

    /** Where a row's text starts (gutter 20 + tile 40 + gap 14). Inset hairlines start here too. */
    val textColumnStart = 74.dp

    /** An icon button's touch target, which is also the minimum for anything tappable. */
    val touchTarget = 48.dp

    /** The pushed screen top bar, and the 8 + 48 that the Home header and tab title rows take. */
    val topBar = 56.dp

    /** The bottom navigation bar, without the gesture area under it. */
    val navBar = 64.dp

    /** Hairlines between rows and blocks. */
    val hairline = 1.dp

    /** The circle in empty and lock states. */
    val stateCircle = 72.dp
}

/** Corner shapes from the design kit (section 4). */
object KanakkuShapes {
    /** Glyph tiles. */
    val tile = RoundedCornerShape(12.dp)

    /** The 56 dp glyph tile on detail and review screens. */
    val tileLarge = RoundedCornerShape(16.dp)

    /** The small FAB. */
    val fab = RoundedCornerShape(12.dp)

    /** Buttons. */
    val button = RoundedCornerShape(16.dp)

    /** Wells (Original SMS) and the overdue band. */
    val well = RoundedCornerShape(16.dp)

    /** Outlined text fields. */
    val field = RoundedCornerShape(12.dp)

    /** Chips and the nav indicator: fully rounded ends. */
    val pill = CircleShape

    /** Modal bottom sheets: only the top corners are rounded. */
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
}
