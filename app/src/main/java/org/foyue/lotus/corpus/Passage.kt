package org.foyue.lotus.corpus

import java.time.LocalDate

/** One paragraph of the corpus, with where it is: enough to show it, cite it and open it. */
data class Passage(
    val articleId: String,
    val paragraph: Int,
    val text: String,
    val articleTitle: String,
    val bookTitle: String,
    val sourceRef: String,
    val collectionId: String,
    /** Where in the 文鈔 the words were first written (卷一·書一·…), when the corpus keeps it apart. */
    val source: String? = null,
) {
    /**
     * The words to show, and where they were first written. Some passages carry that
     * reference at the end of the text itself; it is shown with the citation instead.
     * The text kept and sent to the assistant is always [text], unchanged.
     */
    fun shown(): Pair<String, String?> {
        val m = TRAILING_SOURCE.find(text) ?: return text to source
        return text.substring(0, m.range.first).trimEnd() to (source ?: m.value)
    }
}

/** A reference such as 卷一·書一·復某居士書 or 續編·…, standing after the last full stop. */
private val TRAILING_SOURCE = Regex("(?<=[。！？」])(?:卷[一二三四五六七八九十]+|续编|續編|三编|三編)[^。！？」]*·[^。！？」]*$")

/**
 * One line of the hand-chosen list of 今日一則 (`assets/daily/passages.txt`): which paragraph, and
 * the words it opens with. Chosen by reading: each stands on its own, and none frightens, blames,
 * promises health or tells fortunes. The words are read from the book itself, so they stay exact.
 */
data class DailyRef(val articleId: String, val paragraph: Int, val opening: String)

/** The lines of the list; a comment or a line that is not one is passed over. */
fun parseDailyList(text: String): List<DailyRef> = text.lineSequence().mapNotNull { line ->
    val parts = line.trim().split('|', limit = 3)
    val paragraph = parts.getOrNull(1)?.toIntOrNull()
    if (line.startsWith("#") || parts.size != 3 || paragraph == null) null else DailyRef(parts[0], paragraph, parts[2])
}.toList()

/**
 * Which of [count] passages is the day's: the same all day, the next day's far from it in the
 * list, and every passage met once before any comes again. The stride is about 0.618 of the list
 * and shares no factor with it, which is what walks the whole list.
 */
fun dailyIndex(date: LocalDate, count: Int): Int {
    require(count > 0) { "no passages" }
    var stride = maxOf(1, (count * 0.618).toInt())
    while (gcd(stride, count) != 1) stride++
    return Math.floorMod(date.toEpochDay() * stride, count.toLong()).toInt()
}

private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
