package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType
import kotlinx.coroutines.delay

// Empty and lock states are the only places where content is centred (design kit 6.20). No
// illustrations: a ringed glyph, a headline, one line, one button.

/** A 72 dp circle with a 2 dp ink ring around a 32 dp glyph: check, lock or fingerprint. */
@Composable
fun GlyphCircle(glyph: ImageVector, modifier: Modifier = Modifier) {
    val colors = KanakkuTheme.colors
    // Modifiers apply in order, left to right, like CSS rules: size, then shape, then fill, and so on.
    Box(
        modifier = modifier
            .size(KanakkuSizes.stateCircle)
            .border(2.dp, colors.ink, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        KanakkuIcon(glyph, size = 32.dp, tint = colors.ink)
    }
}

/**
 * An empty state, centred (design kit 6.20): the ringed [glyph], a 28/34 headline 24 dp under
 * it, and one ink-2 line 8 dp under that, wrapped into lines of even length. ReviewDone: check,
 * "All caught up". Pin its one button to the bottom with [PinnedActions].
 */
@Composable
fun EmptyState(
    glyph: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlyphCircle(glyph)
        Text(
            text = title,
            style = KanakkuType.headline,
            color = KanakkuTheme.colors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(top = 24.dp)
                .semantics { heading() },
        )
        Text(
            text = body,
            // LineBreak.Heading evens out the lines' lengths, like CSS `text-wrap: balance` on
            // the board, so the line does not end on one lonely word.
            style = KanakkuType.body.copy(lineBreak = LineBreak.Heading),
            color = KanakkuTheme.colors.ink2,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/**
 * The lock screen's centre (design kit 6.20): the [title] ("Kanakku is locked"), then 24 dp lower
 * the fingerprint button, a ringed fingerprint with "Unlock" 12 dp under it. The wordmark sits
 * above and "Use screen lock instead" is pinned below, both placed by the screen.
 *
 * @param glyph the ringed glyph: the fingerprint, or the lock on a phone with only a screen lock.
 */
@Composable
fun LockPrompt(
    title: String,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
    unlockLabel: String = stringResource(R.string.unlock),
    glyph: ImageVector = KanakkuGlyphs.Fingerprint,
) {
    val colors = KanakkuTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = KanakkuType.headline,
            color = colors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Column(
            modifier = Modifier
                .padding(top = 24.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClick = onUnlock),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlyphCircle(glyph)
            Text(text = unlockLabel, style = KanakkuType.button, color = colors.ink)
        }
    }
}

/**
 * A screen whose data is still on its way (decision 27): the database opens on the first read,
 * which can take a moment. Nothing shows for the first [delayMillis], so a quick load never
 * flashes; then a quiet "Loading" in ink-2, centred in the space it is given.
 */
@Composable
fun LoadingState(modifier: Modifier = Modifier, delayMillis: Long = 400) {
    // remember keeps the flag between redraws. It starts true when there is no wait (previews).
    var showing by remember { mutableStateOf(delayMillis <= 0) }
    // LaunchedEffect(Unit) runs once, after the first drawing, like useEffect with no dependencies.
    LaunchedEffect(Unit) {
        delay(delayMillis)
        showing = true
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (showing) {
            Text(
                text = stringResource(R.string.loading),
                style = KanakkuType.secondary,
                color = KanakkuTheme.colors.ink2,
            )
        }
    }
}

@KanakkuPreviews
@Composable
private fun EmptyStatePreview() {
    PreviewSurface {
        EmptyState(
            glyph = KanakkuGlyphs.Check,
            title = "All caught up",
            body = "Kanakku will ask you here when it isn’t sure about a category.",
            modifier = Modifier.padding(vertical = 24.dp),
        )
    }
}

@KanakkuPreviews
@Composable
private fun LockPromptPreview() {
    PreviewSurface {
        LockPrompt(
            title = "Kanakku is locked",
            onUnlock = {},
            modifier = Modifier.padding(vertical = 24.dp),
        )
    }
}

@KanakkuPreviews
@Composable
private fun LoadingStatePreview() {
    PreviewSurface {
        LoadingState(modifier = Modifier.padding(vertical = 24.dp), delayMillis = 0)
    }
}
