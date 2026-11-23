package io.github.hisham1404.kanakku.parser.templates

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Template
import io.github.hisham1404.kanakku.parser.TemplateSet

/** The slice credit card. */
object SliceCardTemplates : TemplateSet(id = "slice-card", bank = Bank.SLICE, version = 1) {
    override val templates: List<Template> = emptyList()
}

/** The slice savings account (slice small finance bank). */
object SliceBankTemplates : TemplateSet(id = "slice-bank", bank = Bank.SLICE, version = 1) {
    override val templates: List<Template> = emptyList()
}
