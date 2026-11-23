package io.github.hisham1404.kanakku.parser.templates

import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.Template
import io.github.hisham1404.kanakku.parser.TemplateSet

/** State Bank of India savings account and debit card. */
object SbiTemplates : TemplateSet(id = "sbi", bank = Bank.SBI, version = 1) {
    override val templates: List<Template> = emptyList()
}
