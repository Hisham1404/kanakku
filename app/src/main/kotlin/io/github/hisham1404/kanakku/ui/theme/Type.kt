package io.github.hisham1404.kanakku.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.hisham1404.kanakku.R

/**
 * The app's only font family, defined here and nowhere else: Anek Latin, the design's font.
 *
 * It is one variable font file, `res/font/anek_latin.ttf` (its licence is in
 * `assets/licenses/anek_latin_OFL.txt`). A variable font holds every weight in one file: each
 * [anekLatin] entry below asks it for one weight through its "wght" axis. The file's own default
 * is 500, so every weight the app uses (400, 500, 600 and 700) is listed. The font ships inside
 * the app; there are no downloadable fonts, which would need the network (CLAUDE.md rule 1).
 *
 * To go back to the phone's own font, set this to `FontFamily.SansSerif`. Every style in this
 * file picks the family up from here.
 */
val KanakkuFontFamily: FontFamily = FontFamily(
    anekLatin(400),
    anekLatin(500),
    anekLatin(600),
    anekLatin(700),
)

/** One weight of Anek Latin, at its normal width (the "wdth" axis at 100). */
private fun anekLatin(weight: Int): Font = Font(
    resId = R.font.anek_latin,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight),
        FontVariation.width(100f),
    ),
)

// CSS-like line boxes: the room a line height adds is shared equally above and below the
// text, and nothing is trimmed, so sizes match the design boards (which are HTML).
private val CssLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

/** Builds one text style. Sizes are in sp, so they grow with the phone's font-size setting. */
private fun kanakkuStyle(
    size: Int,
    lineHeight: Int,
    weight: Int,
    tracking: Double = 0.0,
    tabular: Boolean = false,
) = TextStyle(
    fontFamily = KanakkuFontFamily,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    fontWeight = FontWeight(weight),
    letterSpacing = tracking.em,
    // "tnum" gives every digit the same width, so amounts line up in a column.
    fontFeatureSettings = if (tabular) "tnum" else null,
    lineHeightStyle = CssLineHeight,
)

// An object is a single shared instance, here used like a module of named constants.
/**
 * Kanakku's type roles (design kit, section 2), as size/line height and weight.
 *
 * Colours are not part of these styles: pass `color = KanakkuTheme.colors.ink2` and so on where
 * a role is grey. Tabular figures are on amount styles only, never on dates or body text.
 */
object KanakkuType {
    /** 80/80 bold: the Home hero digits only. */
    val display = kanakkuStyle(80, 80, 700, tracking = -0.01)

    /** 44/44 bold: the ₹ before the hero digits. */
    val displayRupee = kanakkuStyle(44, 44, 700)

    /** 44/48 bold: one big amount on a detail screen, sheet or review card. */
    val amountLarge = kanakkuStyle(44, 48, 700, tracking = -0.01)

    /** 24/24 bold: the ₹ before [amountLarge]. */
    val amountLargeRupee = kanakkuStyle(24, 24, 700)

    /** 32/40 bold: tab screen titles (Transactions, Accounts, Insights). */
    val titleLarge = kanakkuStyle(32, 40, 700, tracking = -0.01)

    /** 28/34 bold: onboarding headlines, empty and lock states, the merchant on a detail screen. */
    val headline = kanakkuStyle(28, 34, 700, tracking = -0.01)

    /** 20/28 semibold: a pushed screen's title in its top bar. */
    val barTitle = kanakkuStyle(20, 28, 600)

    /** 20/28 bold: the "Kanakku" wordmark on onboarding and lock screens. */
    val wordmark = kanakkuStyle(20, 28, 700)

    /** 18/24 bold: section headings ("Card bills", "Bank accounts"). */
    val section = kanakkuStyle(18, 24, 700)

    /** 18/24 semibold: the month picker ("November"). */
    val monthPicker = kanakkuStyle(18, 24, 600)

    /** 16/22 medium: merchant, account and setting names. */
    val rowTitle = kanakkuStyle(16, 22, 500)

    /** 16/22 semibold: "3 to review" only. */
    val rowTitleStrong = kanakkuStyle(16, 22, 600)

