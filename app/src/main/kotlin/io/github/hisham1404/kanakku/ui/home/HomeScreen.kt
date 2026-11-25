package io.github.hisham1404.kanakku.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.components.CardBillRow
import io.github.hisham1404.kanakku.ui.components.HeroAmount
import io.github.hisham1404.kanakku.ui.components.HomeHeader
import io.github.hisham1404.kanakku.ui.components.HomeReviewRow
import io.github.hisham1404.kanakku.ui.components.KanakkuScreenPreviews
import io.github.hisham1404.kanakku.ui.components.LoadingState
import io.github.hisham1404.kanakku.ui.components.MonthSheet
import io.github.hisham1404.kanakku.ui.components.QuietTextLink
import io.github.hisham1404.kanakku.ui.components.SectionHeading
import io.github.hisham1404.kanakku.ui.components.SmallFab
import io.github.hisham1404.kanakku.ui.components.StatusText
import io.github.hisham1404.kanakku.ui.components.TabScreen
import io.github.hisham1404.kanakku.ui.components.inlineMoney
import io.github.hisham1404.kanakku.ui.format.formatMoney
import io.github.hisham1404.kanakku.ui.format.shortDate
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.model.CardBillStatus
import io.github.hisham1404.kanakku.ui.model.HomeUiState
import io.github.hisham1404.kanakku.ui.model.MainTab
import io.github.hisham1404.kanakku.ui.model.MonthSpend
import io.github.hisham1404.kanakku.ui.model.Pace
import io.github.hisham1404.kanakku.ui.model.ReviewSummary
import io.github.hisham1404.kanakku.ui.model.SampleCards
import io.github.hisham1404.kanakku.ui.model.SampleOctoberCumulative
import io.github.hisham1404.kanakku.ui.model.SampleTransactions
import io.github.hisham1404.kanakku.ui.model.buildHomeUiState
import io.github.hisham1404.kanakku.ui.spendline.Spendline
import io.github.hisham1404.kanakku.ui.spendline.spendlineDescription
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType
import java.time.LocalDate
import java.time.YearMonth

/**
 * Home as the navigation shows it: it reads [HomeViewModel] and hands the state and the events
 * to the stateless [HomeScreen]. Only this wrapper knows about the ViewModel, so [HomeScreen]
 * can be previewed with plain values.
 */
@Composable
fun HomeRoute(
    viewModel: HomeViewModel,
    onSelectTab: (MainTab) -> Unit,
    onOpenTransactions: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenCard: (cardId: Long) -> Unit,
    onOpenUnknownMessages: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddCashSpend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // collectAsStateWithLifecycle turns the ViewModel's StateFlow into Compose state, so a new
    // value redraws the screen; it stops listening while the app is in the background.
    // `by` reads the state's current value like a plain variable.
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val month by viewModel.month.collectAsStateWithLifecycle()
    val monthOptions by viewModel.monthOptions.collectAsStateWithLifecycle()
    // Whether the month sheet is open. rememberSaveable keeps it open when the phone turns.
    var choosingMonth by rememberSaveable { mutableStateOf(false) }
    HomeScreen(
        state = state,
        monthName = month.label,
        onSelectTab = onSelectTab,
        onMonthClick = { choosingMonth = true },
        onToggleHideAmounts = viewModel::toggleHideAmounts,
        onOpenSettings = onOpenSettings,
        onOpenTransactions = onOpenTransactions,
        onOpenReview = onOpenReview,
        onOpenCard = onOpenCard,
        onOpenUnknownMessages = onOpenUnknownMessages,
        onAddCashSpend = onAddCashSpend,
        modifier = modifier,
    )
    if (choosingMonth) {
        MonthSheet(
            options = monthOptions,
            selected = month.month,
            onSelect = viewModel::chooseMonth,
            onDismissRequest = { choosingMonth = false },
        )
    }
}

/**
 * Home (the Main board): the month's spend as the hero, the spendline, the review inbox in short,
 * the card bills, and the messages Kanakku couldn't read.
 *
 * It is stateless: it draws [state] and reports taps through the lambdas, and the caller decides
 * what they do. Moving state up to the caller like this is called state hoisting. Whether
 * amounts are hidden comes from the theme, which every amount reads.
 *
 * @param state what to show, or null while the ledger loads (then the header, the navigation and
 * a quiet "Loading" show).
 * @param monthName the name of the month shown, for the header, known before [state] arrives:
 * this month's, or the one picked from the month sheet (decision 17).
 */
