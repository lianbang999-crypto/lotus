package org.foyue.lotus.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The English interface (values-en) is written by hand from values/ (docs/ENGLISH.md). A string added or
 * changed there without its English fails here: every name has one, with the same placeholders, and the
 * English is English (the words recited and the samples of the books' own text stay Chinese on purpose).
 */
class EnglishStringsTest {
    private val res = File("src/main/res")
    private val source = File(res, "values/strings.xml").readText()
    private val english = File(res, "values-en/strings.xml").readText()

    /** Kept in Chinese on purpose: what is recited or read, never translated. */
    private val chineseOnPurpose = setOf(
        "reader_preview_sample", "pond_name", "pond_refuge", "pond_chant_amituofo", "pond_chant_guanyin",
        // A language is named in its own letters, and 蓮寶's own name is not translated.
        "language_traditional", "language_simplified",
    )

    private val placeholder = Regex("%(\\d+\\$)?[sdf%]")

    private fun names(xml: String) = Regex("<(?:string|plurals|string-array) name=\"(\\w+)\"").findAll(xml).map { it.groupValues[1] }.toList()

    private fun strings(xml: String): Map<String, String> =
        Regex("<string name=\"(\\w+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL).findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2] }

    @Test
    fun everyNameIsThereInTheSameOrder() {
        assertEquals(names(source), names(english))
    }

    @Test
    fun everyStringKeepsItsPlaceholders() {
        val en = strings(english)
        for ((name, text) in strings(source)) {
            val want = placeholder.findAll(text).map { it.value }.sorted().toList()
            val got = placeholder.findAll(en.getValue(name)).map { it.value }.sorted().toList()
            assertEquals(name, want, got)
        }
    }

    @Test
    fun theEnglishIsEnglish() {
        val han = Regex("[\\u4e00-\\u9fff]")
        for ((name, text) in strings(english)) {
            if (name in chineseOnPurpose) continue
            assertTrue("$name still has Chinese: $text", !han.containsMatchIn(text))
        }
        assertEquals("Hant", strings(english).getValue("interface_script"))
    }
}
