package io.github.hisham1404.kanakku.ui.model

import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.Category

/** The default category with [key], such as `category(Categories.GROCERIES)`, for tests. */
internal fun category(key: String): Category =
    requireNotNull(Categories.byKey(key)) { "No default category has the key $key" }