@Composable
fun HomeScreen(
    state: HomeUiState?,
    monthName: String,
    onSelectTab: (MainTab) -> Unit,
    onMonthClick: () -> Unit,
    onToggleHideAmounts: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTransactions: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenCard: (cardId: Long) -> Unit,
    onOpenUnknownMessages: () -> Unit,
    onAddCashSpend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TabScreen(
        selectedTab = MainTab.Home,
        onSelectTab = onSelectTab,
        modifier = modifier,
        topBar = {
            HomeHeader(
                monthLabel = monthName,
                // The theme hands this down to everything inside it (a CompositionLocal, like
                // React context), so the eye button and every amount agree.
                amountsHidden = KanakkuTheme.hideAmounts,
                onMonthClick = onMonthClick,
                onToggleHideAmounts = onToggleHideAmounts,
                onSettingsClick = onOpenSettings,
            )
        },
    ) { padding ->
        if (state != null) {
            HomeContent(
                state = state,
                contentPadding = padding,
                onOpenTransactions = onOpenTransactions,
                onOpenReview = onOpenReview,
                onOpenCard = onOpenCard,
                onOpenUnknownMessages = onOpenUnknownMessages,
                onAddCashSpend = onAddCashSpend,
            )
        } else {
            LoadingState(Modifier.padding(padding))
        }
    }
}

