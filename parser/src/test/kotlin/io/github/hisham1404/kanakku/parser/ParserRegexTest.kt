package io.github.hisham1404.kanakku.parser

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The rules in ParserRegex.kt, which keep the laptop's tests honest about the phone. */
class ParserRegexTest {

    @Test
    fun `every regex in the parser is built through parserRegex`() {
        // Gradle runs tests from the parser folder.
        val sources = File("src/main/kotlin")
        assertTrue(sources.isDirectory, "Cannot find the parser sources at ${sources.absolutePath}")
        val direct = Regex("""\bRegex\(|\.toRegex\(|\.toPattern\(|\bPattern\.(?:compile|matches)\(""")
        // withIndex() pairs each line with its index, and `(i, line) ->` takes such a pair apart
        // (`_` stands for a part that is not needed).
        val found = sources.walk()
            .filter { it.isFile && it.extension == "kt" && it.name != "ParserRegex.kt" }
            .flatMap { file ->
                file.readLines().withIndex()
                    .filter { (_, line) -> direct.containsMatchIn(line) }
                    .map { (i, line) -> "${file.name}:${i + 1}: ${line.trim()}" }
            }
            .toList()
        assertTrue(
            found.isEmpty(),
            "Build these with parserRegex(), so the Android-like test run covers them too:\n" + found.joinToString("\n"),
        )
    }

    @Test
    fun `the shared parser code never uses the word boundary the phone reads differently`() {
        // On the phone, \b is never a word boundary just before an invisible format character such
        // as a zero-width space, and it looks back past one. Neither test run can copy that, so the
        // shared code, which decides what is dropped and what is kept (the filters, NO_AMOUNT and
        // NO_MONEY, and the pieces they paste in from Amounts and ParserRegex), and the packages
        // built on the parser (ledger/, categories/ and any added later) use ASCII_WORD_START and
        // ASCII_WORD_END instead. This reads the source of every .kt file under the parser folder,
        // in any subfolder, except the template sets: onEnter returns false for the templates/
        // folder, so walk() never goes into it. Comment lines are skipped, because they may
        // mention \b.
        val shared = File("src/main/kotlin/io/github/hisham1404/kanakku/parser")
        assertTrue(shared.isDirectory, "Cannot find the parser sources at ${shared.absolutePath}")
        val found = shared.walk().onEnter { it.name != "templates" }
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().withIndex()
                    .filter { (_, line) -> """\b""" in line && !isComment(line) }
                    .map { (i, line) -> "${file.relativeTo(shared).invariantSeparatorsPath}:${i + 1}: ${line.trim()}" }
            }
            .toList()
        assertTrue(found.isEmpty(), "Use ASCII_WORD_START or ASCII_WORD_END in place of \\b:\n" + found.joinToString("\n"))
    }

    @Test
    fun `the Android-like run reads word characters by Unicode rules, the normal run by ASCII`() {
        val wordCharacter = parserRegex("""\w""")
        if (androidLikeRegex) {
            assertTrue(wordCharacter.matches("à"), "The Android-like run must use (?U), as the phone reads \\w")
        } else {
            assertFalse(wordCharacter.matches("à"), "The normal run reads \\w as ASCII, as the JVM does")
        }
    }

    /** True for a comment line: a "//" comment, or a line that opens a block comment or KDoc, or continues one with "*". */
    private fun isComment(line: String): Boolean {
        val start = line.trimStart()
        return start.startsWith("//") || start.startsWith("*") || start.startsWith("/*")
    }
}
