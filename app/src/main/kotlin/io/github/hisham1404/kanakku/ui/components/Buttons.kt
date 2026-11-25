package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.ui.theme.KanakkuShapes
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * The primary button: full width, 52 dp, radius 16, an ink fill with page-coloured words
 * (design kit 6.14). One per screen at most.
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = KanakkuTheme.colors
    Button(
        onClick = onClick,
        // Modifiers apply in order, left to right, like CSS rules: size, then shape, then fill, and so on.
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp),
        enabled = enabled,
        shape = KanakkuShapes.button,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.ink,
            contentColor = colors.onInk,
            disabledContainerColor = colors.line,
            disabledContentColor = colors.ink2,
        ),
        // No shadow, even when pressed: the small FAB has the app's only shadow.
        elevation = null,
        contentPadding = PaddingValues(horizontal = 24.dp),
    ) {
        Text(text = text, style = KanakkuType.button)
    }
}

/**
 * A text button: ink words, 48 dp tall, no fill (design kit 6.14). "Skip for now".
 *
 * @param small 14/20 medium words, for the "Not money" and "Keep" buttons on Unknown messages.
 * @param contentDescription a fuller spoken name when the words alone are not enough, such as
 * "Keep, AX-ICICIT, Today, 7:58 am".
 * @param enabled false while it cannot act, such as Add before anything is typed: its words
 * turn ink-2, as a primary button's do.
 */
@Composable
fun KanakkuTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    contentDescription: String? = null,
    enabled: Boolean = true,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .height(KanakkuSizes.touchTarget)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
        colors = ButtonDefaults.textButtonColors(
            contentColor = KanakkuTheme.colors.ink,
            disabledContentColor = KanakkuTheme.colors.ink2,
        ),
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
        Text(text = text, style = if (small) KanakkuType.label else KanakkuType.button)
    }
}

/**
 * The outlined button, used rarely: 48 dp, a 1 dp ink-3 border, radius 16, ink words (design
 * kit 6.14). "Mark paid" on an overdue card.
 */
@Composable
fun KanakkuOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KanakkuTheme.colors
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(KanakkuSizes.touchTarget),
        shape = KanakkuShapes.button,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.ink),
        border = BorderStroke(1.dp, colors.ink3),
        contentPadding = PaddingValues(horizontal = 20.dp),
    ) {
        Text(text = text, style = KanakkuType.button)
    }
}

/**
 * The actions pinned to the bottom of a one-step screen: onboarding steps, the empty state and
 * the lock screen (design kit 6.14). The primary button, then 4 dp lower a centred text button
 * in a 48 dp row. Place it at the bottom of the content area, which already ends above the
 * gesture area.
 *
 * Give only the actions the screen has. On onboarding steps without a text button, set
 * [keepTextRow] so the empty 48 dp row stays and the primary sits at the same height on every
 * step.
 */
@Composable
fun PinnedActions(
    modifier: Modifier = Modifier,
    primaryText: String? = null,
    onPrimary: () -> Unit = {},
    textButtonText: String? = null,
    onTextButton: () -> Unit = {},
    keepTextRow: Boolean = false,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (primaryText != null) {
            PrimaryButton(text = primaryText, onClick = onPrimary)
        }
        if (textButtonText != null) {
            KanakkuTextButton(text = textButtonText, onClick = onTextButton)
        } else if (keepTextRow) {
            Spacer(Modifier.height(KanakkuSizes.touchTarget))
        }
    }
}

@KanakkuPreviews
@Composable
private fun ButtonsPreview() {
    PreviewSurface {
        Column(
            modifier = Modifier.padding(vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PinnedActions(
                primaryText = "Confirm",
                textButtonText = "Skip for now",
            )
            KanakkuOutlinedButton(
                text = "Mark paid",
                onClick = {},
                modifier = Modifier.padding(start = 20.dp),
            )
            KanakkuTextButton(
                text = "Keep",
                onClick = {},
                small = true,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}
