package io.github.hisham1404.kanakku.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.ui.model.CategoryLabel

// These are composable functions that return a value instead of drawing: stringResource reads the
// app's strings through the composition, so it can only run inside one, like a React hook.

/**
 * What a category line says (decision 36): the category's name, "Uncategorised" for a payment no
 * layer could place yet, or the kind's own name for a kind that gets no category ("Income"). A
 * category's name is data, from the category list; the other words come from strings.xml.
 */
@Composable
fun categoryText(label: CategoryLabel): String = when (label) {
    is CategoryLabel.Named -> label.category.name
    CategoryLabel.Uncategorised -> stringResource(R.string.category_uncategorised)
    is CategoryLabel.OfKind -> kindName(label.kind)
}

/**
 * A kind's own name: "Income", "Self-transfer", "Card bill". `when` names every kind, so a new kind
 * must have a name here.
 */
@Composable
fun kindName(kind: Kind): String = stringResource(
    when (kind) {
        Kind.SPEND -> R.string.kind_name_spend
        Kind.INCOME -> R.string.kind_name_income
        Kind.SELF_TRANSFER -> R.string.kind_name_self_transfer
        Kind.CARD_PAYMENT -> R.string.kind_name_card_payment
        Kind.REFUND -> R.string.kind_name_refund
        Kind.FEE -> R.string.kind_name_fee
        Kind.INVESTMENT -> R.string.kind_name_investment
        Kind.CASH_WITHDRAWAL -> R.string.kind_name_cash_withdrawal
    },
)
