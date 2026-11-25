package io.github.hisham1404.kanakku.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.R
import io.github.hisham1404.kanakku.ui.icons.KanakkuGlyphs
import io.github.hisham1404.kanakku.ui.icons.KanakkuIcon
import io.github.hisham1404.kanakku.ui.theme.KanakkuSizes
import io.github.hisham1404.kanakku.ui.theme.KanakkuTheme
import io.github.hisham1404.kanakku.ui.theme.KanakkuType

/**
 * The root of every screen (design kit 6.1): the page colour edge to edge, with the content kept
 * clear of the status bar, the gesture area and the keyboard.
 *
 * The app draws behind the system bars (MainActivity turns on edge to edge), so this keeps
 * things out from under them. The [topBar] slot always starts below the status bar. A
 * [bottomBar] ([KanakkuBottomNav]) pads itself above the gesture area. [content] gets
 * [PaddingValues] for the space the bars take: pass them to a list's `contentPadding` so the
 * list scrolls under the bars, or use `Modifier.padding(it)` on a screen that does not scroll.
 * [snackbarHost] shows a short message above the bottom bar: pass a [KanakkuSnackbarHost].
 *
 * A slot is a parameter that takes a composable, like `children` or a named slot in a web
 * component: the caller decides what goes there.
 */
@Composable
fun KanakkuScreen(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val colors = KanakkuTheme.colors
    Scaffold(
        modifier = modifier,
        topBar = {
            // Modifiers apply in order, left to right, like CSS rules: size, then shape, then fill, and so on.
            Column(Modifier.background(colors.page)) {
                // As tall as the status bar, so the top bar starts under it (y 32 on the boards).
                Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
                topBar()
            }
        },
        bottomBar = bottomBar,
        snackbarHost = snackbarHost,
        containerColor = colors.page,
        contentColor = colors.ink,
        contentWindowInsets = WindowInsets.safeDrawing,
        content = content,
    )
}

/**
 * A 48 dp icon-only button with a 24 dp glyph, in ink (design kit 6.2 to 6.4).
 *
 * @param contentDescription what a screen reader says, such as "Settings". Required, because
 * the button shows no words.
 */
@Composable
fun KanakkuIconButton(
    glyph: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = KanakkuTheme.colors.ink,
) {
    Box(
        modifier = modifier
            .size(KanakkuSizes.touchTarget)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        KanakkuIcon(glyph, size = 24.dp, tint = tint)
    }
}

/**
 * Home's top row (design kit 6.2): the month picker on the left; hide amounts and Settings on the
 * right. It sits on the same line as [TabTitleRow], so the right-hand icons never jump between
 * tabs.
 *
 * @param monthLabel the month being shown, such as "November".
 * It holds no state of its own: the screen keeps whether amounts are hidden and flips it in
 * [onToggleHideAmounts]. Keeping state in the caller like this is called state hoisting.
 *
 * @param amountsHidden true while amounts are hidden. The eye button then shows "eye" and offers
 * to show them again; otherwise it shows "eye off" and offers to hide them.
 */
@Composable
fun HomeHeader(
    monthLabel: String,
    amountsHidden: Boolean,
    onMonthClick: () -> Unit,
    onToggleHideAmounts: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .height(KanakkuSizes.touchTarget)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        MonthPicker(monthLabel = monthLabel, onClick = onMonthClick)
        Row {
            KanakkuIconButton(
                glyph = if (amountsHidden) KanakkuGlyphs.Eye else KanakkuGlyphs.EyeOff,
                contentDescription = stringResource(
                    if (amountsHidden) R.string.cd_show_amounts else R.string.cd_hide_amounts,
                ),
                onClick = onToggleHideAmounts,
            )
            KanakkuIconButton(
                glyph = KanakkuGlyphs.Settings,
                contentDescription = stringResource(R.string.cd_settings),
                onClick = onSettingsClick,
            )
        }
    }
}

/**
 * The month control (design kit 6.2 and the Insights board): the month's name at 18/24
 * semibold and a 20 dp chevron down, in a 48 dp tall touch area with 12 dp either side. Home's
 * header has it on the left; Insights' title row on the right.
 *
 * @param monthLabel the month being shown, such as "November".
 */
@Composable
fun MonthPicker(
    monthLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val monthDescription = stringResource(R.string.cd_month, monthLabel)
    Row(
        modifier = modifier
            .height(KanakkuSizes.touchTarget)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = monthDescription }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // The row's description already says the month, so the text itself stays silent.
        Text(
            text = monthLabel,
            style = KanakkuType.monthPicker,
            modifier = Modifier.clearAndSetSemantics { },
        )
        KanakkuIcon(KanakkuGlyphs.ChevronDown, size = 20.dp)
    }
}

