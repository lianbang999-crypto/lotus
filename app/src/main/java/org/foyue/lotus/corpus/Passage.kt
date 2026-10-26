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
 * Chapters of the 嘉言錄 better read in their place than met alone each morning: answers to
 * doubts and arguments, critiques of other practices, the line between Chan and Pure Land,
 * calamities and karma stories, and the reading list. The rest (faith and vows, how to
 * recite, mending habits, conduct, the end of life, family) make the day's passage.
 * Titles as the corpus keeps them, in the source's simplified script.
 */
private val READ_IN_PLACE = listOf("释普通疑惑", "标应读典籍", "评修持各法", "分禅净界限", "释劫运之由", "明因果之事")

/** Whether [p] suits 今日一則. */
fun dailyWorthy(p: Passage): Boolean = READ_IN_PLACE.none { it in p.articleTitle }

/**
 * Which of [count] passages is the day's: the same all day, a different one the next,
 * and spread so neighbouring days do not walk through one article in order.
 */
fun dailyIndex(date: LocalDate, count: Int): Int {
    require(count > 0) { "no passages" }
    // Knuth's multiplicative hash of the day number, then folded into range.
    val h = (date.toEpochDay() * 2_654_435_761L) and 0x7fff_ffff_ffffL
    return (h % count).toInt()
}
