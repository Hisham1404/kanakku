package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.ui.theme.KanakkuShapes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * An inset well: the inset colour, radius 16, 16 dp inside, between the gutters (design
 * kit 6.17). [SmsWell] is the one the boards use.
 */
@Composable
fun InsetWell(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Modifiers apply in order, like CSS: outer margin, rounded corners, fill, then inner padding.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(KanakkuShapes.well)
            .background(KanakkuTheme.colors.inset)
            .padding(16.dp),
        content = content,
    )
}

/**
 * The original SMS behind a transaction, kept as evidence (design kit 6.17): the sender and the
 * time on one line, the message, and which template read it.
 *
 * @param sender the SMS sender ID, such as "VM-ICICIT".
 * @param time when it arrived: "21 Nov, 8:42 pm".
 * @param body the message, with account digits already masked.
 * @param footer what read it: "Read by the ICICI card template, version 3".
 */
@Composable
fun SmsWell(
    sender: String,
    time: String,
    body: String,
    modifier: Modifier = Modifier,
    footer: String? = null,
) {
    val colors = KanakkuTheme.colors
    InsetWell(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = sender,
                style = KanakkuType.captionStrong,
                color = colors.ink2,
                modifier = Modifier.weight(1f),
            )
            Text(text = time, style = KanakkuType.caption, color = colors.ink2)
        }
        Text(
            text = body,
            style = KanakkuType.smsBody,
            color = colors.ink2,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (footer != null) {
            Text(
                text = footer,
                style = KanakkuType.caption,
                color = colors.ink2,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@KanakkuPreviews
@Composable
private fun SmsWellPreview() {
    PreviewSurface {
        SmsWell(
            sender = "VM-ICICIT",
            time = "21 Nov, 8:42 pm",
            body = "INR 1,385.50 spent using ICICI Bank Card XX5518 on 21-Nov-26 on RIVERSIDE CAFE. " +
                "Avl Limit: INR 1,42,614.50. If not you, call 1800000000 or SMS BLOCK 5518 to 9000000000.",
            footer = "Read by the ICICI card template, version 3",
            modifier = Modifier.padding(vertical = 20.dp),
        )
    }
}
