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
import io.github.hisham1404.kanakku.ui.model.Category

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

// An extension property adds `glyph` to Category from outside it, read like a field: category.glyph.
/** The glyph for each category (design kit, section 8). Rows show glyph tiles, never logos. */
val Category.glyph: ImageVector
    get() = when (this) {
        Category.Rent -> KanakkuGlyphs.Rent
        Category.Groceries -> KanakkuGlyphs.Groceries
        Category.Cash -> KanakkuGlyphs.Cash
        Category.FoodAndDrinks -> KanakkuGlyphs.Food
        Category.Fuel -> KanakkuGlyphs.Fuel
        Category.Shopping -> KanakkuGlyphs.Shopping
        Category.PersonalCare -> KanakkuGlyphs.PersonalCare
        Category.Health -> KanakkuGlyphs.Health
        Category.Bills -> KanakkuGlyphs.Bills
        Category.Uncategorised -> KanakkuGlyphs.Uncategorised
        Category.Transport -> KanakkuGlyphs.Transport
        Category.Entertainment -> KanakkuGlyphs.Entertainment
        Category.Subscriptions -> KanakkuGlyphs.Subscriptions
        Category.People -> KanakkuGlyphs.People
        Category.Fees -> KanakkuGlyphs.Fees
        Category.Investment -> KanakkuGlyphs.Investment
        Category.Income -> KanakkuGlyphs.Income
        Category.SelfTransfer -> KanakkuGlyphs.Transfer
        Category.CardBill -> KanakkuGlyphs.Link
        Category.Refund -> KanakkuGlyphs.Refund
        Category.Other -> KanakkuGlyphs.Other
    }
