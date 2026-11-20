package org.foyue.lotus.corpus

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipInputStream

/** A book the user added from a file of their own, cut into chapters of paragraphs. */
data class OwnBook(val title: String, val chapters: List<OwnChapter>)

data class OwnChapter(val title: String, val paragraphs: List<String>)

/** Why a file could not be taken in. */
class OwnBookError(val kind: Kind) : Exception(kind.name) {
    enum class Kind { Unsupported, Empty, Unreadable }
}

/**
 * Reads a book the user chose from their phone: plain text (.txt, in UTF-8, GB18030
 * or Big5), EPUB, or a Word document (.docx). It stays on the phone; nothing here is sent anywhere.
 */
object OwnBookParser {
    /** Chapters longer than this, or a text with no chapter headings, are cut into parts about this long. */
    const val PART_CHARS = 6_000

    /** The name given to text that comes before a book's first heading. */
    const val OPENING = "卷首"

    fun parse(fileName: String, bytes: ByteArray): OwnBook {
        val name = fileName.substringBeforeLast('.').trim().ifEmpty { fileName }
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val book = when {
            ext == "docx" || Docx.isDocx(bytes) -> docx(name, bytes)
            ext == "epub" || isZip(bytes) -> epub(name, bytes)
            ext == "txt" || ext == "text" || ext == "" -> text(name, decode(bytes))
            else -> throw OwnBookError(OwnBookError.Kind.Unsupported)
        }
        if (book.chapters.none { it.paragraphs.isNotEmpty() }) throw OwnBookError(OwnBookError.Kind.Empty)
        return book
    }

    private fun isZip(b: ByteArray) = b.size > 4 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte()

