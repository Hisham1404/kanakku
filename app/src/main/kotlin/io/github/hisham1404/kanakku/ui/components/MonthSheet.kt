package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.model.MonthOption
import java.time.YearMonth

/**
 * The month picker's sheet (decision 17): this month first, then every past month that has
 * transactions, newest first. Choosing one closes the sheet. Home and Insights open it from their
 * month control, and the month chosen is the one Home, Transactions and Insights all show.
 *
 * @param selected the month shown now.
 */
@Composable
fun MonthSheet(
    options: List<MonthOption>,
    selected: YearMonth,
    onSelect: (YearMonth) -> Unit,
    onDismissRequest: () -> Unit,
) {
    KanakkuBottomSheet(onDismissRequest = onDismissRequest) { close ->
        SheetTitle(stringResource(R.string.month_sheet_title))
        MonthChoices(
            options = options,
            selected = selected,
            onSelect = { month ->
                onSelect(month)
                close()
            },
        )
    }
}

/**
 * The sheet's months, one radio row each. Years of SMS make a long list, so it scrolls inside the
 * sheet.
 */
@Composable
private fun MonthChoices(
    options: List<MonthOption>,
    selected: YearMonth,
    onSelect: (YearMonth) -> Unit,
) {
    // selectableGroup tells screen readers that these rows are one set of choices.
    Column(
        Modifier
            .padding(top = 8.dp)
            .verticalScroll(rememberScrollState())
            .selectableGroup(),
    ) {
        options.forEach { option ->
            RadioRow(
                text = option.label,
                selected = option.month == selected,
                onClick = { onSelect(option.month) },
            )
        }
    }
}

@KanakkuPreviews
@Composable
private fun MonthChoicesPreview() {
    PreviewSurface {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            SheetTitle("Month")
            MonthChoices(
                options = listOf(
                    MonthOption(YearMonth.of(2026, 11), "November"),
                    MonthOption(YearMonth.of(2026, 10), "October"),
                    MonthOption(YearMonth.of(2025, 12), "December 2025"),
                ),
                selected = YearMonth.of(2026, 10),
                onSelect = {},
            )
        }
    }
}
