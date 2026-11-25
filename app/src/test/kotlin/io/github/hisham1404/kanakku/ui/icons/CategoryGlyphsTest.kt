package io.github.hisham1404.kanakku.ui.icons

import io.github.hisham1404.kanakku.parser.categories.Categories
import org.junit.Test
import kotlin.test.assertEquals

/** One glyph for every category key the parser has (decision 36), and no two categories sharing one. */
class CategoryGlyphsTest {

    @Test
    fun everyCategoryHasAGlyphOfItsOwn() {
        assertEquals(Categories.DEFAULT.map { it.key }.toSet(), CategoryGlyphs.keys)
        assertEquals(CategoryGlyphs.size, CategoryGlyphs.values.toSet().size)
    }
}
