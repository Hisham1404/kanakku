package io.github.hisham1404.kanakku.parser.templates

import io.github.hisham1404.kanakku.parser.TemplateSet

/**
 * Every template set, in the order they are tried. Within one bank the order matters:
 * the first set whose template matches wins.
 */
object TemplateSets {
    val all: List<TemplateSet> = listOf(
        IciciCardTemplates,
        IciciBankTemplates,
        SbiTemplates,
        SliceCardTemplates,
        SliceBankTemplates,
        JupiterEdgeCardTemplates,
        FederalBankTemplates,
    )
}
