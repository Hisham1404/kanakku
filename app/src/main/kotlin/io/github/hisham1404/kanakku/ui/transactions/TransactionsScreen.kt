package io.github.hisham1404.kanakku.ui.transactions

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.components.ChipRow
import io.github.hisham1404.kanakku.ui.components.DayHeader
import io.github.hisham1404.kanakku.ui.components.EmptyState
import io.github.hisham1404.kanakku.ui.components.KanakkuChip
import io.github.hisham1404.kanakku.ui.components.KanakkuIconButton
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.TabScreen
import io.github.hisham1404.kanakku.ui.components.TabTitleRow
import io.github.hisham1404.kanakku.ui.components.TransactionRow
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.glyph
import io.github.hisham1404.kanakku.ui.model.MainTab
import io.github.hisham1404.kanakku.ui.model.SampleTransactions
import io.github.hisham1404.kanakku.ui.model.TransactionFilter
import io.github.hisham1404.kanakku.ui.model.TransactionsUiState
import io.github.hisham1404.kanakku.ui.model.buildTransactionsUiState
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType
import java.time.LocalDate

/**
 * The Transactions tab as the navigation shows it: it reads [TransactionsViewModel] and hands
 * the state and the events to the stateless [TransactionsScreen].
 */
@Composable
fun TransactionsRoute(
    viewModel: TransactionsViewModel,
    onSelectTab: (MainTab) -> Unit,
    onOpenTransaction: (transactionId: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Each StateFlow becomes Compose state; `by` reads its current value.
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TransactionsScreen(
        filter = filter,
        state = state,
        onSelectTab = onSelectTab,
        onSelectFilter = viewModel::selectFilter,
        onOpenTransaction = onOpenTransaction,
        // Search and the filter sheet are not built yet.
        onSearch = {},
        onOpenFilters = {},
        modifier = modifier,
    )
}

/**
 * The Transactions tab (the Transactions and TransactionsNotSpend boards): the title row, the
 * filter chips, and this month's transactions by day, newest first. Day headers show the day's
 * spend, except in "Not spend", which explains itself in a line under the chips instead.
 *
 * Stateless: the caller keeps the [filter] and changes it in [onSelectFilter].
 *
 * @param filter the selected chip. It comes apart from [state] so the chips answer a tap at once.
 * @param state the list, or null while the ledger loads (then the list area stays empty).
 */
@Composable
fun TransactionsScreen(
    filter: TransactionFilter,
    state: TransactionsUiState?,
    onSelectTab: (MainTab) -> Unit,
    onSelectFilter: (TransactionFilter) -> Unit,
    onOpenTransaction: (transactionId: Long) -> Unit,
    onSearch: () -> Unit,
    onOpenFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TabScreen(
        selectedTab = MainTab.Transactions,
        onSelectTab = onSelectTab,
        modifier = modifier,
        topBar = {
            Column {
                TabTitleRow(title = stringResource(R.string.tab_transactions)) {
                    KanakkuIconButton(
                        glyph = KanakkuGlyphs.Search,
                        contentDescription = stringResource(R.string.cd_search_transactions),
                        onClick = onSearch,
                    )
                    KanakkuIconButton(
                        glyph = KanakkuGlyphs.Filter,
                        contentDescription = stringResource(R.string.cd_filters),
                        onClick = onOpenFilters,
                    )
                }
                // The chips are 32 dp pills in 48 dp touch areas, so the row starts 8 dp above
                // where the pills show: 4 dp under the title row puts them 12 dp under it.
                FilterChips(
                    selected = filter,
                    onSelect = onSelectFilter,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
    ) { padding ->
        if (state != null) {
            TransactionList(
                state = state,
                contentPadding = padding,
                onOpenTransaction = onOpenTransaction,
            )
        }
    }
}

/** The four filter chips; they pick one, like radio buttons. */
@Composable
private fun FilterChips(
    selected: TransactionFilter,
    onSelect: (TransactionFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val groupLabel = stringResource(R.string.transactions_filter_group)
    ChipRow(modifier.semantics { contentDescription = groupLabel }) {
        // `entries` lists an enum's values in the order they are written.
        TransactionFilter.entries.forEach { filter ->
            KanakkuChip(
                label = stringResource(filter.label),
                selected = filter == selected,
                onClick = { onSelect(filter) },
                reviewDot = filter == TransactionFilter.ToReview,
            )
        }
    }
}

// An extension property adds `label` to TransactionFilter from outside it, read like a field.
/** Each chip's words. */
@get:StringRes
private val TransactionFilter.label: Int
    get() = when (this) {
        TransactionFilter.All -> R.string.filter_all
        TransactionFilter.Spend -> R.string.filter_spend
        TransactionFilter.NotSpend -> R.string.filter_not_spend
        TransactionFilter.ToReview -> R.string.filter_to_review
    }

/** The month's transactions in [state], by day; the list scrolls under the bars. */
@Composable
private fun TransactionList(
    state: TransactionsUiState,
    contentPadding: PaddingValues,
    onOpenTransaction: (transactionId: Long) -> Unit,
) {
    // The chips' touch areas reach 8 dp below the pills. A day header has 16 dp of space above
    // its words, so the list can start 8 dp higher, under that strip, as on the boards.
    val top = contentPadding.calculateTopPadding() - 8.dp
    // A LazyColumn builds only the rows on screen, like a virtualised list on the web. Each
    // item gets a stable key, so Compose keeps the right row when the list changes.
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = top, bottom = contentPadding.calculateBottomPadding()),
    ) {
        if (state.filter == TransactionFilter.NotSpend) {
            item(key = "not-counted-note") {
                Text(
                    text = stringResource(R.string.transactions_not_counted, state.monthName),
                    style = KanakkuType.secondary,
                    color = KanakkuTheme.colors.ink2,
                    modifier = Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp),
                )
            }
        }
        if (state.days.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    glyph = KanakkuGlyphs.Transactions,
                    title = stringResource(R.string.transactions_empty_title),
                    body = stringResource(R.string.transactions_empty_body),
                    modifier = Modifier.padding(top = 64.dp),
                )
            }
        }
        state.days.forEach { day ->
            item(key = "day-${day.date}") {
                DayHeader(title = day.label, totalPaise = day.spentPaise)
            }
            itemsIndexed(day.rows, key = { _, row -> row.id }) { index, row ->
                TransactionRow(
                    title = row.title,
                    subtitle = row.subtitle,
                    glyph = row.category.glyph,
                    amount = row.amount,
                    onClick = { onOpenTransaction(row.id) },
                    needsReview = row.needsReview,
                    showDivider = index > 0,
                )
            }
        }
    }
}

/** The sample data's "today", 23 November 2026. */
private val PreviewToday: LocalDate = LocalDate.of(2026, 11, 23)

@KanakkuScreenPreviews
@Composable
private fun TransactionsAllPreview() {
    KanakkuTheme {
        TransactionsScreen(
            filter = TransactionFilter.All,
            state = buildTransactionsUiState(SampleTransactions, TransactionFilter.All, PreviewToday),
            onSelectTab = {},
            onSelectFilter = {},
            onOpenTransaction = {},
            onSearch = {},
            onOpenFilters = {},
        )
    }
}

/** TransactionsNotSpend: what is not counted in spend, with the line that says so. */
@KanakkuScreenPreviews
@Composable
private fun TransactionsNotSpendPreview() {
    KanakkuTheme {
        TransactionsScreen(
            filter = TransactionFilter.NotSpend,
            state = buildTransactionsUiState(
                SampleTransactions,
                TransactionFilter.NotSpend,
                PreviewToday,
            ),
            onSelectTab = {},
            onSelectFilter = {},
            onOpenTransaction = {},
            onSearch = {},
            onOpenFilters = {},
        )
    }
}
