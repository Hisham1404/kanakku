package io.github.hisham1404.kanakku.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

// Generated from the design kit's icons.json (kit/icons.md) by a script; do not edit by hand.
// Change the kit and generate this file again instead.
//
// The shapes follow Lucide's geometry. Lucide is ISC licensed:
//   Copyright (c) for portions of Lucide are held by Cole Bemis 2013-2022 as part of Feather (MIT).
//   All other copyright (c) for Lucide are held by Lucide Contributors 2022.
//   Permission to use, copy, modify, and/or distribute this software for any purpose with or
//   without fee is hereby granted, provided that the above copyright notice and this permission
//   notice appear in all copies.
// The app's open-source notices must carry this licence text.

/**
 * Every icon in Kanakku: one family of 24 x 24 line icons with a 1.75 stroke, round caps and
 * round joins, never filled.
 *
 * Draw them with [KanakkuIcon], which tints them with the current content colour (like
 * `currentColor` in SVG). Each icon is built the first time it is used (`by lazy`).
 */
object KanakkuGlyphs {
    /** Home tab. (`home`) */
    val Home: ImageVector by lazy {
        glyph(
            "home",
            "M 15 21 v -8 a 1 1 0 0 0 -1 -1 h -4 a 1 1 0 0 0 -1 1 v 8",
            "M 3 10 a 2 2 0 0 1 0.709 -1.528 l 7 -5.999 a 2 2 0 0 1 2.582 0 l 7 5.999 A 2 2 0 0 1 21 10 v 9 a 2 2 0 0 1 -2 2 H 5 a 2 2 0 0 1 -2 -2 z",
        )
    }

    /** Transactions tab (a list). (`transactions`) */
    val Transactions: ImageVector by lazy {
        glyph(
            "transactions",
            "M 3 6 h 0.01",
            "M 3 12 h 0.01",
            "M 3 18 h 0.01",
            "M 8 6 h 13",
            "M 8 12 h 13",
            "M 8 18 h 13",
        )
    }

    /** Accounts tab (a wallet: cards and bank accounts). (`accounts`) */
    val Accounts: ImageVector by lazy {
        glyph(
            "accounts",
            "M 19 7 V 4 a 1 1 0 0 0 -1 -1 H 5 a 2 2 0 0 0 0 4 h 15 a 1 1 0 0 1 1 1 v 4 h -3 a 2 2 0 0 0 0 4 h 3 a 1 1 0 0 0 1 -1 v -2 a 1 1 0 0 0 -1 -1",
            "M 3 5 v 14 a 2 2 0 0 0 2 2 h 15 a 1 1 0 0 0 1 -1 v -4",
        )
    }

    /** Insights tab (a simple chart). (`insights`) */
    val Insights: ImageVector by lazy {
        glyph(
            "insights",
            "M 3 3 v 16 a 2 2 0 0 0 2 2 h 16",
            "M 18 17 V 9",
            "M 13 17 V 5",
            "M 8 17 v -3",
        )
    }

    /** Search. (`search`) */
    val Search: ImageVector by lazy {
        glyph(
            "search",
            "M3 11 A8 8 0 1 0 19 11 A8 8 0 1 0 3 11 Z",
            "m 21 21 l -4.34 -4.34",
        )
    }

    /** Filter (sliders). (`filter`) */
    val Filter: ImageVector by lazy {
        glyph(
            "filter",
            "M 10 5 H 3",
            "M 21 5 h -7",
            "M 14 3 v 4",
            "M 8 12 H 3",
            "M 21 12 h -9",
            "M 8 10 v 4",
            "M 12 19 H 3",
            "M 21 19 h -5",
            "M 16 17 v 4",
        )
    }

    /** Add (the quick-add FAB). (`plus`) */
    val Plus: ImageVector by lazy {
        glyph(
            "plus",
            "M 5 12 h 14",
            "M 12 5 v 14",
        )
    }

    /** Show amounts. (`eye`) */
    val Eye: ImageVector by lazy {
        glyph(
            "eye",
            "M 2.062 12.348 a 1 1 0 0 1 0 -0.696 a 10.75 10.75 0 0 1 19.876 0 a 1 1 0 0 1 0 0.696 a 10.75 10.75 0 0 1 -19.876 0",
            "M9 12 A3 3 0 1 0 15 12 A3 3 0 1 0 9 12 Z",
        )
    }

