package io.github.hisham1404.kanakku.ui.model

// An enum class is a fixed list of values, like a TypeScript string union; each one carries its label.
/**
 * The categories the screens show, with their display names (design kit, section 8). Each has
 * its own glyph (see `Category.glyph` in ui/icons): rows carry glyph tiles, never logos.
 *
 * Self-transfer, card bill and investment are "not spend" kinds; income and refunds are money in.
 */
enum class Category(val label: String) {
    Rent("Rent"),
    Groceries("Groceries"),
    Cash("Cash"),
    FoodAndDrinks("Food & drinks"),
    Fuel("Fuel"),
    Shopping("Shopping"),
    PersonalCare("Personal care"),
    Health("Health"),
    Bills("Bills"),
    Uncategorised("Uncategorised"),
    Transport("Transport"),
    Entertainment("Entertainment"),
    Subscriptions("Subscriptions"),
    People("People"),
    Fees("Fees"),
    Investment("Investment"),
    Income("Income"),
    SelfTransfer("Self-transfer"),
    CardBill("Card bill"),
    Refund("Refund"),
    Other("Other"),
}
