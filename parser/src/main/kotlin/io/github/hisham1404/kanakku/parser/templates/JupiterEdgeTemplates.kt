package io.github.hisham1404.kanakku.parser.templates

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Template
import io.github.hisham1404.kanakku.parser.TemplateSet

/** The Jupiter Edge+ RuPay credit card, issued by CSB Bank. */
object JupiterEdgeCardTemplates : TemplateSet(id = "jupiter-edge-card", bank = Bank.JUPITER_EDGE, version = 1) {
    override val templates: List<Template> = emptyList()
}