    /** Hide amounts. (`eye-off`) */
    val EyeOff: ImageVector by lazy {
        glyph(
            "eye-off",
            "M 10.733 5.076 a 10.744 10.744 0 0 1 11.205 6.575 a 1 1 0 0 1 0 0.696 a 10.747 10.747 0 0 1 -1.444 2.49",
            "M 14.084 14.158 a 3 3 0 0 1 -4.242 -4.242",
            "M 17.479 17.499 a 10.75 10.75 0 0 1 -15.417 -5.151 a 1 1 0 0 1 0 -0.696 a 10.75 10.75 0 0 1 4.446 -5.143",
            "m 2 2 l 20 20",
        )
    }

    /** Settings (gear in the Home header). (`settings`) */
    val Settings: ImageVector by lazy {
        glyph(
            "settings",
            "M 12.22 2 h -0.44 a 2 2 0 0 0 -2 2 v 0.18 a 2 2 0 0 1 -1 1.73 l -0.43 0.25 a 2 2 0 0 1 -2 0 l -0.15 -0.08 a 2 2 0 0 0 -2.73 0.73 l -0.22 0.38 a 2 2 0 0 0 0.73 2.73 l 0.15 0.1 a 2 2 0 0 1 1 1.72 v 0.51 a 2 2 0 0 1 -1 1.74 l -0.15 0.09 a 2 2 0 0 0 -0.73 2.73 l 0.22 0.38 a 2 2 0 0 0 2.73 0.73 l 0.15 -0.08 a 2 2 0 0 1 2 0 l 0.43 0.25 a 2 2 0 0 1 1 1.73 V 20 a 2 2 0 0 0 2 2 h 0.44 a 2 2 0 0 0 2 -2 v -0.18 a 2 2 0 0 1 1 -1.73 l 0.43 -0.25 a 2 2 0 0 1 2 0 l 0.15 0.08 a 2 2 0 0 0 2.73 -0.73 l 0.22 -0.39 a 2 2 0 0 0 -0.73 -2.73 l -0.15 -0.08 a 2 2 0 0 1 -1 -1.74 v -0.5 a 2 2 0 0 1 1 -1.74 l 0.15 -0.09 a 2 2 0 0 0 0.73 -2.73 l -0.22 -0.38 a 2 2 0 0 0 -2.73 -0.73 l -0.15 0.08 a 2 2 0 0 1 -2 0 l -0.43 -0.25 a 2 2 0 0 1 -1 -1.73 V 4 a 2 2 0 0 0 -2 -2 z",
            "M9 12 A3 3 0 1 0 15 12 A3 3 0 1 0 9 12 Z",
        )
    }

    /** Previous (month control). (`chevron-left`) */
    val ChevronLeft: ImageVector by lazy {
        glyph(
            "chevron-left",
            "m 15 18 l -6 -6 l 6 -6",
        )
    }

    /** Opens a row. (`chevron-right`) */
    val ChevronRight: ImageVector by lazy {
        glyph(
            "chevron-right",
            "m 9 18 l 6 -6 l -6 -6",
        )
    }

    /** Expands (Original SMS row, pickers). (`chevron-down`) */
    val ChevronDown: ImageVector by lazy {
        glyph(
            "chevron-down",
            "m 6 9 l 6 6 l 6 -6",
        )
    }

    /** Back on pushed screens. (`arrow-left`) */
    val ArrowLeft: ImageVector by lazy {
        glyph(
            "arrow-left",
            "m 12 19 l -7 -7 l 7 -7",
            "M 19 12 H 5",
        )
    }

    /** Done, paid, confirmed. (`check`) */
    val Check: ImageVector by lazy {
        glyph(
            "check",
            "M 20 6 L 9 17 l -5 -5",
        )
    }

    /** Close, dismiss. (`x`) */
    val X: ImageVector by lazy {
        glyph(
            "x",
            "M 18 6 L 6 18",
            "m 6 6 l 12 12",
        )
    }

    /** Overflow menu. (`more-vertical`) */
    val MoreVertical: ImageVector by lazy {
        glyph(
            "more-vertical",
            "M11 5 A1 1 0 1 0 13 5 A1 1 0 1 0 11 5 Z",
            "M11 12 A1 1 0 1 0 13 12 A1 1 0 1 0 11 12 Z",
            "M11 19 A1 1 0 1 0 13 19 A1 1 0 1 0 11 19 Z",
        )
    }

