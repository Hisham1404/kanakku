package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.ui.theme.KanakkuShapes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * The outlined text field (design kit 6.16): 56 dp, a 1 dp ink-3 border with radius 12 (2 dp ink
 * while typing), and its [label] sitting across the top border in 12/16 (ink-2, or ink while
 * focused). Onboarding 3 uses it to name each account.
 *
 * It is stateless like the other components: the screen holds [value] and gets every change
 * through [onValueChange], the way a controlled input works in React.
 *
 * @param keyboardActions what the keyboard's action key does, such as adding what was typed.
 * @param supportingText a short hint under the box in ink-2, such as "3 to 6 digits".
 */
@Composable
fun KanakkuTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    supportingText: String? = null,
) {
    val colors = KanakkuTheme.colors
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        // A Modifier sizes and styles a composable: here, as wide as the space it is given.
        modifier = modifier.fillMaxWidth(),
        textStyle = KanakkuType.body,
        label = { Text(text = label) },
        // `?.let` gives the slot a composable only when there is a hint, like optional chaining.
        supportingText = supportingText?.let { hint -> { Text(text = hint, style = KanakkuType.caption) } },
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        shape = KanakkuShapes.field,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = colors.ink,
            unfocusedTextColor = colors.ink,
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            cursorColor = colors.ink,
            selectionColors = TextSelectionColors(
                handleColor = colors.ink,
                backgroundColor = colors.ink.copy(alpha = 0.25f),
            ),
            focusedBorderColor = colors.ink,
            unfocusedBorderColor = colors.ink3,
            focusedLabelColor = colors.ink,
            unfocusedLabelColor = colors.ink2,
            focusedSupportingTextColor = colors.ink2,
            unfocusedSupportingTextColor = colors.ink2,
        ),
    )
}

@KanakkuPreviews
@Composable
private fun KanakkuTextFieldPreview() {
    PreviewSurface {
        Column(Modifier.padding(20.dp)) {
            KanakkuTextField(value = "ICICI savings", onValueChange = {}, label = "Name")
        }
    }
}
