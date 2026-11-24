package io.github.hisham1404.kanakku.parser.categories

import io.github.hisham1404.kanakku.parser.ledger.Kind

/**
 * One spending category.
 *
 * @property key a stable name that never changes, such as "food". The app stores it on each row,
 *   and the merchant dictionary, your rules and your past labels refer to it, so renaming a
 *   category only ever changes [name].
 * @property name the name shown to you, such as "Food and dining".
 * @property description what belongs in it, in a few words.
 */
data class Category(val key: String, val name: String, val description: String)

/**
 * The categories Kanakku starts with, and which ledger rows get a category at all.
 *
 * Only spending is categorised: [Kind.SPEND] and [Kind.REFUND] go through the categoriser's
 * layers, while [Kind.FEE] and [Kind.CASH_WITHDRAWAL] always land in [FEES] and [CASH]. Income,
 * self-transfers, card bill payments and investments only move money, so they get no category
 * (CLAUDE.md rule 6).
 *
 * An `object` is a single shared instance, like a module-level constant in JavaScript. A
 * `const val` is a constant the compiler pastes in wherever it is used.
 */
object Categories {
    const val FOOD = "food"
    const val GROCERIES = "groceries"
    const val SHOPPING = "shopping"
    const val TRANSPORT = "transport"
    const val FUEL = "fuel"
    const val TRAVEL = "travel"
    const val BILLS = "bills"
    const val PHONE = "phone"
    const val SUBSCRIPTIONS = "subscriptions"
    const val ENTERTAINMENT = "entertainment"
    const val HEALTH = "health"
    const val EDUCATION = "education"
    const val RENT = "rent"
    const val INSURANCE = "insurance"
    const val PERSONAL_CARE = "personal_care"
    const val GIFTS = "gifts"
    const val FEES = "fees"
    const val PEOPLE = "people"
    const val CASH = "cash"
    const val OTHER = "other"

    /** The default categories, in the order the app lists them. */
    val DEFAULT: List<Category> = listOf(
        Category(FOOD, "Food and dining", "Restaurants, cafes and food delivery"),
        Category(GROCERIES, "Groceries", "Supermarkets, quick commerce, milk, meat and vegetables"),
        Category(SHOPPING, "Shopping", "Online shopping, clothes, electronics and things for the home"),
        Category(TRANSPORT, "Transport", "Cabs, autos, metro, buses, parking and tolls"),
        Category(FUEL, "Fuel", "Petrol, diesel and fuel stations"),
        Category(TRAVEL, "Travel", "Flights, trains, hotels and trips"),
        Category(BILLS, "Bills and utilities", "Electricity, water, cooking gas and DTH"),
        Category(PHONE, "Phone and internet", "Mobile recharges, postpaid bills and broadband"),
        Category(SUBSCRIPTIONS, "Subscriptions", "Streaming, apps, cloud storage and software"),
        Category(ENTERTAINMENT, "Entertainment", "Movies, events, games and outings"),
        Category(HEALTH, "Health", "Pharmacies, doctors, hospitals, tests and fitness"),
        Category(EDUCATION, "Education", "Courses, classes, books for study and fees for learning"),
        Category(RENT, "Rent and housing", "Rent, maintenance and society charges"),
        Category(INSURANCE, "Insurance", "Life, health, vehicle and other insurance premiums"),
        Category(PERSONAL_CARE, "Personal care", "Salons, grooming and beauty products"),
        Category(GIFTS, "Gifts and donations", "Presents, flowers and donations"),
        Category(FEES, "Fees and charges", "Bank charges, card fees and government fees"),
        Category(PEOPLE, "People", "Payments to a person"),
        Category(CASH, "Cash", "Cash taken out at an ATM"),
        Category(OTHER, "Other", "Anything that fits nowhere else"),
    )

    private val BY_KEY: Map<String, Category> = DEFAULT.associateBy { it.key }

    /** The default category with this key, or null when there is none. */
    fun byKey(key: String): Category? = BY_KEY[key]

    /** True for the kinds of row that get a category: spends, refunds, fees and cash withdrawals. */
    fun isCategorised(kind: Kind): Boolean = when (kind) {
        Kind.SPEND, Kind.REFUND, Kind.FEE, Kind.CASH_WITHDRAWAL -> true
        Kind.INCOME, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT -> false
    }

    /**
     * The category a kind always gets, whatever the payee: [FEES] for a fee and [CASH] for a
     * cash withdrawal. Null for every other kind, which the categoriser's layers decide or which
     * get no category.
     */
    fun fixedFor(kind: Kind): String? = when (kind) {
        Kind.FEE -> FEES
        Kind.CASH_WITHDRAWAL -> CASH
        Kind.SPEND, Kind.REFUND, Kind.INCOME, Kind.SELF_TRANSFER, Kind.CARD_PAYMENT, Kind.INVESTMENT -> null
    }
}
