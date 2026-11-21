package org.foyue.lotus.feature.reader

import androidx.compose.ui.text.style.LineBreak
import org.foyue.lotus.corpus.ArticleEntry
import org.foyue.lotus.corpus.Paragraph
import org.foyue.lotus.corpus.ParagraphKind
import org.foyue.lotus.data.ReadingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The reading page's arithmetic: how far through an article the page is, and finding words in it. */
class ReaderTypeTest {
    private fun p(index: Int, orig: String, trans: String? = null, kind: ParagraphKind = ParagraphKind.Text) =
        Paragraph(index = index, kind = kind, orig = orig, trans = trans, source = null, notes = emptyList())

    @Test
    fun `the page breaks its lines as print does`() {
        // 禁則處理: a 。or a 」 must never begin a line, and the slower breaker is what a page of scripture is worth.
        assertEquals(LineBreak.Strictness.Strict, ReadingBreak.strictness)
        assertEquals(LineBreak.Strategy.HighQuality, ReadingBreak.strategy)
    }

    @Test
    fun `progress follows characters, not paragraphs`() {
        // One long letter and two short verses: a third of the way through the letter is not a third of the article.
        val length = ReadingLength.of(listOf(p(0, "一".repeat(900)), p(1, "偈一"), p(2, "偈二")))
        assertEquals(904, length.total)
        assertEquals(0f, readingProgress(length, 0, 0f), 0.001f)
        // Halfway down the first paragraph is about halfway through the article.
        assertTrue(readingProgress(length, 0, 0.5f) in 0.48f..0.51f)
        // Reaching the second paragraph is already almost the end.
        assertTrue(readingProgress(length, 1, 0f) > 0.99f)
    }

    @Test
    fun `a paired paragraph counts both of its texts`() {
        val length = ReadingLength.of(listOf(p(0, "原文四字", "白話八個字啊")))
        assertEquals(4 + 6, length.total)
    }

    @Test
    fun `the source line of a passage weighs nothing`() {
        val length = ReadingLength.of(listOf(p(0, "正文"), p(1, "出處", kind = ParagraphKind.Source)))
        assertEquals(2, length.total)
    }

    @Test
    fun `a mode that shows one text counts only that text`() {
        val paragraphs = listOf(p(0, "原文四字", "白話八個字啊"), p(1, "只有原文"))
        // 原文 alone: the 白話 under it is not on the page, so it is not part of the way through.
        assertEquals(4 + 4, ReadingLength.of(paragraphs, ReadingMode.Original).total)
        // 白話 alone: a paragraph with none of its own still shows its original, and weighs that.
        assertEquals(6 + 4, ReadingLength.of(paragraphs, ReadingMode.Translation).total)
        assertEquals(4 + 6 + 4, ReadingLength.of(paragraphs, ReadingMode.Paired).total)
    }

    /** A book's 目錄 as the sheet lists it: a part's name is a row of its own above its articles. */
    private fun e(id: String, part: String, title: String, sort: Int) =
        ArticleEntry(id = id, bookId = "b", sort = sort, part = part, chapter = "", title = title, summary = "", hasTrans = false, chars = 0)

    @Test
    fun `the 目錄 counts a part's name as a row of its own`() {
        val entries = listOf(
            e("a", "卷一", "書一", 0),
            e("b", "卷一", "書二", 1),
            e("c", "卷二", "書三", 2),
        )
        // 卷一, 書一, 書二, 卷二, 書三
        assertEquals(1, contentsRow(entries, emptySet(), "a"))
        assertEquals(2, contentsRow(entries, emptySet(), "b"))
        assertEquals(4, contentsRow(entries, emptySet(), "c"))
    }

    @Test
    fun `a part that is its own one article has no row above it`() {
        val entries = listOf(
            e("a", "一、讚淨土超勝", "一、讚淨土超勝", 0),
            e("b", "卷二", "書二", 1),
        )
        val bare = setOf("一、讚淨土超勝")
        assertEquals(0, contentsRow(entries, bare, "a"))
        assertEquals(2, contentsRow(entries, bare, "b"))
    }

    @Test
    fun `the topics under a long article are rows the next article stands below`() {
        val topics = listOf(org.foyue.lotus.corpus.Subhead(1, "論理事"), org.foyue.lotus.corpus.Subhead(12, "論心性"))
        val entries = listOf(
            e("a", "八、釋普通疑惑", "八、釋普通疑惑", 0).copy(subheads = topics),
            e("b", "九、諭在家善信", "甲、示倫常大教", 1),
        )
        val bare = setOf("八、釋普通疑惑")
        assertEquals(0, contentsRow(entries, bare, "a"))
        // a, its two topics, then 九's own name: b is the fifth row.
        assertEquals(4, contentsRow(entries, bare, "b"))
    }

    @Test
    fun `a topic's name finds its article`() {
        val entries = listOf(
            e("a", "八、釋普通疑惑", "八、釋普通疑惑", 0).copy(subheads = listOf(org.foyue.lotus.corpus.Subhead(55, "論師道"))),
            e("b", "九", "甲、示倫常大教", 1),
        )
        val folded = foldedContents(entries) { it }
        assertEquals(listOf("a"), filterContents(entries, folded, "師道") { it }.map { it.id })
    }

