package io.github.hisham1404.kanakku.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.ui.components.KanakkuScreen
import io.github.hisham1404.kanakku.ui.components.OnboardingTopRow
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

// The parts the four setup steps share (the Onboarding boards and design kit 6.19).

/**
 * The frame of a setup step: the wordmark and "N of 4" at the top, the step's [content] in the
 * middle, and [actions] pinned at the bottom. The middle scrolls when the screen is too short,
 * for example while the keyboard is open, and the actions stay in view.
 *
 * `ColumnScope.() -> Unit` means [content] runs inside a Column, so it can use Column-only
 * modifiers. [snackbarHost] shows a short message, as on [KanakkuScreen].
 */
@Composable
fun OnboardingStep(
    step: Int,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    KanakkuScreen(modifier = modifier, snackbarHost = snackbarHost) { padding ->
        // Modifiers apply in order, left to right, like CSS rules: size, then padding, and so on.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            OnboardingTopRow(step = step)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                content = content,
            )
            actions()
        }
    }
}

/** A step's headline, 28/34 bold, 24 dp under the top row. */
@Composable
fun StepHeadline(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = KanakkuType.headline,
        color = KanakkuTheme.colors.ink,
        modifier = modifier
            .padding(start = 20.dp, top = 24.dp, end = 20.dp)
            .semantics { heading() },
    )
}

/**
 * The line under a headline, 16/24 in ink-2, 8 dp under it.
 *
 * @param balanced true to even out the lines' lengths, as the board does for a longer line.
 */
@Composable
fun StepBody(text: String, modifier: Modifier = Modifier, balanced: Boolean = false) {
    Text(
        text = text,
        style = if (balanced) KanakkuType.body.copy(lineBreak = LineBreak.Heading) else KanakkuType.body,
        color = KanakkuTheme.colors.ink2,
        modifier = modifier.padding(start = 20.dp, top = 8.dp, end = 20.dp),
    )
}

/**
 * A line with a 24 dp ink glyph centred in a 40 dp slot, then 16/22 medium words: a promise on
 * step 1, a count on step 2. 56 dp tall, 64 when the words take two lines.
 */
@Composable
fun GlyphLine(glyph: ImageVector, text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = KanakkuSizes.rowOneLine)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
    ) {
        Box(Modifier.width(KanakkuSizes.tile), contentAlignment = Alignment.Center) {
            KanakkuIcon(glyph, size = 24.dp, tint = KanakkuTheme.colors.ink)
        }
        Text(text = text, style = KanakkuType.rowTitle, color = KanakkuTheme.colors.ink)
    }
}

/**
 * A calm note that appears after something did not go as planned, such as SMS access refused.
 * Screen readers announce it when it appears (a polite live region), without cutting in.
 */
@Composable
fun StepNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = KanakkuType.body,
        color = KanakkuTheme.colors.ink2,
        modifier = modifier
            .padding(start = 20.dp, top = 16.dp, end = 20.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}