    /** UTF-8 if the bytes are valid UTF-8, else GB18030 or Big5, whichever reads with fewer odd characters. */
    fun decode(bytes: ByteArray): String {
        val body = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) bytes.copyOfRange(3, bytes.size) else bytes
        strict(body, Charsets.UTF_8)?.let { return it }
        val candidates = listOf("GB18030", "Big5").mapNotNull { name ->
            runCatching { Charset.forName(name) }.getOrNull()?.let { cs -> String(body, cs) }
        }
        return candidates.maxByOrNull(::plausibility) ?: throw OwnBookError(OwnBookError.Kind.Unreadable)
    }

    /**
     * How much a decoding reads like Chinese prose: common characters and punctuation
     * count for it; the box-drawing, vertical-form and private-use signs a wrong
     * encoding scatters, and replacement marks, count heavily against it.
     */
    private fun plausibility(t: String): Int = t.sumOf { c ->
        when (c) {
            '\uFFFD' -> -10
            in '\u4E00'..'\u9FFF', in '\u3000'..'\u303F', in '\uFF00'..'\uFFEF', in ' '..'~', '\n', '\r', '\t' -> 1
            in '\u2500'..'\u257F', in '\uFE30'..'\uFE4F', in '\uE000'..'\uF8FF' -> -10
            else -> if (Character.isISOControl(c)) -10 else 0
        }.toInt()
    }

    private fun strict(bytes: ByteArray, cs: Charset): String? = try {
        cs.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        null
    }

    private val HEADING = Regex(
        "^(第[一二三四五六七八九十百千零〇两兩0-9０-９]+[章回卷篇品節节部集講讲課课]|卷[一二三四五六七八九十百千0-9]+|" +
            "序言?|自序|前言|引言|緒論|绪论|後記|后记|跋|附錄|附录|目錄|目录|Chapter\\s*\\d+)",
        RegexOption.IGNORE_CASE,
    )

    /** A line that names a chapter: short, and starting the way chapter headings do. */
    fun isHeading(line: String): Boolean = line.length <= 40 && HEADING.containsMatchIn(line) && HEADING.find(line)!!.range.first == 0

    /** Plain text: one paragraph per line (or per blank-line block), chapters at their headings. */
    fun text(name: String, text: String): OwnBook {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
            .map { it.trim { c -> c.isWhitespace() || c == '\u3000' } }
        val chapters = mutableListOf<OwnChapter>()
        var title = ""
        var paragraphs = mutableListOf<String>()
        fun close() {
            if (paragraphs.isNotEmpty() || title.isNotEmpty()) chapters += OwnChapter(title, paragraphs)
            paragraphs = mutableListOf()
        }
        for (line in lines) {
            when {
                line.isEmpty() -> Unit
                isHeading(line) -> { close(); title = line }
                else -> paragraphs += line
            }
        }
        close()
        var kept = chapters.filter { it.paragraphs.isNotEmpty() }
        // What comes before the first heading: one short line is the book's own name and is left out;
        // anything more is kept as 卷首.
        val first = kept.firstOrNull()
        if (first != null && first.title.isEmpty() && kept.size > 1) {
            kept = if (first.paragraphs.size == 1 && looksLikeTitle(first.paragraphs[0], name)) kept.drop(1)
            else listOf(first.copy(title = OPENING)) + kept.drop(1)
        }
        return OwnBook(name, cut(kept))
    }

    /**
     * Whether the one line before a book's first heading is its name rather than its words.
     * A name is short and stops where it stops; a sentence ends in sentence punctuation, so
     * a 如是我聞。 standing before 第一品 is kept as [OPENING] and not taken for the title.
     */
    fun looksLikeTitle(line: String, bookName: String): Boolean {
        if (line == bookName.trim()) return true
        return line.length <= 20 && line.last() !in "。．.！!？?；;，,、：:\u2026"
    }

    /**
     * Chapters that run long, and a text that had no headings at all, are cut into
     * parts of about [PART_CHARS], at paragraph ends; untitled parts are numbered.
     */
    fun cut(chapters: List<OwnChapter>): List<OwnChapter> = chapters.flatMap { ch ->
        val parts = mutableListOf<MutableList<String>>(mutableListOf())
        var size = 0
        for (p in ch.paragraphs) {
            if (size > 0 && size + p.length > PART_CHARS) {
                parts += mutableListOf<String>()
                size = 0
            }
            parts.last() += p
            size += p.length
        }
        parts.filter { it.isNotEmpty() }.mapIndexed { i, ps ->
            val title = when {
                ch.title.isEmpty() -> ""
                parts.size > 1 -> "${ch.title}（${i + 1}）"
                else -> ch.title
            }
            OwnChapter(title, ps)
        }
    }.mapIndexed { i, ch -> if (ch.title.isEmpty()) ch.copy(title = "${i + 1}") else ch }

    /**
     * A Word document: chapters at the paragraphs styled as headings; with none, read as
     * plain text is, so a 第一章 typed as an ordinary line still starts a chapter.
     */
    fun docx(name: String, bytes: ByteArray): OwnBook {
        val paragraphs = Docx.paragraphs(bytes) ?: throw OwnBookError(OwnBookError.Kind.Unreadable)
        if (paragraphs.none { it.heading }) return text(name, paragraphs.joinToString("\n") { it.text })
        val chapters = mutableListOf<OwnChapter>()
        var title = ""
        var body = mutableListOf<String>()
        for (p in paragraphs) {
            if (p.heading && p.text.length <= 60) {
                if (body.isNotEmpty()) chapters += OwnChapter(title.ifEmpty { OPENING }, body)
                title = p.text
                body = mutableListOf()
            } else {
                body += p.text
            }
        }
        if (body.isNotEmpty()) chapters += OwnChapter(title.ifEmpty { OPENING }, body)
        return OwnBook(name, cut(chapters))
    }

    /** EPUB: the reading order from its package file, each document's headings and paragraphs. */
    fun epub(name: String, bytes: ByteArray): OwnBook {
        val files = HashMap<String, ByteArray>()
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (!e.isDirectory) files[e.name] = zip.readBytes()
                }
            }
        } catch (_: Exception) {
            throw OwnBookError(OwnBookError.Kind.Unreadable)
        }
        val container = files["META-INF/container.xml"]?.toString(Charsets.UTF_8) ?: throw OwnBookError(OwnBookError.Kind.Unreadable)
        val opfPath = Regex("full-path\\s*=\\s*\"([^\"]+)\"").find(container)?.groupValues?.get(1) ?: throw OwnBookError(OwnBookError.Kind.Unreadable)
        val opf = files[opfPath]?.toString(Charsets.UTF_8) ?: throw OwnBookError(OwnBookError.Kind.Unreadable)
        val base = opfPath.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        val title = Regex("<dc:title[^>]*>(.*?)</dc:title>", RegexOption.DOT_MATCHES_ALL).find(opf)?.groupValues?.get(1)
            ?.let { unescape(it).trim() }?.takeIf { it.isNotEmpty() } ?: name
        val manifest = Regex("<item\\b[^>]*>").findAll(opf).associate { m ->
            attr(m.value, "id") to attr(m.value, "href")
        }
        val spine = Regex("<itemref\\b[^>]*>").findAll(opf).map { attr(it.value, "idref") }.toList()
        val chapters = spine.mapNotNull { id ->
            val href = manifest[id]?.substringBefore('#') ?: return@mapNotNull null
            val doc = entry(files, base, href)?.toString(Charsets.UTF_8) ?: return@mapNotNull null
            chapterOf(doc)
        }.filter { it.paragraphs.isNotEmpty() }
        return OwnBook(title, cut(chapters))
    }

    /**
     * The file a spine entry points at. A href is percent-encoded, where a plus is a plus
     * and not a space (that is a form's rule, not a path's), so it is decoded here rather
     * than with URLDecoder; a name that was never encoded is looked for as it stands.
     */
    private fun entry(files: Map<String, ByteArray>, base: String, href: String): ByteArray? =
        files[resolve(base, percentDecode(href))] ?: files[resolve(base, href)]

    /** Percent-decoding for a path: %XX becomes its byte, read as UTF-8; everything else stands. */
    fun percentDecode(href: String): String {
        if ('%' !in href) return href
        val out = java.io.ByteArrayOutputStream(href.length)
        var i = 0
        while (i < href.length) {
            val c = href[i]
            val hex = if (c == '%' && i + 2 < href.length) href.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (hex != null) {
                out.write(hex)
                i += 3
            } else {
                out.write(c.toString().toByteArray(Charsets.UTF_8))
                i++
            }
        }
        return out.toString("UTF-8")
    }

    private fun attr(tag: String, name: String) =
        Regex("\\b$name\\s*=\\s*\"([^\"]*)\"").find(tag)?.groupValues?.get(1).orEmpty()

    private fun resolve(base: String, href: String): String {
        val parts = ArrayDeque<String>()
        (base + href).split('/').forEach { p ->
            when (p) {
                "", "." -> Unit
                ".." -> parts.removeLastOrNull()
                else -> parts.addLast(p)
            }
        }
        return parts.joinToString("/")
    }

    /** One XHTML document: its first heading as the title, and the text of its blocks as paragraphs. */
    fun chapterOf(html: String): OwnChapter {
        val body = html.substringAfter("<body", html).substringAfter('>')
            .replace(Regex("<(script|style)\\b.*?</\\1>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
        val heading = Regex("<h[1-3][^>]*>(.*?)</h[1-3]>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)).find(body)
        val title = heading?.groupValues?.get(1)?.let { plain(it) }.orEmpty()
        val rest = if (heading != null) body.removeRange(heading.range) else body
        val blocks = rest
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</(p|div|h[1-6]|li|blockquote|tr)>", RegexOption.IGNORE_CASE), "\n")
        val paragraphs = plain(blocks, keepLines = true).split('\n')
            .map { it.trim { c -> c.isWhitespace() || c == '\u3000' } }
            .filter { it.isNotEmpty() }
        return OwnChapter(title, paragraphs)
    }

    private fun plain(html: String, keepLines: Boolean = false): String {
        val t = unescape(html.replace(Regex("<[^>]+>"), ""))
        return if (keepLines) t else t.replace(Regex("\\s+"), " ").trim()
    }

    private fun unescape(s: String): String = s
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
        .replace(Regex("&#[xX]([0-9a-fA-F]+);")) { m -> m.groupValues[1].toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value }
        .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
}
