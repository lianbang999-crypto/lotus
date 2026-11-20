package org.foyue.lotus.corpus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OwnBooksTest {
    private val sample = "書名\n\n第一章 發心\n　　信願念佛。\n求生西方。\n\n第二章 持名\n南無阿彌陀佛。\n"

    @Test
    fun textIsCutAtItsChapterHeadings() {
        val book = OwnBookParser.parse("我的書.txt", sample.toByteArray())
        assertEquals("我的書", book.title)
        // The one short line before the first heading is the book's name, not a part of it.
        assertEquals(listOf("第一章 發心", "第二章 持名"), book.chapters.map { it.title })
        assertEquals(listOf("信願念佛。", "求生西方。"), book.chapters[0].paragraphs)
    }

    @Test
    fun linesBeforeTheFirstHeadingAreNotLost() {
        val book = OwnBookParser.text("書", "開卷語。\n再說一句。\n第一章\n正文。")
        assertEquals(listOf("卷首", "第一章"), book.chapters.map { it.title })
        assertEquals(listOf("開卷語。", "再說一句。"), book.chapters[0].paragraphs)
    }

    /**
     * The line before a first heading is dropped only where it reads like a name. A sentence
     * stops where sentences stop, so 如是我聞。 standing before 第一品 is the book's own words.
     */
    @Test
    fun anOpeningSentenceIsNotMistakenForTheTitle() {
        val book = OwnBookParser.text("測試", "如是我聞。\n第一品\n這是測試正文。")
        assertEquals(listOf("卷首", "第一品"), book.chapters.map { it.title })
        assertEquals(listOf("如是我聞。"), book.chapters[0].paragraphs)
        // A name of its own, and the file's own name, are still left out.
        assertEquals(listOf("第一品"), OwnBookParser.text("書", "淨土十要\n第一品\n正文。").chapters.map { it.title })
        assertEquals(listOf("第一品"), OwnBookParser.text("測試", "測試\n第一品\n正文。").chapters.map { it.title })
    }

    @Test
    fun chineseTextIsReadInWhicheverEncodingItCameIn() {
        for (cs in listOf("UTF-8", "GB18030", "Big5")) {
            val back = OwnBookParser.decode("念佛一聲，福增無量。".toByteArray(charset(cs)))
            assertEquals(cs, "念佛一聲，福增無量。", back)
        }
        // A UTF-8 byte-order mark is dropped.
        assertEquals("南無", OwnBookParser.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "南無".toByteArray()))
    }

    @Test
    fun aTextWithNoHeadingsIsCutIntoNumberedParts() {
        val para = "阿".repeat(1_000)
        val book = OwnBookParser.text("書", List(14) { para }.joinToString("\n"))
        assertTrue(book.chapters.size >= 2)
        assertEquals("1", book.chapters[0].title)
        assertTrue(book.chapters.all { ch -> ch.paragraphs.sumOf { it.length } <= OwnBookParser.PART_CHARS })
        assertEquals(14, book.chapters.sumOf { it.paragraphs.size })
    }

    @Test
    fun headingsAreShortLinesThatStartLikeOne() {
        assertTrue(OwnBookParser.isHeading("第十二回 念佛"))
        assertTrue(OwnBookParser.isHeading("卷三"))
        assertTrue(OwnBookParser.isHeading("序"))
        assertFalse(OwnBookParser.isHeading("他說第一章寫得好"))
        assertFalse(OwnBookParser.isHeading("第一章" + "很長".repeat(30)))
    }

    private fun epub(): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(name: String, text: String) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() }
            put("mimetype", "application/epub+zip")
            put("META-INF/container.xml", """<container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>""")
            put(
                "OEBPS/content.opf",
                """<package><metadata><dc:title>淨土&amp;念佛</dc:title></metadata>
                <manifest><item id="c1" href="text/one.xhtml"/><item id="c2" href="text/two%20b.xhtml"/><item id="css" href="s.css"/></manifest>
                <spine><itemref idref="c2"/><itemref idref="c1"/></spine></package>""",
            )
            put("OEBPS/text/one.xhtml", "<html><head><title>x</title><style>p{}</style></head><body><h2>第一章</h2><p>信願&nbsp;念佛。</p><p>求生<b>西方</b>。</p></body></html>")
            put("OEBPS/text/two b.xhtml", "<html><body><h1>序</h1><div>一心<br/>不亂。</div></body></html>")
        }
        return out.toByteArray()
    }

    @Test
    fun epubFollowsItsReadingOrder() {
        val book = OwnBookParser.parse("x.epub", epub())
        assertEquals("淨土&念佛", book.title)
        assertEquals(listOf("序", "第一章"), book.chapters.map { it.title })
        assertEquals(listOf("一心", "不亂。"), book.chapters[0].paragraphs)
        assertEquals(listOf("信願 念佛。", "求生西方。"), book.chapters[1].paragraphs)
    }

    /**
     * A plus in a path is a plus. Decoding a href the way a form's fields are decoded turned it
     * into a space, and the chapter went missing without a word.
     */
    @Test
    fun aChapterWhosePathHoldsAPlusIsStillRead() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(name: String, text: String) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() }
            put("META-INF/container.xml", """<container><rootfiles><rootfile full-path="content.opf"/></rootfiles></container>""")
            put(
                "content.opf",
                """<package><metadata><dc:title>兩章</dc:title></metadata>
                <manifest><item id="a" href="one.xhtml"/><item id="b" href="two+three.xhtml"/></manifest>
                <spine><itemref idref="a"/><itemref idref="b"/></spine></package>""",
            )
            put("one.xhtml", "<html><body><h1>甲</h1><p>第一章的話。</p></body></html>")
            put("two+three.xhtml", "<html><body><h1>乙</h1><p>第二章的話。</p></body></html>")
        }
        val book = OwnBookParser.parse("兩章.epub", out.toByteArray())
        assertEquals(listOf("甲", "乙"), book.chapters.map { it.title })
        assertEquals(listOf("第二章的話。"), book.chapters[1].paragraphs)
        // A href that is percent-encoded still resolves, and a plus inside one stays a plus.
        assertEquals("two three.xhtml", OwnBookParser.percentDecode("two%20three.xhtml"))
        assertEquals("a+b.xhtml", OwnBookParser.percentDecode("a+b.xhtml"))
        assertEquals("念佛.xhtml", OwnBookParser.percentDecode("%E5%BF%B5%E4%BD%9B.xhtml"))
    }

    @Test
    fun otherFilesAndEmptyOnesAreTurnedAway() {
        try {
            OwnBookParser.parse("a.pdf", "%PDF".toByteArray())
            fail()
        } catch (e: OwnBookError) {
            assertEquals(OwnBookError.Kind.Unsupported, e.kind)
        }
        try {
            OwnBookParser.parse("a.txt", "\n\n　\n".toByteArray())
            fail()
        } catch (e: OwnBookError) {
            assertEquals(OwnBookError.Kind.Empty, e.kind)
        }
    }
}
