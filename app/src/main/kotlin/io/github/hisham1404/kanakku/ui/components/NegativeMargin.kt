package io.github.hisham1404.kanakku.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset

/**
 * Lets an element spill [horizontal] dp past each side, and [vertical] dp past the top and the
 * bottom, of the space it takes in the layout: a negative CSS margin. The boards use them so a
 * 48 dp touch target lines up with smaller text, like "Change" on the transaction screen.
 *
 * Compose's padding cannot be negative (it throws), so this measures the element with that much
 * more room, tells the parent it is that much smaller, and places it that far up and to the
 * left. `layout` is how a modifier takes part in measuring, like a tiny custom layout.
 */
fun Modifier.negativeMargin(horizontal: Dp = 0.dp, vertical: Dp = 0.dp): Modifier =
    layout { measurable, constraints ->
        val x = horizontal.roundToPx()
        val y = vertical.roundToPx()
        val placeable = measurable.measure(constraints.offset(horizontal = 2 * x, vertical = 2 * y))
        val width = (placeable.width - 2 * x).coerceAtLeast(0)
        val height = (placeable.height - 2 * y).coerceAtLeast(0)
        layout(width, height) {
            placeable.place(-x, -y)
        }
    }
