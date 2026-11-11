package org.foyue.lotus.corpus

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocxTest {
    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            files.forEach { (name, body) -> z.putNextEntry(ZipEntry(name)); z.write(body.toByteArray()); z.closeEntry() }
        }
        return out.toByteArray()
    }

    private fun p(text: String, style: String? = null) =
        "<w:p w:rsidR=\"00A1\"><w:pPr>" + (style?.let { "<w:pStyle w:val=\"$it\"/>" } ?: "") +
            "<w:tabs><w:tab w:val=\"left\" w:pos=\"420\"/></w:tabs></w:pPr><w:r><w:t xml:space=\"preserve\">$text</w:t></w:r></w:p>"

    private fun docx(body: String, styles: String = "") = zip(
        "[Content_Types].xml" to "<Types/>",
        "word/document.xml" to "<?xml version=\"1.0\"?><w:document><w:body>$body<w:sectPr/></w:body></w:document>",
        "word/styles.xml" to "<w:styles>$styles</w:styles>",
    )

    // A Chinese Word names its heading style "1" and calls it "heading 1" inside.
    private val chineseHeading = "<w:style w:type=\"paragraph\" w:styleId=\"1\"><w:name w:val=\"heading 1\"/></w:style>"

    @Test
    fun wordsAreReadInOrderWithTheirHeadings() {
        val bytes = docx(
            p("第一篇", "1") + p("信願念佛。") +
                // Deleted words of a tracked change and a field's code are not the text.
                "<w:p><w:r><w:t>求生</w:t></w:r><w:del><w:r><w:delText>刪去</w:delText></w:r></w:del>" +
                "<w:r><w:instrText>PAGE</w:instrText></w:r><w:r><w:t>西方 &amp; 敦倫</w:t></w:r></w:p>" +
                "<w:p/>" + "<w:p><w:r><w:t>上一行</w:t><w:br/><w:t>下一行</w:t></w:r></w:p>",
            chineseHeading,
        )
        assertTrue(Docx.isDocx(bytes))
        val ps = Docx.paragraphs(bytes)!!
        assertEquals(listOf("第一篇", "信願念佛。", "求生西方 & 敦倫", "上一行", "下一行"), ps.map { it.text })
        assertEquals(listOf(true, false, false, false, false), ps.map { it.heading })
    }

    @Test
    fun aBookIsCutAtItsStyledHeadings() {
        val bytes = docx(p("序文") + p("第一篇", "1") + p("正文一。") + p("第二篇", "1") + p("正文二。"), chineseHeading)
        val book = OwnBookParser.parse("我的書.docx", bytes)
        assertEquals("我的書", book.title)
        assertEquals(listOf("卷首", "第一篇", "第二篇"), book.chapters.map { it.title })
        assertEquals(listOf("正文二。"), book.chapters[2].paragraphs)
    }

    @Test
    fun withNoStyledHeadingsItIsReadAsPlainText() {
        val book = OwnBookParser.parse("書.docx", docx(p("第一章 發心") + p("念佛。") + p("第二章 持名") + p("南無阿彌陀佛。")))
        assertEquals(listOf("第一章 發心", "第二章 持名"), book.chapters.map { it.title })
    }

    @Test
    fun anEpubOrABrokenFileIsNotADocx() {
        val epub = zip("META-INF/container.xml" to "<container/>")
        assertFalse(Docx.isDocx(epub))
        assertFalse(Docx.isDocx("PK not a zip".toByteArray()))
        assertNull(Docx.paragraphs(epub))
    }
}