    /** Self-transfer (not spend). (`transfer`) */
    val Transfer: ImageVector by lazy {
        glyph(
            "transfer",
            "m 16 3 l 4 4 l -4 4",
            "M 20 7 H 4",
            "m 8 21 l -4 -4 l 4 -4",
            "M 4 17 h 16",
        )
    }

    /** Paired transaction (linked_txn_id), card bill. (`link`) */
    val Link: ImageVector by lazy {
        glyph(
            "link",
            "M 10 13 a 5 5 0 0 0 7.54 0.54 l 3 -3 a 5 5 0 0 0 -7.07 -7.07 l -1.72 1.71",
            "M 14 11 a 5 5 0 0 0 -7.54 -0.54 l -3 3 a 5 5 0 0 0 7.07 7.07 l 1.71 -1.71",
        )
    }

    /** Refund (money coming back). (`refund`) */
    val Refund: ImageVector by lazy {
        glyph(
            "refund",
            "M 3 12 a 9 9 0 1 0 9 -9 a 9.75 9.75 0 0 0 -6.74 2.74 L 3 8",
            "M 3 3 v 5 h 5",
        )
    }

    /** Original SMS, unknown messages. (`sms`) */
    val Sms: ImageVector by lazy {
        glyph(
            "sms",
            "M 21 15 a 2 2 0 0 1 -2 2 H 7 l -4 4 V 5 a 2 2 0 0 1 2 -2 h 14 a 2 2 0 0 1 2 2 z",
            "M 13 8 H 7",
            "M 17 12 H 7",
        )
    }

    /** Overdue bill, a problem to look at. (`alert`) */
    val Alert: ImageVector by lazy {
        glyph(
            "alert",
            "m 21.73 18 l -8 -14 a 2 2 0 0 0 -3.48 0 l -8 14 A 2 2 0 0 0 4 21 h 16 a 2 2 0 0 0 1.73 -3",
            "M 12 9 v 4",
            "M 12 17 h 0.01",
        )
    }

    /** Awaiting statement, time. (`clock`) */
    val Clock: ImageVector by lazy {
        glyph(
            "clock",
            "M2 12 A10 10 0 1 0 22 12 A10 10 0 1 0 2 12 Z",
            "M 12 6 v 6 l 4 2",
        )
    }

    /** Due date, date picker. (`calendar`) */
    val Calendar: ImageVector by lazy {
        glyph(
            "calendar",
            "M 8 2 v 4",
            "M 16 2 v 4",
            "M5 4 H19 A2 2 0 0 1 21 6 V20 A2 2 0 0 1 19 22 H5 A2 2 0 0 1 3 20 V6 A2 2 0 0 1 5 4 Z",
            "M 3 10 h 18",
        )
    }

    /** App lock. (`lock`) */
    val Lock: ImageVector by lazy {
        glyph(
            "lock",
            "M5 11 H19 A2 2 0 0 1 21 13 V20 A2 2 0 0 1 19 22 H5 A2 2 0 0 1 3 20 V13 A2 2 0 0 1 5 11 Z",
            "M 7 11 V 7 a 5 5 0 0 1 10 0 v 4",
        )
    }

    /** Unlock with fingerprint. (`fingerprint`) */
    val Fingerprint: ImageVector by lazy {
        glyph(
            "fingerprint",
            "M 12 10 a 2 2 0 0 0 -2 2 c 0 1.02 -0.1 2.51 -0.26 4",
            "M 14 13.12 c 0 2.38 0 6.38 -1 8.88",
            "M 17.29 21.02 c 0.12 -0.6 0.43 -2.3 0.5 -3.02",
            "M 2 12 a 10 10 0 0 1 18 -6",
            "M 2 16 h 0.01",
            "M 21.8 16 c 0.2 -2 0.131 -5.354 0 -6",
            "M 5 19.5 C 5.5 18 6 15 6 12 a 6 6 0 0 1 0.34 -2",
            "M 8.65 22 c 0.21 -0.66 0.45 -1.32 0.57 -2",
            "M 9 6.8 a 6 6 0 0 1 9 5.2 v 2",
        )
    }

