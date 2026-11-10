package org.foyue.lotus.feature.reader

import org.foyue.lotus.corpus.Paragraph
import org.foyue.lotus.corpus.ParagraphKind
import org.foyue.lotus.data.Record
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PassageTest {
    private fun para(i: Int, orig: String, trans: String? = null) = Paragraph(i, ParagraphKind.Text, orig, trans, null, emptyList())

    private fun sentence(text: String, at: Int) = sentenceAround(text, at).let { text.substring(it.first, it.last + 1) }

    @Test
    fun sentenceRunsToItsFullStopAndClosingQuote() {
        val t = "信願念佛。求生西方！問曰：「何以故？」答曰"
        assertEquals("信願念佛。", sentence(t, 1))
        assertEquals("信願念佛。", sentence(t, 4))
        assertEquals("求生西方！", sentence(t, 6))
        assertEquals("問曰：「何以故？」", sentence(t, 10))
        assertEquals("答曰", sentence(t, t.length - 1))
    }

    @Test
    fun sentenceStopsAtLineBreaks() {
        val t = "第一行\n第二行"
        assertEquals("第一行", sentence(t, 0))
        assertEquals("第二行", sentence(t, 5))
    }

    @Test
    fun spanTextJoinsParagraphsByLine() {
        val ps = listOf(para(0, "甲乙丙丁"), para(1, "戊己庚"), para(2, "辛壬"))
        val span = Span(Layer.Orig, Spot(0, 2), Spot(2, 1))
        assertEquals("丙丁\n戊己庚\n辛", textOf(ps, span))
        assertEquals(2 until 4, span.within(0, 4))
        assertEquals(0 until 3, span.within(1, 3))
        assertNull(Span(Layer.Orig, Spot(0, 2), Spot(0, 2)).within(0, 4))
    }

    @Test
    fun spanOfOrdersItsEnds() {
        val s = Span.of(Layer.Trans, Spot(3, 1), Spot(1, 5))
        assertEquals(Spot(1, 5), s.from)
        assertEquals(Spot(3, 1), s.to)
    }

    @Test
    fun offsetsMapOneForOneWhenLengthsAgree() {
        val map = ScriptOffsets("发愿") { it.replace("发", "發").replace("愿", "願") }
        assertEquals(1, map.toDisplay(1))
        assertEquals(2, map.toSource(2))
    }

    @Test
    fun offsetsMapThroughPrefixesWhenAPhraseChangesLength() {
        // A converter that turns one character into two.
        val map = ScriptOffsets("甲乙丙") { it.replace("乙", "乙乙") }
        assertEquals(1, map.toDisplay(1))
        assertEquals(3, map.toDisplay(2))
        assertEquals(4, map.toDisplay(3))
        assertEquals(2, map.toSource(3))
        assertEquals(3, map.toSource(4))
    }

    @Test
    fun markRoundTripsThroughJson() {
        val mark = PassageMark.of(Span(Layer.Trans, Spot(2, 3), Spot(4, 1)))
        assertEquals(mark, PassageMark.decode(mark.encode()))
        assertNull(PassageMark.decode(null))
        assertNull(PassageMark.decode("not json"))
    }

    private fun note(span: Span, quote: String) = Record(
        id = "n", type = "note", date = "2026-10-30", createdAt = 0, updatedAt = 0,
        refQuote = quote, data = PassageMark.of(span).encode(),
    )

    @Test
    fun markIsFoundWhereItWasMade() {
        val ps = listOf(para(0, "南無阿彌陀佛。"))
        val span = Span(Layer.Orig, Spot(0, 2), Spot(0, 6))
        assertEquals(span, locate(note(span, "阿彌陀佛"), ps))
    }

    @Test
    fun markFollowsItsWordsWhenTheTextMoved() {
        val revised = listOf(para(0, "一心南無阿彌陀佛。"))
        val span = Span(Layer.Orig, Spot(0, 2), Spot(0, 6))
        assertEquals(Span(Layer.Orig, Spot(0, 4), Spot(0, 8)), locate(note(span, "阿彌陀佛"), revised))
    }

    @Test
    fun markWhoseWordsAreGoneIsNotDrawn() {
        val revised = listOf(para(0, "信願念佛。"))
        assertNull(locate(note(Span(Layer.Orig, Spot(0, 2), Spot(0, 6)), "阿彌陀佛"), revised))
    }

    @Test
    fun markOnWordsThatStandTwiceIsNotGuessedAtOnceTheTextMoved() {
        // Marked on the second 念佛; words added in front leave its offsets on something else.
        val span = Span(Layer.Orig, Spot(0, 7), Spot(0, 9))
        assertEquals(span, locate(note(span, "念佛"), listOf(para(0, "一心念佛，常時念佛。"))))
        assertNull(locate(note(span, "念佛"), listOf(para(0, "勸人一心念佛，常時念佛。"))))
    }

    @Test
    fun readingAloudGoesSentenceBySentenceFromAParagraph() {
        val ps = listOf(
            para(0, "不讀。"),
            Paragraph(1, ParagraphKind.Text, "信願念佛。求生西方！", "白話一。白話二。", null, emptyList()),
            Paragraph(2, ParagraphKind.Source, "——出處", null, null, emptyList()),
            para(3, "第一行\n第二行"),
        )
        val orig = sentencesOf(ps, 1, Layer.Orig)
        assertEquals(listOf("信願念佛。", "求生西方！", "第一行", "第二行"), orig.map { it.text })
        assertEquals(Span(Layer.Orig, Spot(1, 5), Spot(1, 10)), orig[1].span)
        assertEquals(Span(Layer.Orig, Spot(3, 4), Spot(3, 7)), orig[3].span)
        // In the vernacular where a paragraph has it, else the original.
        val trans = sentencesOf(ps, 1, Layer.Trans)
        assertEquals(listOf("白話一。", "白話二。", "第一行", "第二行"), trans.map { it.text })
        assertEquals(Layer.Orig, trans[2].span.layer)
    }
}