/**
 * The title row of a tab screen: Transactions, Accounts, Insights (design kit 6.3). The title is
 * 32/40 bold at the gutter; [actions] are 48 dp icon buttons (or a text control) on the right.
 *
 * `RowScope.() -> Unit` means the slot's content is laid out inside a Row, so it can use Row-only
 * modifiers such as `Modifier.weight`.
 */
@Composable
fun TabTitleRow(
    title: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, top = 8.dp, end = 8.dp)
            .height(KanakkuSizes.touchTarget),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = KanakkuType.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** Which button starts a [PushedTopBar]: an arrow back, or an "x" that closes (Review). */
enum class TopBarNavigation {
    Back,
    Close,
}

/**
 * The top bar of a pushed screen: a transaction, Unknown messages, Settings, Review (design
 * kit 6.4). Pushed screens show no bottom navigation.
 *
 * @param title the screen's name, or null for none (the transaction screen, whose merchant is
 * the headline below the bar).
 * @param actions optional controls on the right. End them 8 dp from the edge for an icon (the
 * bar adds 4, so give the last [KanakkuIconButton] `Modifier.padding(end = 4.dp)`) or 20 dp for
 * words ([TopBarCaption] does this).
 */
@Composable
fun PushedTopBar(
    title: String?,
    onNavigate: () -> Unit,
    modifier: Modifier = Modifier,
    navigation: TopBarNavigation = TopBarNavigation.Back,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(KanakkuSizes.topBar)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KanakkuIconButton(
            glyph = when (navigation) {
                TopBarNavigation.Back -> KanakkuGlyphs.ArrowLeft
                TopBarNavigation.Close -> KanakkuGlyphs.X
            },
            contentDescription = stringResource(
                when (navigation) {
                    TopBarNavigation.Back -> R.string.cd_back
                    TopBarNavigation.Close -> R.string.cd_close
                },
            ),
            onClick = onNavigate,
        )
        if (title != null) {
            Text(
                text = title,
                style = KanakkuType.barTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .weight(1f)
                    .semantics { heading() },
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        actions()
    }
}

/** A short caption on the right of a [PushedTopBar], such as "1 of 3" on Review. */
@Composable
fun TopBarCaption(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = KanakkuType.caption,
        color = KanakkuTheme.colors.ink2,
        modifier = modifier.padding(end = 16.dp),
    )
}

@KanakkuPreviews
@Composable
private fun HomeHeaderPreview() {
    PreviewSurface {
        HomeHeader(
            monthLabel = "November",
            amountsHidden = false,
            onMonthClick = {},
            onToggleHideAmounts = {},
            onSettingsClick = {},
        )
    }
}

@KanakkuPreviews
@Composable
private fun TabTitleRowPreview() {
    PreviewSurface {
        TabTitleRow(title = "Transactions") {
            KanakkuIconButton(
                glyph = KanakkuGlyphs.Search,
                contentDescription = stringResource(R.string.cd_search_transactions),
                onClick = {},
            )
            KanakkuIconButton(
                glyph = KanakkuGlyphs.Filter,
                contentDescription = stringResource(R.string.cd_filters),
                onClick = {},
            )
        }
    }
}

@KanakkuPreviews
@Composable
private fun PushedTopBarPreview() {
    PreviewSurface {
        Column {
            PushedTopBar(title = "Settings", onNavigate = {})
            PushedTopBar(title = null, onNavigate = {}) {
                KanakkuIconButton(
                    glyph = KanakkuGlyphs.MoreVertical,
                    contentDescription = stringResource(R.string.cd_more_options),
                    onClick = {},
                    modifier = Modifier.padding(end = 4.dp),
                )
            }
            PushedTopBar(
                title = "Review",
                onNavigate = {},
                navigation = TopBarNavigation.Close,
            ) {
                TopBarCaption("1 of 3")
            }
        }
    }
}

@KanakkuPreviews
@Composable
private fun KanakkuScreenPreview() {
    PreviewSurface {
        KanakkuScreen(
            modifier = Modifier.height(240.dp),
            topBar = { PushedTopBar(title = "Settings", onNavigate = {}) },
        ) { padding ->
            Text("Content", modifier = Modifier.padding(padding).padding(horizontal = 20.dp))
        }
    }
}
