package io.github.hisham1404.kanakku.parser.categories

import io.github.hisham1404.kanakku.parser.ledger.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CategoriesTest {

    @Test
    fun `the default categories have stable keys in a fixed order`() {
        val keys = listOf(
            "food", "groceries", "shopping", "transport", "fuel", "travel", "bills", "phone", "subscriptions",
            "entertainment", "health", "education", "rent", "insurance", "personal_care", "gifts", "fees", "people",
            "cash", "other",
        )
        assertEquals(keys, Categories.DEFAULT.map { it.key })
    }

    @Test
    fun `categories are shown by name`() {
        assertEquals("Food and dining", Categories.byKey(Categories.FOOD)?.name)
        assertEquals("Bills and utilities", Categories.byKey(Categories.BILLS)?.name)
        assertEquals("Phone and internet", Categories.byKey(Categories.PHONE)?.name)
        assertEquals("Rent and housing", Categories.byKey(Categories.RENT)?.name)
        assertEquals("Gifts and donations", Categories.byKey(Categories.GIFTS)?.name)
        assertEquals("Fees and charges", Categories.byKey(Categories.FEES)?.name)
        assertEquals("People", Categories.byKey(Categories.PEOPLE)?.name)
        assertEquals("Payments to a person", Categories.byKey(Categories.PEOPLE)?.description)
        assertEquals("Personal care", Categories.byKey(Categories.PERSONAL_CARE)?.name)
    }

    @Test
    fun `every category has a name and a description`() {
        for (category in Categories.DEFAULT) {
            assertTrue(category.name.isNotBlank(), category.key)
            assertTrue(category.description.isNotBlank(), category.key)
        }
    }

    @Test
    fun `an unknown key has no category`() {
        assertNull(Categories.byKey("not_a_category"))
        assertNull(Categories.byKey(""))
    }

    @Test
    fun `only spends, refunds, fees and cash withdrawals are categorised`() {
        assertTrue(Categories.isCategorised(Kind.SPEND))
        assertTrue(Categories.isCategorised(Kind.REFUND))
        assertTrue(Categories.isCategorised(Kind.FEE))
        assertTrue(Categories.isCategorised(Kind.CASH_WITHDRAWAL))
        assertFalse(Categories.isCategorised(Kind.INCOME))
        assertFalse(Categories.isCategorised(Kind.SELF_TRANSFER))
        assertFalse(Categories.isCategorised(Kind.CARD_PAYMENT))
        assertFalse(Categories.isCategorised(Kind.INVESTMENT))
    }

    @Test
    fun `fees and cash withdrawals have a fixed category`() {
        assertEquals(Categories.FEES, Categories.fixedFor(Kind.FEE))
        assertEquals(Categories.CASH, Categories.fixedFor(Kind.CASH_WITHDRAWAL))
        assertNull(Categories.fixedFor(Kind.SPEND))
        assertNull(Categories.fixedFor(Kind.REFUND))
        assertNull(Categories.fixedFor(Kind.INCOME))
    }
}
