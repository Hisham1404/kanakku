package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Instrument
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.model.NotAddedDigits
import io.github.hisham1404.kanakku.ui.model.NotAddedReason
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes

/**
 * Digits SMS named that are not one of your accounts (decision 43): "slice credit card ••6064",
 * how many messages named them and why they are not yours, then Add, or Restore for an account
 * you archived. Settings > Accounts and cards and setup's step 3 both list them, so no row is
 * left out of the totals without you seeing why.
 *
 * Only the button acts; the words are read as one item.
 */
@Composable
fun NotAddedRow(
    group: NotAddedDigits,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    showDivider: Boolean = false,
) {
    val title = notAddedTitle(group)
    val action = stringResource(
        if (group.reason == NotAddedReason.ARCHIVED) R.string.accounts_restore else R.string.accounts_add,
    )
    Box(modifier.fillMaxWidth()) {
        // Modifiers apply in order, left to right, like CSS rules: width, height, then padding.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = KanakkuSizes.rowTwoLine)
                .padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KanakkuSizes.tileGap),
        ) {
            GlyphTile(if (group.instrument == Instrument.BANK_ACCOUNT) KanakkuGlyphs.Bank else KanakkuGlyphs.Card)
            Column(
                Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) {},
            ) {
                RowText(title = title, subtitle = notAddedSubtitle(group))
            }
            KanakkuTextButton(
                text = action,
                onClick = onAdd,
                contentDescription = stringResource(R.string.cd_not_added_action, action, title),
            )
        }
        if (showDivider) {
            Hairline(Modifier.align(Alignment.TopStart))
        }
    }
}

/** "slice credit card ••6064", "ICICI Bank debit card ••9142". */
@Composable
private fun notAddedTitle(group: NotAddedDigits): String = stringResource(
    R.string.not_added_title,
    bankName(group.bank),
    stringResource(
        when (group.instrument) {
            Instrument.BANK_ACCOUNT -> R.string.instrument_bank_account
            Instrument.DEBIT_CARD -> R.string.instrument_debit_card
            Instrument.CREDIT_CARD -> R.string.instrument_credit_card
        },
    ),
    group.digits,
)

/** "12 messages, not added", "4 messages, seen rarely". */
@Composable
private fun notAddedSubtitle(group: NotAddedDigits): String = stringResource(
    R.string.not_added_subtitle,
    pluralStringResource(R.plurals.not_added_messages, group.messages, group.messages),
    stringResource(
        // `when` names every reason, so a new reason must choose its words here.
        when (group.reason) {
            NotAddedReason.SEEN_TOO_RARELY -> R.string.not_added_reason_rare
            NotAddedReason.NO_SINGLE_BANK_ACCOUNT -> R.string.not_added_reason_bank_unclear
            NotAddedReason.ARCHIVED -> R.string.not_added_reason_archived
            NotAddedReason.NEVER_ADDED -> R.string.not_added_reason_never
        },
    ),
)

/** A bank's name on screen, from strings.xml: "ICICI Bank", "slice". */
@Composable
fun bankName(bank: Bank): String = stringResource(
    when (bank) {
        Bank.ICICI -> R.string.bank_icici
        Bank.SBI -> R.string.bank_sbi
        Bank.SLICE -> R.string.bank_slice
        Bank.JUPITER_EDGE -> R.string.bank_jupiter_edge
        Bank.FEDERAL -> R.string.bank_federal
    },
)

@KanakkuPreviews
@Composable
private fun NotAddedRowPreview() {
    PreviewSurface {
        Column {
            NotAddedRow(
                group = NotAddedDigits(Bank.SLICE, Instrument.CREDIT_CARD, "6064", 12, NotAddedReason.NEVER_ADDED),
                onAdd = {},
            )
            NotAddedRow(
                group = NotAddedDigits(Bank.ICICI, Instrument.DEBIT_CARD, "9142", 3, NotAddedReason.NO_SINGLE_BANK_ACCOUNT),
                onAdd = {},
                showDivider = true,
            )
            NotAddedRow(
                group = NotAddedDigits(Bank.SBI, Instrument.BANK_ACCOUNT, "2649", 40, NotAddedReason.ARCHIVED),
                onAdd = {},
                showDivider = true,
            )
        }
    }
}