    /** Database encrypted. (`shield-check`) */
    val ShieldCheck: ImageVector by lazy {
        glyph(
            "shield-check",
            "M 20 13 c 0 5 -3.5 7.5 -7.66 8.95 a 1 1 0 0 1 -0.67 -0.01 C 7.5 20.5 4 18 4 13 V 6 a 1 1 0 0 1 1 -1 c 2 0 4.5 -1.2 6.24 -2.72 a 1.17 1.17 0 0 1 1.52 0 C 14.51 3.81 17 5 19 5 a 1 1 0 0 1 1 1 z",
            "m 9 12 l 2 2 l 4 -4",
        )
    }

    /** Export to CSV. (`download`) */
    val Download: ImageVector by lazy {
        glyph(
            "download",
            "M 12 15 V 3",
            "m 7 10 l 5 5 l 5 -5",
            "M 21 15 v 4 a 2 2 0 0 1 -2 2 H 5 a 2 2 0 0 1 -2 -2 v -4",
        )
    }

    /** Back up to a file. (`upload`) */
    val Upload: ImageVector by lazy {
        glyph(
            "upload",
            "M 12 3 v 12",
            "m 17 8 l -5 -5 l -5 5",
            "M 21 15 v 4 a 2 2 0 0 1 -2 2 H 5 a 2 2 0 0 1 -2 -2 v -4",
        )
    }

    /** Category, change category. (`tag`) */
    val Tag: ImageVector by lazy {
        glyph(
            "tag",
            "M 12.586 2.586 A 2 2 0 0 0 11.172 2 H 4 a 2 2 0 0 0 -2 2 v 7.172 a 2 2 0 0 0 0.586 1.414 l 8.704 8.704 a 2.426 2.426 0 0 0 3.42 0 l 6.58 -6.58 a 2.426 2.426 0 0 0 0 -3.42 z",
            "M7 7.5 A0.5 0.5 0 1 0 8 7.5 A0.5 0.5 0 1 0 7 7.5 Z",
        )
    }

    /** Split a transaction. (`split`) */
    val Split: ImageVector by lazy {
        glyph(
            "split",
            "M 16 3 h 5 v 5",
            "M 8 3 H 3 v 5",
            "M 12 22 v -8.3 a 4 4 0 0 0 -1.172 -2.872 L 3 3",
            "m 15 9 l 6 -6",
        )
    }

    /** Light theme. (`sun`) */
    val Sun: ImageVector by lazy {
        glyph(
            "sun",
            "M8 12 A4 4 0 1 0 16 12 A4 4 0 1 0 8 12 Z",
            "M 12 2 v 2",
            "M 12 20 v 2",
            "m 4.93 4.93 l 1.41 1.41",
            "m 17.66 17.66 l 1.41 1.41",
            "M 2 12 h 2",
            "M 20 12 h 2",
            "m 6.34 17.66 l -1.41 1.41",
            "m 19.07 4.93 l -1.41 1.41",
        )
    }

    /** Dark theme. (`moon`) */
    val Moon: ImageVector by lazy {
        glyph(
            "moon",
            "M 12 3 a 6 6 0 0 0 9 9 a 9 9 0 1 1 -9 -9 Z",
        )
    }

    /** Food & drinks (fork and knife). (`food`) */
    val Food: ImageVector by lazy {
        glyph(
            "food",
            "M 3 2 v 7 c 0 1.1 0.9 2 2 2 h 4 a 2 2 0 0 0 2 -2 V 2",
            "M 7 2 v 20",
            "M 21 15 V 2 a 5 5 0 0 0 -5 5 v 6 c 0 1.1 0.9 2 2 2 h 3 Z m 0 0 v 7",
        )
    }

    /** Groceries (basket). (`groceries`) */
    val Groceries: ImageVector by lazy {
        glyph(
            "groceries",
            "m 15 11 l -1 9",
            "m 19 11 l -4 -7",
            "M 2 11 h 20",
            "m 3.5 11 l 1.6 7.4 a 2 2 0 0 0 2 1.6 h 9.8 a 2 2 0 0 0 2 -1.6 l 1.7 -7.4",
            "M 4.5 15.5 h 15",
            "m 5 11 l 4 -7",
            "m 9 11 l 1 9",
        )
    }