    /** 16/20 medium, ink-2: "Spent in November" over the hero. */
    val heroLabel = kanakkuStyle(16, 20, 500)

    /** 16/22 regular, ink-2: the pace line under the hero (its figure in ink, semibold). */
    val paceLine = kanakkuStyle(16, 22, 400)

    /** 16/24 regular: paragraphs and reasons ("Chosen because..."). */
    val body = kanakkuStyle(16, 24, 400)

    /** 16/20 semibold: button labels. */
    val button = kanakkuStyle(16, 20, 600)

    /** 16/22 semibold, tabular: amounts in rows. */
    val rowAmount = kanakkuStyle(16, 22, 600, tabular = true)

    /** 16/22 medium, tabular, ink-2: muted amounts (not spend, or no rupee amount yet). */
    val rowAmountMuted = kanakkuStyle(16, 22, 500, tabular = true)

    /** 12 semibold: the small raised ₹ before a row amount. */
    val rowRupee = kanakkuStyle(12, 16, 600)

    /** 14/20 regular, ink-2: second lines, subtitles, captions under rows. */
    val secondary = kanakkuStyle(14, 20, 400)

    /** 14/21 regular, ink-2: the text of an original SMS. */
    val smsBody = kanakkuStyle(14, 21, 400)

    /** 15/20 regular, ink-2: the quiet text link. */
    val textLink = kanakkuStyle(15, 20, 400)

    /** 15/20 bold: day headers ("Today", "Sat, 21 Nov"). */
    val dayHeader = kanakkuStyle(15, 20, 700)

    /** 14/20 medium, tabular, ink-2: day totals ("₹2,071.70 spent"). */
    val dayTotal = kanakkuStyle(14, 20, 500, tabular = true)

    /** 11 medium: the small raised ₹ before a day total. */
    val dayTotalRupee = kanakkuStyle(11, 14, 500)

    /** 14/20 medium: chips and small controls. */
    val label = kanakkuStyle(14, 20, 500)

    /** 14/20 semibold: a selected chip. */
    val labelSelected = kanakkuStyle(14, 20, 600)

    /** 13/20 semibold: the "Review" marker under a row amount. */
    val status = kanakkuStyle(13, 20, 600)

    /** 13/20 medium, ink-2: "not in ₹ yet" and "owed" under a row amount. */
    val statusMuted = kanakkuStyle(13, 20, 500)

    /** 13/16 medium, ink-2: chart labels, footnotes, "1 of 3". */
    val caption = kanakkuStyle(13, 16, 500)

    /** 13/16 semibold: an SMS sender ("VM-ICICIT"). */
    val captionStrong = kanakkuStyle(13, 16, 600)

    /** 12/16 medium, ink-2: nav labels. */
    val navLabel = kanakkuStyle(12, 16, 500)

    /** 12/16 bold: the selected nav label. */
    val navLabelSelected = kanakkuStyle(12, 16, 700)

    /** 12/16 regular: the label on a text field's border. */
    val fieldLabel = kanakkuStyle(12, 16, 400)

    /** 24/32 medium: number pad keys. */
    val numberKey = kanakkuStyle(24, 32, 500)
}

/**
 * Kanakku's styles handed to Material 3, so its built-in parts use them too: text fields use
 * bodyLarge for what you type and bodySmall for the label on the border; buttons default to
 * labelLarge.
 */
internal val KanakkuMaterialTypography = Typography(
    displayLarge = KanakkuType.display,
    displayMedium = KanakkuType.amountLarge,
    displaySmall = KanakkuType.titleLarge,
    headlineLarge = KanakkuType.titleLarge,
    headlineMedium = KanakkuType.headline,
    headlineSmall = KanakkuType.headline,
    titleLarge = KanakkuType.barTitle,
    titleMedium = KanakkuType.rowTitle,
    titleSmall = KanakkuType.label,
    bodyLarge = KanakkuType.body,
    bodyMedium = KanakkuType.secondary,
    bodySmall = KanakkuType.fieldLabel,
    labelLarge = KanakkuType.button,
    labelMedium = KanakkuType.label,
    labelSmall = KanakkuType.navLabel,
)
