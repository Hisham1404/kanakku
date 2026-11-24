package io.github.hisham1404.kanakku.data.db

import io.github.hisham1404.kanakku.parser.categories.Categories
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * The categories the database is filled with on every open (decision 13). The seed runs as plain
 * SQL, which Room does not check, so this checks it against the schema Room exported.
 */
class CategorySeedTest {
    @Test
    fun `the seed is the parser's category list, in its order, none archived`() {
        val seed = categorySeed()
        assertEquals(Categories.DEFAULT.map { it.key }, seed.map { it.key })
        assertEquals(Categories.DEFAULT.map { it.name }, seed.map { it.displayName })
        assertEquals(Categories.DEFAULT.indices.toList(), seed.map { it.sortOrder })
        assertFalse(seed.any { it.archived })
    }

    @Test
    fun `the seed SQL fills every column of the categories table, in the order the callback binds them`() {
        // Unit tests run in the app module's folder, where Room writes its schema.
        val schema = Json.parseToJsonElement(File("schemas/io.github.hisham1404.kanakku.data.db.KanakkuDatabase/1.json").readText())
        val table = schema.jsonObject.getValue("database").jsonObject.getValue("entities").jsonArray
            .map { it.jsonObject }
            .single { it.getValue("tableName").jsonPrimitive.content == "categories" }
        val columns = table.getValue("fields").jsonArray.map { it.jsonObject }
        assertEquals(columns.size, columns.count { it.getValue("notNull").jsonPrimitive.boolean })

        val named = CATEGORY_SEED_SQL.substringAfter("(").substringBefore(")").split(",").map { it.trim().removeSurrounding("`") }
        assertEquals(listOf("key", "display_name", "description", "sort_order", "archived"), named)
        assertEquals(columns.map { it.getValue("columnName").jsonPrimitive.content }.sorted(), named.sorted())
        assertEquals(named.size, CATEGORY_SEED_SQL.count { it == '?' })
    }
}