    /** Shopping (bag). (`shopping`) */
    val Shopping: ImageVector by lazy {
        glyph(
            "shopping",
            "M 6 2 L 3 6 v 14 a 2 2 0 0 0 2 2 h 14 a 2 2 0 0 0 2 -2 V 6 l -3 -4 Z",
            "M 3 6 h 18",
            "M 16 10 a 4 4 0 0 1 -8 0",
        )
    }

    /** Transport (car). (`transport`) */
    val Transport: ImageVector by lazy {
        glyph(
            "transport",
            "M 19 16 h 2 c 0.6 0 1 -0.4 1 -1 v -3 c 0 -0.9 -0.7 -1.7 -1.5 -1.9 C 18.7 9.6 16 9 16 9 s -1.3 -1.4 -2.2 -2.3 c -0.5 -0.4 -1.1 -0.7 -1.8 -0.7 H 5 c -0.6 0 -1.1 0.4 -1.4 0.9 l -1.4 2.9 A 3.7 3.7 0 0 0 2 11 v 4 c 0 0.6 0.4 1 1 1 h 2",
            "M5 16 A2 2 0 1 0 9 16 A2 2 0 1 0 5 16 Z",
            "M 9 16 h 6",
            "M15 16 A2 2 0 1 0 19 16 A2 2 0 1 0 15 16 Z",
        )
    }

    /** Fuel (pump). (`fuel`) */
    val Fuel: ImageVector by lazy {
        glyph(
            "fuel",
            "M 3 21 h 12",
            "M 4 9 h 10",
            "M 14 21 V 5 a 2 2 0 0 0 -2 -2 H 6 a 2 2 0 0 0 -2 2 v 16",
            "M 14 13 h 2 a 2 2 0 0 1 2 2 v 2 a 2 2 0 0 0 4 0 V 9.83 a 2 2 0 0 0 -0.59 -1.42 L 18 5",
        )
    }

    /** Travel (plane). (`travel`) */
    val Travel: ImageVector by lazy {
        glyph(
            "travel",
            "M 17.8 19.2 L 16 11 l 3.5 -3.5 C 21 6 21.5 4 21 3 c -1 -0.5 -3 0 -4.5 1.5 L 13 8 L 4.8 6.2 c -0.5 -0.1 -0.9 0.1 -1.1 0.5 l -0.3 0.5 c -0.2 0.5 -0.1 1 0.3 1.3 L 9 12 l -2 3 H 4 l -1 1 l 3 2 l 2 3 l 1 -1 v -3 l 3 -2 l 3.5 5.3 c 0.3 0.4 0.8 0.5 1.3 0.3 l 0.5 -0.2 c 0.4 -0.3 0.6 -0.7 0.5 -1.2 z",
        )
    }

    /** Bills (receipt). (`bills`) */
    val Bills: ImageVector by lazy {
        glyph(
            "bills",
            "M 4 2 v 20 l 2 -1 l 2 1 l 2 -1 l 2 1 l 2 -1 l 2 1 l 2 -1 l 2 1 V 2 l -2 1 l -2 -1 l -2 1 l -2 -1 l -2 1 l -2 -1 l -2 1 Z",
            "M 14 8 H 8",
            "M 16 12 H 8",
            "M 13 16 H 8",
        )
    }

    /** Phone and recharge (smartphone). (`phone`) */
    val Phone: ImageVector by lazy {
        glyph(
            "phone",
            "M7 2 H17 A2 2 0 0 1 19 4 V20 A2 2 0 0 1 17 22 H7 A2 2 0 0 1 5 20 V4 A2 2 0 0 1 7 2 Z",
            "M 12 18 h 0.01",
        )
    }

    /** Subscriptions (a calendar with a clock: a charge that comes back on a date). (`subscriptions`) */
    val Subscriptions: ImageVector by lazy {
        glyph(
            "subscriptions",
            "M 16 14 v 2.2 l 1.6 1",
            "M 16 2 v 4",
            "M 21 7.5 V 6 a 2 2 0 0 0 -2 -2 H 5 a 2 2 0 0 0 -2 2 v 14 a 2 2 0 0 0 2 2 h 3.5",
            "M 3 10 h 5",
            "M 8 2 v 4",
            "M10 16 A6 6 0 1 0 22 16 A6 6 0 1 0 10 16 Z",
        )
    }

