package org.foyue.lotus.feature.reader

import androidx.compose.ui.text.style.LineBreak
import org.foyue.lotus.corpus.ArticleEntry
import org.foyue.lotus.corpus.Paragraph
import org.foyue.lotus.corpus.ParagraphKind
import org.foyue.lotus.data.ReadingMode

/*
 * How the reading page is set, and how far into it the page has got. Both are plain arithmetic,
 * kept out of the screen so they can be tested on the JVM.
 */

/**
 * Chinese is broken as a printed book breaks it: 禁則處理, so a 。or a 」 never begins a line, and
 * the better (slower) breaker, which a page of scripture is worth.
 */
val ReadingBreak: LineBreak = LineBreak.Paragraph

/** A heading or a 偈 is one short run of words: break it simply, and never hang a mark. */
val HeadingBreak: LineBreak = LineBreak.Heading

/**
 * Where each paragraph starts, counted in characters, and the whole article's length. The reader's
 * progress line follows this rather than the number of paragraphs: one long letter and twenty short
 * verses are not the same distance, however alike they look as rows in a list.
 */
class ReadingLength(val starts: IntArray, val total: Int) {
    companion object {
        fun of(paragraphs: List<Paragraph>, mode: ReadingMode = ReadingMode.Paired): ReadingLength {
            val starts = IntArray(paragraphs.size + 1)
            var at = 0
            paragraphs.forEachIndexed { i, p ->
                starts[i] = at
                at += charsOf(p, mode)
            }
            starts[paragraphs.size] = at
            return ReadingLength(starts, at)
        }

        /**
         * A paragraph's weight on the page: only what the page is actually showing, so that the
         * same article read in 原文 and in 對照 both move the line evenly through what is read.
         */
        private fun charsOf(p: Paragraph, mode: ReadingMode): Int {
            if (p.kind == ParagraphKind.Source) return 0
            val orig = if (mode != ReadingMode.Translation || p.trans == null) p.orig.length else 0
            val trans = if (p.trans != null && mode != ReadingMode.Original) p.trans.length else 0
            return orig + trans
        }
    }
}

/**
 * Which row of the 目錄's own list the article [currentId] stands on. A part's name is a row of its
 * own, so counting the articles alone stops short by as many parts as stand above it — in 文鈔, whose
 * 卷 are many, by enough to open the list a screen away from where one is reading.
 */
fun contentsRow(entries: List<ArticleEntry>, bare: Set<String>, currentId: String): Int {
    var row = 0
    var part: String? = null
    for (e in entries) {
        if (e.part.isNotBlank() && e.part != part && e.part !in bare) {
            part = e.part
            row++
        }
        if (e.part in bare) part = e.part
        if (e.id == currentId) return row
        row += 1 + e.subheads.size
    }
    return 0
}

/**
 * How far through the article the top of the page is, from 0 to 1: the characters above it, plus
 * [within] of the paragraph it is in. [index] is the paragraph at the top; the header counts as 0.
 */
fun readingProgress(length: ReadingLength, index: Int, within: Float): Float {
    if (length.total <= 0) return 0f
    val i = index.coerceIn(0, length.starts.size - 2)
    val start = length.starts[i]
    val size = length.starts[i + 1] - start
    val at = start + size * within.coerceIn(0f, 1f)
    return (at / length.total).coerceIn(0f, 1f)
}

/**
 * [text] with each character in the one script, so that a word typed in 簡體 is found in a page set
 * in 繁體 and the other way round. Character by character, so every offset still points where it did;
 * a character whose conversion is not one character is left as it stands.
 */
fun fold(text: String, convert: (String) -> String): String {
    val out = StringBuilder(text.length)
    for (c in text) {
        val one = convert(c.toString())
        out.append(if (one.length == 1) one else c)
    }
    return out.toString()
}

/** The one-script fold a find uses, held so a composable can keep it between frames. */
class ScriptFold(val fold: (String) -> String)

/**
 * Each row of a 目錄 as one script, kept so that a letter typed into the filter does not fold the
 * whole book again. The part a row stands under is folded with it, so 「書一」 finds its letters.
 */
fun foldedContents(entries: List<ArticleEntry>, convert: (String) -> String): List<String> =
    entries.map { e -> fold((listOf(e.title, e.part) + e.subheads.map { it.title }).joinToString("\u0000"), convert) }

/**
 * The rows of a 目錄 that answer [query]: 大安法師問答 holds 820 of them and 600問 621, and neither is
 * read by scrolling. 繁體 and 簡體 alike ([folded] from [foldedContents]); nothing typed is every row.
 */
fun filterContents(entries: List<ArticleEntry>, folded: List<String>, query: String, convert: (String) -> String): List<ArticleEntry> {
    val q = fold(query.trim(), convert)
    if (q.isEmpty()) return entries
    return entries.filterIndexed { i, _ -> folded.getOrNull(i)?.contains(q, ignoreCase = true) == true }
}

/** One run of text as the page shows it: which paragraph it belongs to, which layer, and its words. */
data class Shown(val paragraph: Int, val layer: Layer, val text: String)

/**
 * Where [query] stands in the article, in what is shown: the original, the 白話, or both, as the
 * page shows them. Offsets are the displayed ones, so a find can be drawn where the eye is looking.
 */
fun findInArticle(shown: List<Shown>, query: String, convert: (String) -> String): List<Span> {
    val q = fold(query.trim(), convert)
    if (q.isEmpty()) return emptyList()
    val found = ArrayList<Span>()
    for (s in shown) {
        val folded = fold(s.text, convert)
        var at = folded.indexOf(q, ignoreCase = true)
        while (at >= 0) {
            found += Span(s.layer, Spot(s.paragraph, at), Spot(s.paragraph, at + q.length))
            at = folded.indexOf(q, at + 1, ignoreCase = true)
        }
    }
    return found.sortedWith(compareBy({ it.from.paragraph }, { it.layer != Layer.Orig }, { it.from.offset }))
}

/** The paces 朗讀 offers, in turn: a little slower, its own, and two that get on. */
val ReadRates: List<Float> = listOf(0.8f, 1f, 1.25f, 1.5f)

/** The next pace after [rate], coming round to the first again. */
fun nextRate(rate: Float): Float =
    ReadRates.firstOrNull { it > rate + 0.01f } ?: ReadRates.first()

/** A pace as it is written on the button: 1×, 1.25×, with no trailing nought. */
fun rateText(rate: Float): String {
    val hundredths = Math.round(rate * 100f)
    val whole = hundredths / 100
    val rest = hundredths % 100
    val text = when {
        rest == 0 -> "$whole"
        rest % 10 == 0 -> "$whole.${rest / 10}"
        else -> "$whole.${if (rest < 10) "0$rest" else "$rest"}"
    }
    return "$text×"
}
