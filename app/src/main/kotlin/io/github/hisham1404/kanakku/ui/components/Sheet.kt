package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.theme.KanakkuShapes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType
import kotlinx.coroutines.launch

/**
 * A modal bottom sheet (design kit 6.18): the page colour with 28 dp top corners over the scrim,
 * the drag handle, then [content] between the gutters. [content] ends right above the gesture
 * area, and never less than 16 dp above the screen's bottom edge. It covers the bottom
 * navigation, and screen readers stay inside it until it closes.
 *
 * Show it while a state flag is true, and set the flag false in [onDismissRequest]. A swipe
 * down, a tap on the scrim or Back calls it at once. For a button such as Save, call the `close`
 * function that [content] is given: it slides the sheet down first, then calls [onDismissRequest].
 *
 * ```
 * if (showCashSheet) {
 *     KanakkuBottomSheet(onDismissRequest = { showCashSheet = false }) { close ->
 *         PrimaryButton(text = "Save", onClick = { save(); close() })
 *     }
 * }
 * ```
 *
 * Material marks its sheet API as experimental, so it may still change. `@OptIn` accepts that
 * here, and the sheet's state stays inside this function, so screens need no opt-in of their own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KanakkuBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    val colors = KanakkuTheme.colors
    // Remembered, so it survives redraws. It opens straight to full height, with no half-open stop.
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    // A coroutine scope that lives as long as the sheet: the slide-down animation takes time, so
    // it runs in a coroutine (Kotlin's version of an async task) instead of blocking the screen.
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (!sheetState.isVisible) onDismissRequest()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = KanakkuShapes.sheet,
        containerColor = colors.page,
        contentColor = colors.ink,
        tonalElevation = 0.dp,
        scrimColor = colors.scrim,
        dragHandle = { SheetHandle() },
        // WindowInsets are the parts of the screen the system uses, such as the gesture area.
        // Material keeps the content clear of them; union takes the larger of the two on each
        // side, so the content also stays 16 dp off the edge on a phone that reports none.
        contentWindowInsets = {
            BottomSheetDefaults.modalWindowInsets.union(WindowInsets(bottom = 16.dp))
        },
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            content(close)
        }
    }
}

/** The sheet's drag handle: 32 x 4 dp, radius 2, ink-3 at 40%, 12 dp above and 8 below. */
@Composable
fun SheetHandle(modifier: Modifier = Modifier) {
    // Modifiers apply in order, left to right, like CSS rules: size, then shape, then fill, and so on.
    Box(
        modifier
            .padding(top = 12.dp, bottom = 8.dp)
            .size(width = 32.dp, height = 4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(KanakkuTheme.colors.ink3.copy(alpha = 0.4f)),
    )
}

/** A sheet's title, 18/24 bold: "Add cash spend". */
@Composable
fun SheetTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = KanakkuType.section,
        modifier = modifier.semantics { heading() },
    )
}

/**
 * The cash sheet's number pad (design kit 6.18): three columns of 56 dp keys with no fill,
 * 24/32 medium digits; the bottom row is the decimal point, 0 and delete.
 */
@Composable
fun NumberPad(
    onDigit: (Int) -> Unit,
    onDecimalPoint: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9)).forEach { digits ->
            Row(Modifier.fillMaxWidth()) {
                digits.forEach { digit ->
                    PadKey(onClick = { onDigit(digit) }, modifier = Modifier.weight(1f)) {
                        Text(text = digit.toString(), style = KanakkuType.numberKey)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            val pointDescription = stringResource(R.string.cd_decimal_point)
            PadKey(
                onClick = onDecimalPoint,
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = pointDescription },
            ) {
                Text(text = ".", style = KanakkuType.numberKey)
            }
            PadKey(onClick = { onDigit(0) }, modifier = Modifier.weight(1f)) {
                Text(text = "0", style = KanakkuType.numberKey)
            }
            val deleteDescription = stringResource(R.string.cd_delete)
            PadKey(
                onClick = onDelete,
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = deleteDescription },
            ) {
                KanakkuIcon(KanakkuGlyphs.Backspace, size = 24.dp)
            }
        }
    }
}

@Composable
private fun PadKey(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

// A sheet only appears over a running screen, so the preview shows what goes inside one. A
// preview has no gesture area, so the sheet would keep its 16 dp minimum under the content.
@KanakkuPreviews
@Composable
private fun SheetContentPreview() {
    PreviewSurface {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            SheetHandle(Modifier.align(Alignment.CenterHorizontally))
            SheetTitle("Add cash spend")
            LargeAmount(paise = 24_000, showCaret = true, modifier = Modifier.padding(top = 8.dp))
            NumberPad(
                onDigit = {},
                onDecimalPoint = {},
                onDelete = {},
                modifier = Modifier.padding(top = 8.dp),
            )
            PrimaryButton(text = "Save", onClick = {}, modifier = Modifier.padding(top = 12.dp))
        }
    }
}