/** Home's blocks, top to bottom, spaced as on the Main board. */
@Composable
private fun HomeContent(
    state: HomeUiState,
    contentPadding: PaddingValues,
    onOpenTransactions: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenCard: (cardId: Long) -> Unit,
    onOpenUnknownMessages: () -> Unit,
    onAddCashSpend: () -> Unit,
) {
    // Everything fits on the phone's screen, but the page still scrolls with larger text.
    // Modifiers apply in order, like CSS rules: fill the space, scroll, then keep the content
    // clear of the header and the navigation, so it scrolls under them. rememberScrollState
    // keeps the scroll position across redraws (remember keeps a value between redraws).
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SpendHero(monthSpend = state.monthSpend, onClick = onOpenTransactions)
        Spendline(
            data = state.monthSpend.spendline,
            contentDescription = spendlineDescription(state.monthSpend),
            modifier = Modifier.padding(top = 16.dp),
        )
        // ?.let runs the block only when review is not null: nothing waits, no row.
        state.review?.let { review ->
            HomeReviewRow(
                title = stringResource(R.string.home_to_review, review.count),
                subtitle = reviewSubtitle(review),
                onClick = onOpenReview,
                modifier = Modifier.padding(top = 20.dp),
            )
        }
        if (state.cardBills.isNotEmpty()) {
            SectionHeading(
                text = stringResource(R.string.home_card_bills),
                modifier = Modifier.padding(top = 20.dp),
            )
            Column(Modifier.padding(top = 4.dp)) {
                state.cardBills.forEach { bill ->
                    CardBillRow(
                        title = bill.label,
                        status = billStatusText(bill.status),
                        amount = bill.amount,
                        onClick = { onOpenCard(bill.cardId) },
                    )
                }
            }
        }
        UnknownMessagesAndAddRow(
            unknownMessageCount = state.unknownMessageCount,
            onOpenUnknownMessages = onOpenUnknownMessages,
            onAddCashSpend = onAddCashSpend,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

/**
 * The hero: "Spent in November", the month's spend in whole rupees, and the pace against last
 * month. The whole block is one link to the month's transactions, with one spoken sentence.
 */
@Composable
private fun SpendHero(monthSpend: MonthSpend, onClick: () -> Unit) {
    val colors = KanakkuTheme.colors
    val label = stringResource(R.string.home_spent_in, monthSpend.monthName)
    val pace = paceText(monthSpend)
    val spoken = heroSpokenText(label, monthSpend, pace)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // clickable goes before clearAndSetSemantics, which would otherwise clear its action.
            .clickable(onClick = onClick)
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(start = 20.dp, top = 8.dp, end = 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(text = label, style = KanakkuType.heroLabel, color = colors.ink2)
            KanakkuIcon(KanakkuGlyphs.ChevronRight, size = 16.dp, tint = colors.ink3)
        }
        HeroAmount(paise = monthSpend.spentPaise, modifier = Modifier.padding(top = 4.dp))
        if (pace != null) {
            Text(
                // An AnnotatedString is text with styled spans, like <b> inside a <p>.
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = colors.ink, fontWeight = FontWeight.SemiBold)) {
                        append(pace.lead)
                    }
                    append(" ")
                    append(pace.rest)
                },
                style = KanakkuType.paceLine,
                color = colors.ink2,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

// A data class is a plain value holder: Kotlin writes equals, hashCode and toString for it.
/**
 * The pace line in two parts: "₹757 less" in bold ink, then "than by this day in October". For a
 * past month, whole month against whole month: "than in September".
 */
private data class PaceText(val lead: String, val rest: String) {
    /** Both parts as one phrase, for the spoken sentence. */
    val phrase: String get() = "$lead $rest"
}

/** The pace line's words, with the amount hidden when amounts are; null with no last month. */
@Composable
@ReadOnlyComposable
private fun paceText(monthSpend: MonthSpend): PaceText? {
    val pace = monthSpend.pace ?: return null
    val gap = inlineMoney(monthSpend.paceAmountPaise ?: 0, wholeRupees = true)
    val previousMonth = monthSpend.previousMonthName
    // A past month is over, so it is set against the whole of the month before it.
    val than = stringResource(
        if (monthSpend.isPast) R.string.pace_than_month else R.string.pace_than_by_this_day,
        previousMonth,
    )
    return when (pace) {
        Pace.Less -> PaceText(lead = stringResource(R.string.pace_less, gap), rest = than)
        Pace.More -> PaceText(lead = stringResource(R.string.pace_more, gap), rest = than)
        Pace.Same -> PaceText(
            lead = stringResource(R.string.pace_same),
            rest = stringResource(
                if (monthSpend.isPast) R.string.pace_same_as_month else R.string.pace_same_as_by_this_day,
                previousMonth,
            ),
        )
    }
}

/**
 * What a screen reader says for the hero: "Spent in November: ₹43,842, ₹757 less than by this
 * day in October. Open November’s transactions". Hidden: "Spent in November: amount hidden.
 * Open November’s transactions".
 */
@Composable
@ReadOnlyComposable
private fun heroSpokenText(label: String, monthSpend: MonthSpend, pace: PaceText?): String {
    val open = stringResource(R.string.home_open_transactions, monthSpend.monthName)
    val spent = formatMoney(monthSpend.spentPaise, wholeRupees = true).text
    return when {
        KanakkuTheme.hideAmounts -> stringResource(
            R.string.home_hero_spoken_short,
            label,
            stringResource(R.string.amount_hidden),
            open,
        )
        pace == null -> stringResource(R.string.home_hero_spoken_short, label, spent, open)
        else -> stringResource(R.string.home_hero_spoken, label, spent, pace.phrase, open)
    }
}

/** Who waits in the review inbox, oldest first: "Tanvi Naidu, Hilltop Stores and 1 more". */
@Composable
@ReadOnlyComposable
private fun reviewSubtitle(review: ReviewSummary): String {
    val titles = review.titles
    return when (titles.size) {
        0 -> ""
        1 -> titles[0]
        2 -> stringResource(R.string.home_review_two, titles[0], titles[1])
        else -> stringResource(R.string.home_review_more, titles[0], titles[1], titles.size - 2)
    }
}

/**
 * A card's line on Home: "Due 21 Nov, 2 days overdue" in red, "Due today", "Due 25 Nov", or
 * "Unbilled, statement on 3 Dec".
 */
@Composable
@ReadOnlyComposable
private fun billStatusText(status: CardBillStatus): StatusText = when (status) {
    is CardBillStatus.Due -> when {
        // No due date in the SMS and no due day on the card.
        status.dueOn == null || status.daysOverdue == null -> StatusText(
            text = stringResource(R.string.bill_due_no_date),
            glyph = KanakkuGlyphs.Clock,
        )
        status.isOverdue -> {
            val days = status.daysOverdue.toInt()
            StatusText(
                text = stringResource(
                    R.string.bill_due_overdue,
                    shortDate(status.dueOn),
                    pluralStringResource(R.plurals.days_overdue, days, days),
                ),
                glyph = KanakkuGlyphs.Alert,
                danger = true,
            )
        }
        status.daysOverdue == 0L -> StatusText(
            text = stringResource(R.string.bill_due_today),
            glyph = KanakkuGlyphs.Clock,
        )
        else -> StatusText(
            text = stringResource(R.string.bill_due_on, shortDate(status.dueOn)),
            glyph = KanakkuGlyphs.Clock,
        )
    }
    is CardBillStatus.Unbilled -> StatusText(
        text = status.statementOn?.let { stringResource(R.string.bill_unbilled, shortDate(it)) }
            ?: stringResource(R.string.bill_unbilled_no_date),
        glyph = KanakkuGlyphs.Calendar,
    )
}

/**
 * The last row: "6 messages Kanakku couldn’t read" on the left (left out when there are none)
 * and the small add button on the right, centred on the link's row.
 */
@Composable
private fun UnknownMessagesAndAddRow(
    unknownMessageCount: Int,
    onOpenUnknownMessages: () -> Unit,
    onAddCashSpend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth()) {
        if (unknownMessageCount > 0) {
            QuietTextLink(
                text = pluralStringResource(
                    R.plurals.home_unknown_messages,
                    unknownMessageCount,
                    unknownMessageCount,
                ),
                onClick = onOpenUnknownMessages,
                // The end padding keeps a long line clear of the add button.
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(end = 64.dp),
            )
        }
        // The button's 40 dp square sits inside a 48 dp touch area, so 16 dp more puts its
        // edge on the 20 dp gutter.
        SmallFab(
            onClick = onAddCashSpend,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp),
        )
    }
}

