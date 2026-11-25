package io.github.hisham1404.kanakku.ui.icons

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.Category
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.ui.model.CategoryLabel

/**
 * Draws one of [KanakkuGlyphs] at [size] (24, 20, 18 or 16 dp in the design), in the current
 * content colour unless [tint] is given.
 *
 * Icons are decoration here: the button or row around an icon carries its spoken name, so this
 * passes no content description, and screen readers skip the icon itself.
 */
@Composable
fun KanakkuIcon(
    glyph: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
) {
    // Modifier chains read left to right, like CSS applied in order: here, "be this size".
    Icon(
        imageVector = glyph,
        contentDescription = null,
        modifier = modifier.size(size),
        tint = tint,
    )
}

/**
 * The glyph for each category, by the parser's category key (decision 36; design kit, section 8).
 * Rows show glyph tiles, never logos. Travel, phone, education, insurance and gifts use the kit's
 * glyphs that were drawn for them but had no category on the screens until now.
 *
 * `by lazy` builds the map the first time it is used, as each glyph is built.
 */
val CategoryGlyphs: Map<String, ImageVector> by lazy {
    mapOf(
        Categories.FOOD to KanakkuGlyphs.Food,
        Categories.GROCERIES to KanakkuGlyphs.Groceries,
        Categories.SHOPPING to KanakkuGlyphs.Shopping,
        Categories.TRANSPORT to KanakkuGlyphs.Transport,
        Categories.FUEL to KanakkuGlyphs.Fuel,
        Categories.TRAVEL to KanakkuGlyphs.Travel,
        Categories.BILLS to KanakkuGlyphs.Bills,
        Categories.PHONE to KanakkuGlyphs.Phone,
        Categories.SUBSCRIPTIONS to KanakkuGlyphs.Subscriptions,
        Categories.ENTERTAINMENT to KanakkuGlyphs.Entertainment,
        Categories.HEALTH to KanakkuGlyphs.Health,
        Categories.EDUCATION to KanakkuGlyphs.Education,
        Categories.RENT to KanakkuGlyphs.Rent,
        Categories.INSURANCE to KanakkuGlyphs.Insurance,
        Categories.PERSONAL_CARE to KanakkuGlyphs.PersonalCare,
        Categories.GIFTS to KanakkuGlyphs.Gifts,
        Categories.FEES to KanakkuGlyphs.Fees,
        Categories.PEOPLE to KanakkuGlyphs.People,
        Categories.CASH to KanakkuGlyphs.Cash,
        Categories.OTHER to KanakkuGlyphs.Other,
    )
}

/** The glyph for the category [key], or Other's for a key the map does not know. */
fun categoryGlyph(key: String): ImageVector = CategoryGlyphs[key] ?: KanakkuGlyphs.Other

// An extension property adds `glyph` to Category from outside it, read like a field: category.glyph.
/** This category's glyph (see [categoryGlyph]). */
val Category.glyph: ImageVector
    get() = categoryGlyph(key)

/**
 * The glyph for a kind, for the rows of a kind that gets no category: Income's tray, the
 * self-transfer's arrows, the card bill's link, Investment's. `when` names every kind, so a new
 * kind must choose its glyph here.
 */
fun kindGlyph(kind: Kind): ImageVector = when (kind) {
    Kind.INCOME -> KanakkuGlyphs.Income
    Kind.SELF_TRANSFER -> KanakkuGlyphs.Transfer
    Kind.CARD_PAYMENT -> KanakkuGlyphs.Link
    Kind.INVESTMENT -> KanakkuGlyphs.Investment
    Kind.REFUND -> KanakkuGlyphs.Refund
    Kind.FEE -> KanakkuGlyphs.Fees
    Kind.CASH_WITHDRAWAL -> KanakkuGlyphs.Cash
    Kind.SPEND -> KanakkuGlyphs.Uncategorised
}

/** The glyph for a category line: the category's, the dashed circle for Uncategorised, or the kind's. */
val CategoryLabel.glyph: ImageVector
    get() = when (this) {
        is CategoryLabel.Named -> category.glyph
        CategoryLabel.Uncategorised -> KanakkuGlyphs.Uncategorised
        is CategoryLabel.OfKind -> kindGlyph(kind)
    }