    /** A rough 繁→簡 for the tests: the few characters they use, one for one. */
    private val toSimple = mapOf("願" to "愿", "淨" to "净", "慮" to "虑", "問" to "问")
    private fun simple(text: String) = toSimple[text] ?: text

    @Test
    fun `a word of the title finds its article, in either script`() {
        val entries = listOf(
            e("a", "書一", "信願行三", 0),
            e("b", "書一", "淨土法門", 1),
            e("c", "書二", "臨終切要", 2),
        )
        val folded = foldedContents(entries, ::simple)
        // Nothing typed is the whole book.
        assertEquals(3, filterContents(entries, folded, "  ", ::simple).size)
        assertEquals(listOf("a"), filterContents(entries, folded, "信願", ::simple).map { it.id })
        // 簡體 typed, 繁體 on the page, and the other way round.
        assertEquals(listOf("a"), filterContents(entries, folded, "信愿", ::simple).map { it.id })
        assertEquals(listOf("b"), filterContents(entries, folded, "净土", ::simple).map { it.id })
        // The part a row stands under is matched with it.
        assertEquals(listOf("c"), filterContents(entries, folded, "書二", ::simple).map { it.id })
        assertEquals(emptyList<String>(), filterContents(entries, folded, "沒有的", ::simple).map { it.id })
    }

    @Test
    fun `a title and the part under it are not read as one word`() {
        val entries = listOf(e("a", "書一", "信願行", 0))
        val folded = foldedContents(entries, ::simple)
        // 「一信」 runs over the join between the part's name and the title: it is not there to find.
        assertEquals(emptyList<String>(), filterContents(entries, folded, "一信", ::simple).map { it.id })
    }

    @Test
    fun `an article the book does not hold opens the 目錄 at its head`() {
        assertEquals(0, contentsRow(listOf(e("a", "", "書一", 0)), emptySet(), "z"))
        assertEquals(0, contentsRow(emptyList(), emptySet(), "a"))
    }

    @Test
    fun `progress stays inside the page even past the last paragraph`() {
        val length = ReadingLength.of(listOf(p(0, "一二三")))
        assertEquals(1f, readingProgress(length, 9, 2f), 0.001f)
        assertEquals(0f, readingProgress(length, -3, -1f), 0.001f)
    }

    @Test
    fun `an empty article has nowhere to be`() {
        assertEquals(0f, readingProgress(ReadingLength.of(emptyList()), 0, 0.5f), 0.001f)
    }

    /** 繁 to 簡, one character at a time, as the app's table does for the characters this test uses. */
    private val toSimplified: (String) -> String = { text ->
        text.map { c ->
            when (c) {
                '願' -> '愿'
                '彌' -> '弥'
                '陀' -> '陀'
                '無' -> '无'
                '經' -> '经'
                else -> c
            }
        }.joinToString("")
    }

    @Test
    fun `folding keeps every offset where it was`() {
        val folded = fold("南無阿彌陀佛", toSimplified)
        assertEquals("南无阿弥陀佛", folded)
        assertEquals(6, folded.length)
    }

    @Test
    fun `a word typed in simplified is found in a page set in traditional`() {
        val shown = listOf(Shown(3, Layer.Orig, "信願念佛，求生西方。願願相續。"))
        val found = findInArticle(shown, "愿", toSimplified)
        assertEquals(3, found.size)
        assertEquals(Spot(3, 1), found[0].from)
        assertEquals(Spot(3, 2), found[0].to)
        assertEquals(Spot(3, 10), found[1].from)
        assertEquals(Spot(3, 11), found[2].from)
    }

    @Test
    fun `finds are read in the page's order, the original before its vernacular`() {
        val shown = listOf(
            Shown(1, Layer.Trans, "念佛的人"),
            Shown(1, Layer.Orig, "念佛"),
            Shown(0, Layer.Orig, "念佛"),
        )
        val found = findInArticle(shown, "念佛", toSimplified)
        assertEquals(listOf(0 to Layer.Orig, 1 to Layer.Orig, 1 to Layer.Trans), found.map { it.from.paragraph to it.layer })
    }

    @Test
    fun `nothing is looked for in nothing`() {
        val shown = listOf(Shown(0, Layer.Orig, "念佛"))
        assertTrue(findInArticle(shown, "   ", toSimplified).isEmpty())
        assertTrue(findInArticle(shown, "", toSimplified).isEmpty())
    }

    @Test
    fun `the pace comes round again`() {
        assertEquals(1f, nextRate(0.8f))
        assertEquals(1.25f, nextRate(1f))
        assertEquals(1.5f, nextRate(1.25f))
        assertEquals(0.8f, nextRate(1.5f))
        // A pace restored from an older setting still steps on to the next one above it.
        assertEquals(1.25f, nextRate(1.1f))
    }

    @Test
    fun `a pace is written with no trailing nought`() {
        assertEquals("1×", rateText(1f))
        assertEquals("0.8×", rateText(0.8f))
        assertEquals("1.25×", rateText(1.25f))
        assertEquals("1.5×", rateText(1.5f))
    }
}
