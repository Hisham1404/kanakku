package io.github.hisham1404.kanakku.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme

/**
 * Shows a preview twice in Android Studio, once in the light palette and once in the dark one,
 * at the boards' 412 dp width. Put it on a preview function in place of `@Preview`.
 *
 * An annotation that carries other annotations like this is called a multipreview.
 */
@Preview(name = "Light", showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 412)
@Preview(
    name = "Dark",
    showBackground = true,
    backgroundColor = 0xFF0F1324,
    widthDp = 412,
    uiMode = Configuration.UI_MODE_NIGHT_YES or Configuration.UI_MODE_TYPE_NORMAL,
)
annotation class KanakkuPreviews

/**
 * Like [KanakkuPreviews], but for a whole screen at the boards' size, 412 x 892 dp, so the
 * bottom navigation sits where it does on the phone.
 */
@Preview(
    name = "Light",
    showBackground = true,
    backgroundColor = 0xFFFFFFFF,
    widthDp = 412,
    heightDp = 892,
)
@Preview(
    name = "Dark",
    showBackground = true,
    backgroundColor = 0xFF0F1324,
    widthDp = 412,
    heightDp = 892,
    uiMode = Configuration.UI_MODE_NIGHT_YES or Configuration.UI_MODE_TYPE_NORMAL,
)
annotation class KanakkuScreenPreviews

/**
 * Wraps preview content in [KanakkuTheme] on the page colour, as the app does. The theme picks
 * light or dark from the preview's night mode.
 */
@Composable
internal fun PreviewSurface(
    hideAmounts: Boolean = false,
    content: @Composable () -> Unit,
) {
    KanakkuTheme(hideAmounts = hideAmounts) {
        // A Modifier styles and sizes a composable; here it paints the page colour behind the content.
        Box(Modifier.background(KanakkuTheme.colors.page)) { content() }
    }
}
