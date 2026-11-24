package io.github.hisham1404.kanakku.parser.categories

import java.time.Instant
import java.time.LocalDate

// Invented merchants, people, UPI IDs and dates for the category tests. None of them is real
// (CLAUDE.md rule 8). UPI IDs always end in the made-up handles @okexample or @okex.

/** A small dictionary of invented merchants, so the tests never depend on the bundled one. */
internal val TEST_DICTIONARY = MerchantDictionary(
    listOf(
        KnownMerchant("RIVERSIDE CAFE", Categories.FOOD, listOf("RIVERSIDE CAFES PVT LTD")),
        KnownMerchant("MANGO MART", Categories.GROCERIES, listOf("MANGO MART RETAIL")),
        KnownMerchant("NIMBUS CLOUD", Categories.SUBSCRIPTIONS, listOf("NIMBUS CLOUD SYSTEMS")),
    ),
)

/** The day labels in these tests were given. */
internal val LABEL_DAY: LocalDate = LocalDate.of(2026, 11, 5)

/** A rule with only the fields a test cares about. It matches anywhere and was made on 1 Nov 2026 unless told otherwise. */
internal fun rule(
    pattern: String,
    categoryKey: String,
    field: RuleField = RuleField.ANY,
    match: RuleMatch = RuleMatch.CONTAINS,
    priority: Int = 0,
    id: Long = 1,
    createdAt: Instant = Instant.parse("2026-11-01T04:30:00Z"),
) = CategoryRule(id, field, match, pattern, categoryKey, priority, createdAt)

/** A remembered label for a merchant key. */
internal fun merchantLabel(key: String, categoryKey: String, on: LocalDate = LABEL_DAY, conflicted: Boolean = false) =
    MemoryEntry(MemoryKey(MemoryKeyType.MERCHANT_KEY, key), categoryKey, on, conflicted)

/** A remembered label for a UPI ID. */
internal fun upiLabel(upiId: String, categoryKey: String, on: LocalDate = LABEL_DAY, conflicted: Boolean = false) =
    MemoryEntry(MemoryKey(MemoryKeyType.VPA, upiId), categoryKey, on, conflicted)