/** Home with the sample data, as of the data sheet's "today", 23 November 2026. */
private val PreviewHomeState: HomeUiState
    get() = buildHomeUiState(
        transactions = SampleTransactions,
        cards = SampleCards,
        unknownMessageCount = 6,
        previousMonthCumulative = SampleOctoberCumulative,
        today = LocalDate.of(2026, 11, 23),
    )

@KanakkuScreenPreviews
@Composable
private fun HomeScreenPreview() {
    KanakkuTheme {
        HomeScreen(
            state = PreviewHomeState,
            monthName = "November",
            onSelectTab = {},
            onMonthClick = {},
            onToggleHideAmounts = {},
            onOpenSettings = {},
            onOpenTransactions = {},
            onOpenReview = {},
            onOpenCard = {},
            onOpenUnknownMessages = {},
            onAddCashSpend = {},
        )
    }
}

/** Home showing October, picked from the month sheet: the whole month, against September. */
@KanakkuScreenPreviews
@Composable
private fun HomeScreenPastMonthPreview() {
    KanakkuTheme {
        HomeScreen(
            state = buildHomeUiState(
                transactions = SampleTransactions,
                cards = SampleCards,
                unknownMessageCount = 6,
                previousMonthCumulative = emptyList(),
                today = LocalDate.of(2026, 11, 23),
                month = YearMonth.of(2026, 10),
            ),
            monthName = "October",
            onSelectTab = {},
            onMonthClick = {},
            onToggleHideAmounts = {},
            onOpenSettings = {},
            onOpenTransactions = {},
            onOpenReview = {},
            onOpenCard = {},
            onOpenUnknownMessages = {},
            onAddCashSpend = {},
        )
    }
}

/** HomeHidden: the same screen with every amount hidden. */
@KanakkuScreenPreviews
@Composable
private fun HomeScreenHiddenPreview() {
    KanakkuTheme(hideAmounts = true) {
        HomeScreen(
            state = PreviewHomeState,
            monthName = "November",
            onSelectTab = {},
            onMonthClick = {},
            onToggleHideAmounts = {},
            onOpenSettings = {},
            onOpenTransactions = {},
            onOpenReview = {},
            onOpenCard = {},
            onOpenUnknownMessages = {},
            onAddCashSpend = {},
        )
    }
}