    /** Entertainment (ticket). (`entertainment`) */
    val Entertainment: ImageVector by lazy {
        glyph(
            "entertainment",
            "M 2 9 a 3 3 0 0 1 0 6 v 2 a 2 2 0 0 0 2 2 h 16 a 2 2 0 0 0 2 -2 v -2 a 3 3 0 0 1 0 -6 V 7 a 2 2 0 0 0 -2 -2 H 4 a 2 2 0 0 0 -2 2 Z",
            "M 13 5 v 2",
            "M 13 11 v 2",
            "M 13 17 v 2",
        )
    }

    /** Health (heart with a pulse). (`health`) */
    val Health: ImageVector by lazy {
        glyph(
            "health",
            "M 19 14 c 1.49 -1.46 3 -3.21 3 -5.5 A 5.5 5.5 0 0 0 16.5 3 c -1.76 0 -3 0.5 -4.5 2 c -1.5 -1.5 -2.74 -2 -4.5 -2 A 5.5 5.5 0 0 0 2 8.5 c 0 2.3 1.5 4.05 3 5.5 l 7 7 Z",
            "M 3.22 12 H 9.5 l 0.5 -1 l 2 4.5 l 2 -7 l 1.5 3.5 h 5.27",
        )
    }

    /** Education (open book). (`education`) */
    val Education: ImageVector by lazy {
        glyph(
            "education",
            "M 2 3 h 6 a 4 4 0 0 1 4 4 v 14 a 3 3 0 0 0 -3 -3 H 2 z",
            "M 22 3 h -6 a 4 4 0 0 0 -4 4 v 14 a 3 3 0 0 1 3 -3 h 7 z",
        )
    }

    /** Rent (an open door). (`rent`) */
    val Rent: ImageVector by lazy {
        glyph(
            "rent",
            "M 13 4 h 3 a 2 2 0 0 1 2 2 v 14",
            "M 2 20 h 3",
            "M 13 20 h 9",
            "M 10 12 v 0.01",
            "M 13 4.562 v 16.157 a 1 1 0 0 1 -1.242 0.97 L 5 20 V 5.562 a 2 2 0 0 1 1.515 -1.94 l 4 -1 A 2 2 0 0 1 13 4.561 Z",
        )
    }

    /** Insurance (umbrella). (`insurance`) */
    val Insurance: ImageVector by lazy {
        glyph(
            "insurance",
            "M 22 12 a 10.06 10.06 1 0 0 -20 0 Z",
            "M 12 12 v 8 a 2 2 0 0 0 4 0",
            "M 12 2 v 1",
        )
    }

    /** Personal care (scissors). (`personal_care`) */
    val PersonalCare: ImageVector by lazy {
        glyph(
            "personal_care",
            "M3 6 A3 3 0 1 0 9 6 A3 3 0 1 0 3 6 Z",
            "M 8.12 8.12 L 12 12",
            "M 20 4 L 8.12 15.88",
            "M3 18 A3 3 0 1 0 9 18 A3 3 0 1 0 3 18 Z",
            "M 14.8 14.8 L 20 20",
        )
    }

    /** Gifts (gift box). (`gifts`) */
    val Gifts: ImageVector by lazy {
        glyph(
            "gifts",
            "M4 8 H20 A1 1 0 0 1 21 9 V11 A1 1 0 0 1 20 12 H4 A1 1 0 0 1 3 11 V9 A1 1 0 0 1 4 8 Z",
            "M 12 8 v 13",
            "M 19 12 v 7 a 2 2 0 0 1 -2 2 H 7 a 2 2 0 0 1 -2 -2 v -7",
            "M 7.5 8 a 2.5 2.5 0 0 1 0 -5 A 4.8 8 0 0 1 12 8 a 4.8 8 0 0 1 4.5 -5 a 2.5 2.5 0 0 1 0 5",
        )
    }

    /** Fees and charges (percent). (`fees`) */
    val Fees: ImageVector by lazy {
        glyph(
            "fees",
            "M 19 5 L 5 19",
            "M4 6.5 A2.5 2.5 0 1 0 9 6.5 A2.5 2.5 0 1 0 4 6.5 Z",
            "M15 17.5 A2.5 2.5 0 1 0 20 17.5 A2.5 2.5 0 1 0 15 17.5 Z",
        )
    }

