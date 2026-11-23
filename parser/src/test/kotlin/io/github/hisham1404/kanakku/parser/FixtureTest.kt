package io.github.hisham1404.kanakku.parser

import io.github.hisham1404.kanakku.parser.templates.TemplateSets
import org.junit.jupiter.api.DynamicContainer
import org.junit.jupiter.api.DynamicNode
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import java.time.OffsetDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Runs every fixture case through [SmsParser] and compares the whole result, every field,
 * with what the fixture expects. A parser change must keep all of them passing
 * (CLAUDE.md, "Parsers").
 */
class FixtureTest {
    private val parser = SmsParser()

    /** One test per fixture case, grouped by file. JUnit shows each by its name. */
    @TestFactory
    fun fixtures(): List<DynamicNode> = Fixtures.files.map { (fileName, file) ->
        DynamicContainer.dynamicContainer(
            fileName,
            file.cases.map { case -> DynamicTest.dynamicTest(case.name) { check(fileName, case) } },
        )
    }

    @Test
    fun `every fixture file is marked synthetic`() {
        Fixtures.files.forEach { (name, file) -> assertTrue(file.synthetic, "$name.json must say \"synthetic\": true") }
    }

    @Test
    fun `every fixture file is named after a template set or common`() {
        val unexpected = Fixtures.namesOnDisk().filterNot { it.removeSuffix(".json") in Fixtures.expectedNames }
        assertTrue(unexpected.isEmpty(), "These fixture files would never run: $unexpected")
    }

    @Test
    fun `every template has at least one fixture`() {
        val covered = Fixtures.files.flatMap { (fileName, file) ->
            file.cases.filter { it.expect.outcome == Outcome.RECOGNISED }
                .map { (it.expect.templateSet ?: fileName) to it.expect.template }
        }.toSet()
        val missing = TemplateSets.all
            .flatMap { set -> set.templates.map { set.id to it.name } }
            .filterNot { it in covered }
        assertTrue(missing.isEmpty(), "Templates with no fixture: $missing")
    }

    @Test
    fun `template set ids and template names are unique`() {
        val ids = TemplateSets.all.map { it.id }
        assertEquals(ids.distinct(), ids, "Duplicate template set id")
        TemplateSets.all.forEach { set ->
            val names = set.templates.map { it.name }
            assertEquals(names.distinct(), names, "Duplicate template name in ${set.id}")
        }
    }

    private fun check(fileName: String, case: FixtureCase) {
        val sms = Sms(case.sender, case.body, OffsetDateTime.parse(case.receivedAt).toInstant())
        val e = case.expect
        val expected: SmsOutcome = when (e.outcome) {
            Outcome.OTP -> SmsOutcome.Otp
            Outcome.NOT_FINANCIAL -> SmsOutcome.NotFinancial
            Outcome.PROMOTION -> SmsOutcome.Promotion(e.bank)
            Outcome.UNKNOWN -> SmsOutcome.Unknown(e.bank)
            Outcome.RECOGNISED -> {
                val setId = e.templateSet ?: fileName
                val set = TemplateSets.all.single { it.id == setId }
                val template = requireNotNull(e.template) { "Recognised fixture '${case.name}' needs a template" }
                SmsOutcome.Recognised(set.bank, set.id, template, set.version, e.message())
            }
        }
        assertEquals(expected, parser.parse(sms), "Fixture '${case.name}' in $fileName.json")
    }
}
