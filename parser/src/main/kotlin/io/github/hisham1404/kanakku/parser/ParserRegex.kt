package io.github.hisham1404.kanakku.parser

// Kotlin notes:
// - A Kotlin file can hold functions and values outside any class ("top-level"), much like
//   the functions a JavaScript module exports.
// - `internal` means visible only inside :parser and its tests. The app cannot use these.

/**
 * True only in the Android-like test run: the JVM was started with the system property
 * kanakku.regex=android (see [parserRegex]). It is read once, the first time the parser builds
 * a pattern. For tests only: the app never sets this property.
 */
internal val androidLikeRegex: Boolean = System.getProperty("kanakku.regex") == "android"

/**
 * Builds a [Regex]. Every pattern in :parser is built here, never directly, so that the
 * Android-like test run below covers all of them.
 *
 * The phone and the laptop read some regex classes differently. The JVM that runs the tests
 * reads \w, \W, \b, \d and \s as ASCII only. Android's regex engine (ICU) reads them by Unicode
 * rules, so on the phone "à" is a letter and a word runs on through it. SBI's "debited@SBI UPI"
 * sometimes arrives as "debitedàSBI UPI": a pattern with \W or \b next to that "à" passes every
 * test on the laptop and fails on the phone. So where a non-ASCII character can stand next to
 * what a pattern needs, the pattern spells out an ASCII class instead, such as [^A-Za-z0-9] in
 * place of \W, or [ASCII_WORD_START] and [ASCII_WORD_END] in place of \b. Ignoring case is close
 * but not equal: ICU folds case fully ("ß" matches "ss"), and the JVM's [A-Z] also takes the
 * dotless "ı". Do not rely on case-insensitive matching of non-ASCII letters.
 *
 * For tests only: with kanakku.regex=android this puts Java's (?U) flag in front of every
 * pattern, which makes the JVM read those classes by Unicode rules too, close to the phone.
 * Gradle runs the whole test suite a second time that way (the androidLikeTest task in
 * parser/build.gradle.kts). The patterns the app ships never carry (?U).
 *
 * (?U) cannot copy one ICU rule: on the phone, \b is never a word boundary just before an
 * invisible format character (U+200B, U+200E, U+00AD, U+2060, U+FEFF), and it looks back past
 * one. Neither test run can show that. [Sms.text] drops those characters before any template
 * reads the message, but new patterns still use [ASCII_WORD_START] and [ASCII_WORD_END] instead
 * of \b, and every file in this folder and the packages under it, such as ledger/, must,
 * templates/ aside: ParserRegexTest reads their source and fails on any \b outside a comment.
 *
 * `ignoreCase: Boolean = false` is a default argument: a caller that matches case exactly can
 * leave it out.
 */
internal fun parserRegex(pattern: String, ignoreCase: Boolean = false): Regex {
    val source = if (androidLikeRegex) "(?U)$pattern" else pattern
    return if (ignoreCase) Regex(source, RegexOption.IGNORE_CASE) else Regex(source)
}

/**
 * A regex fragment for the start of a word, in ASCII: the character before is not an ASCII
 * letter, digit or _. Use it before a word in place of \b. On the phone, \b would not start
 * "debited" in "is", an invisible zero-width space, then "debited": there \b looks back past the
 * invisible character to the "s". `(?<!...)` is a negative lookbehind: it checks the character
 * before without taking it into the match.
 */
internal const val ASCII_WORD_START = """(?<![A-Za-z0-9_])"""

/**
 * A regex fragment for the end of a word, in ASCII: the next character is not an ASCII letter,
 * digit or _. Use it after a word in place of \b. On the phone, \b would not end "debited" in
 * "debitedàSBI UPI", because there "à" carries the word on, and would not end "OTP" just before
 * an invisible character. `(?!...)` is a negative lookahead: it checks the next character
 * without taking it into the match.
 */
internal const val ASCII_WORD_END = """(?![A-Za-z0-9_])"""