    /** People (UPI to a person). (`people`) */
    val People: ImageVector by lazy {
        glyph(
            "people",
            "M 19 21 v -2 a 4 4 0 0 0 -4 -4 H 9 a 4 4 0 0 0 -4 4 v 2",
            "M8 7 A4 4 0 1 0 16 7 A4 4 0 1 0 8 7 Z",
        )
    }

    /** Cash (banknote). (`cash`) */
    val Cash: ImageVector by lazy {
        glyph(
            "cash",
            "M4 6 H20 A2 2 0 0 1 22 8 V16 A2 2 0 0 1 20 18 H4 A2 2 0 0 1 2 16 V8 A2 2 0 0 1 4 6 Z",
            "M10 12 A2 2 0 1 0 14 12 A2 2 0 1 0 10 12 Z",
            "M 6 12 h 0.01 M 18 12 h 0.01",
        )
    }

    /** Investment (not spend). (`investment`) */
    val Investment: ImageVector by lazy {
        glyph(
            "investment",
            "M 16 7 h 6 v 6",
            "m 22 7 l -8.5 8.5 l -5 -5 L 2 17",
        )
    }

    /** Income (arrow down-left into a tray). (`income`) */
    val Income: ImageVector by lazy {
        glyph(
            "income",
            "M 17 4 L 8 13",
            "M 8 7 v 6 h 6",
            "M 21 15 v 4 a 2 2 0 0 1 -2 2 H 5 a 2 2 0 0 1 -2 -2 v -4",
        )
    }

    /** Not categorised yet (dashed circle). (`uncategorised`) */
    val Uncategorised: ImageVector by lazy {
        glyph(
            "uncategorised",
            "M 10.1 2.182 a 10 10 0 0 1 3.8 0",
            "M 17.609 3.721 a 10 10 0 0 1 2.69 2.7",
            "M 21.818 10.1 a 10 10 0 0 1 0 3.8",
            "M 20.279 17.609 a 10 10 0 0 1 -2.7 2.69",
            "M 13.9 21.818 a 10 10 0 0 1 -3.8 0",
            "M 6.391 20.279 a 10 10 0 0 1 -2.69 -2.7",
            "M 2.182 13.9 a 10 10 0 0 1 0 -3.8",
            "M 3.721 6.391 a 10 10 0 0 1 2.7 -2.69",
        )
    }

    /** Other (three dots in a circle). (`other`) */
    val Other: ImageVector by lazy {
        glyph(
            "other",
            "M2 12 A10 10 0 1 0 22 12 A10 10 0 1 0 2 12 Z",
            "M 7 12 h 0.01",
            "M 12 12 h 0.01",
            "M 17 12 h 0.01",
        )
    }

    /** Delete key on the quick-add number pad. (`backspace`) */
    val Backspace: ImageVector by lazy {
        glyph(
            "backspace",
            "M 20 5 H 9 l -7 7 l 7 7 h 11 a 2 2 0 0 0 2 -2 V 7 a 2 2 0 0 0 -2 -2 Z",
            "m 18 9 l -6 6",
            "m 12 9 l 6 6",
        )
    }

    /** A credit card tile on Accounts. (`card`) */
    val Card: ImageVector by lazy {
        glyph(
            "card",
            "M4 5 H20 A2 2 0 0 1 22 7 V17 A2 2 0 0 1 20 19 H4 A2 2 0 0 1 2 17 V7 A2 2 0 0 1 4 5 Z",
            "M 2 10 h 20",
        )
    }

    /** A bank account tile on Accounts. (`bank`) */
    val Bank: ImageVector by lazy {
        glyph(
            "bank",
            "M 3 22 h 18",
            "M 6 18 v -7",
            "M 10 18 v -7",
            "M 14 18 v -7",
            "M 18 18 v -7",
            "M 12 2 L 20 7 H 4 Z",
        )
    }
}

/** Builds one stroked 24 x 24 icon from SVG path strings, the same strings the design kit uses. */
private fun glyph(name: String, vararg paths: String): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
    for (path in paths) {
        builder.addPath(
            pathData = PathParser().parsePathString(path).toNodes(),
            fill = null,
            stroke = SolidColor(Color.Black), // replaced by the tint when drawn
            strokeLineWidth = 1.75f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return builder.build()
}
