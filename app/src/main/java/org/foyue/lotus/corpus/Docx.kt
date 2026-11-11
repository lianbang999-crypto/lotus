package org.foyue.lotus.corpus

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * The words of a Word document (.docx), read on the phone: a .docx is a zip whose
 * `word/document.xml` holds the paragraphs. Only what is written there is taken (no
 * deleted words of tracked changes, no field codes, no pictures); a paragraph styled as
 * a heading (levels 1–3, by the style's own name, so a Chinese Word's "1" is found too)
 * says so. The old binary .doc is not read.
 */
object Docx {
    /** A .docx's type, as a file picker asks for it. */
    const val MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

    data class Paragraph(val text: String, val heading: Boolean)

    /** Whether [bytes] are a .docx: a zip that holds `word/document.xml`. */
    fun isDocx(bytes: ByteArray): Boolean =
        bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() &&
            runCatching { entries(bytes, setOf(DOCUMENT)).containsKey(DOCUMENT) }.getOrDefault(false)

    /** The document's paragraphs in order, empty ones left out; null when it cannot be read as a .docx. */
    fun paragraphs(bytes: ByteArray): List<Paragraph>? {
        val files = runCatching { entries(bytes, setOf(DOCUMENT, STYLES)) }.getOrNull() ?: return null
        val doc = files[DOCUMENT]?.toString(Charsets.UTF_8) ?: return null
        val headings = headingStyles(files[STYLES]?.toString(Charsets.UTF_8).orEmpty())
        val body = doc.substringAfter("<w:body", doc)
        return PARAGRAPH.findAll(body).flatMap { m ->
            val p = m.value
            val style = STYLE.find(p)?.groupValues?.get(1)
            val level = OUTLINE.find(p)?.groupValues?.get(1)?.toIntOrNull()
            val heading = style in headings || (level != null && level <= 2)
            // A line break inside a paragraph starts a new one, as it reads.
            // The paragraph's own settings (its tab stops among them) hold no words.
            textOf(p.replace(SETTINGS, "")).split('\n').map { it.trim { c -> c.isWhitespace() || c == '　' } }
                .filter { it.isNotEmpty() }
                .map { Paragraph(it, heading) }
        }.toList()
    }

    /** The paragraphs as plain text, one to a line. */
    fun text(bytes: ByteArray): String? = paragraphs(bytes)?.joinToString("\n") { it.text }

    private fun textOf(p: String): String {
        val out = StringBuilder()
        PIECE.findAll(p).forEach { m ->
            when {
                m.value.startsWith("<w:tab") -> out.append('\t')
                m.value.startsWith("<w:br") || m.value.startsWith("<w:cr") -> out.append('\n')
                else -> out.append(unescape(m.groupValues[2]))
            }
        }
        return out.toString()
    }

    /** The ids of the styles named "heading 1" to "heading 3", or "Title". */
    private fun headingStyles(styles: String): Set<String> =
        Regex("<w:style\\b[^>]*?w:styleId=\"([^\"]+)\"[^>]*>(.*?)</w:style>", RegexOption.DOT_MATCHES_ALL).findAll(styles)
            .filter { m ->
                val name = Regex("<w:name\\s+w:val=\"([^\"]+)\"").find(m.groupValues[2])?.groupValues?.get(1).orEmpty()
                Regex("(?i)^(heading [1-3]|title)$").matches(name.trim())
            }
            .map { it.groupValues[1] }.toSet()
            .ifEmpty { setOf("Heading1", "Heading2", "Heading3", "Title") }

    private fun entries(bytes: ByteArray, wanted: Set<String>): Map<String, ByteArray> {
        val found = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.name in wanted) found[e.name] = zip.readBytes()
            }
        }
        return found
    }

    private fun unescape(s: String): String = s
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
        .replace(Regex("&#[xX]([0-9a-fA-F]+);")) { m -> m.groupValues[1].toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value }
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    private const val DOCUMENT = "word/document.xml"
    private const val STYLES = "word/styles.xml"
    private val PARAGRAPH = Regex("<w:p\\b[^>]*?(/>|>.*?</w:p>)", RegexOption.DOT_MATCHES_ALL)
    private val SETTINGS = Regex("<w:pPr\\b.*?</w:pPr>", RegexOption.DOT_MATCHES_ALL)
    private val STYLE = Regex("<w:pStyle\\s+w:val=\"([^\"]+)\"")
    private val OUTLINE = Regex("<w:outlineLvl\\s+w:val=\"(\\d+)\"")

    /** A run's words (`<w:t>`, not `<w:delText>` or `<w:instrText>`), a tab, or a break. */
    private val PIECE = Regex("<w:t(\\s[^>]*)?>(.*?)</w:t>|<w:tab\\b[^>]*/>|<w:(br|cr)\\b[^>]*/>", RegexOption.DOT_MATCHES_ALL)
}
