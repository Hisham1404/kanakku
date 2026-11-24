package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.theme.KanakkuShapes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme

/**
 * Home's small add button for a cash spend (design kit 6.13): 40 dp, radius 12, peach, an ink
 * plus, and the only shadow in the app (light only; dark has no shadows).
 *
 * It takes 48 dp in the layout so it is easy to tap. On Home it sits at the right gutter,
 * centred on the quiet text link's row.
 *
 * @param contentDescription the spoken name; "Add cash spend" unless given.
 */
@Composable
fun SmallFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = stringResource(R.string.cd_add_cash_spend),
) {
    val colors = KanakkuTheme.colors
    // A plain Modifier adds nothing, so the shadow is left out in dark.
    val shadow = if (colors.isDark) {
        Modifier
    } else {
        Modifier.dropShadow(
            shape = KanakkuShapes.fab,
            shadow = Shadow(radius = 3.dp, color = colors.fabShadow, offset = DpOffset(0.dp, 1.dp)),
        )
    }
    // Modifiers apply in order, like CSS rules; then() adds the shadow (or nothing) into the chain.
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(40.dp)
            .then(shadow)
            .clip(KanakkuShapes.fab)
            .background(colors.accentSoft)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        KanakkuIcon(KanakkuGlyphs.Plus, size = 24.dp, tint = colors.ink)
    }
}

@KanakkuPreviews
@Composable
private fun SmallFabPreview() {
    PreviewSurface {
        Box(Modifier.padding(20.dp)) {
            SmallFab(onClick = {})
        }
    }
}
