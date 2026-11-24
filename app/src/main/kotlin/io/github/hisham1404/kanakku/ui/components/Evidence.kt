package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.model.OriginalSms
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * A transaction's evidence: its original SMS in the inset well, with the template that read it
 * (design kit 6.17), or a line saying you added it by hand.
 *
 * An SMS is full of amounts, so while amounts are hidden its text is replaced by one line; the
 * sender, the time and the template still show. (The kit hides amounts but does not say how an
 * SMS should look then; this is Kanakku's choice.)
 *
 * @param timeText when it came: "21 Nov, 8:42 pm".
 */
@Composable
fun OriginalSmsWell(sms: OriginalSms?, timeText: String?, modifier: Modifier = Modifier) {
    if (sms == null) {
        Text(
            text = stringResource(R.string.sms_none),
            style = KanakkuType.secondary,
            color = KanakkuTheme.colors.ink2,
            modifier = modifier.padding(horizontal = 20.dp),
        )
        return
    }
    SmsWell(
        sender = sms.sender,
        time = timeText.orEmpty(),
        body = if (KanakkuTheme.hideAmounts) stringResource(R.string.sms_hidden) else sms.body,
        footer = stringResource(R.string.sms_read_by, sms.templateName, sms.templateVersion),
        modifier = modifier,
    )
}
