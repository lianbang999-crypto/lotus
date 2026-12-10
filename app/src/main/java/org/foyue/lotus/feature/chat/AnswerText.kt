package org.foyue.lotus.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import org.foyue.lotus.ask.Citation
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.ui.theme.ReadingFont
import org.foyue.lotus.ui.theme.Lotus
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.clickable
import org.foyue.lotus.ui.components.drawLeftRule

/** The small markdown subset the answering services produce. */
sealed interface Block {
    data class Heading(val text: String) : Block

    /** A quoted passage (`> …`), usually scripture. */
    data class Quote(val text: String) : Block
    data class Item(val marker: String, val text: String) : Block
    data class Para(val text: String) : Block
}

object AnswerFormat {
    private val heading = Regex("^#{1,4}\\s+(.*)$")
    private val quote = Regex("^>\\s?(.*)$")
    private val numbered = Regex("^(\\d{1,2})[.、．)]\\s*(.+)$")
    private val bullet = Regex("^[-•*]\\s+(.+)$")
    private val chineseHeading = Regex("^([一二三四五六七八九十]+、.{1,16})$")

    fun blocks(text: String): List<Block> = text.lines().mapNotNull { raw ->
        val line = raw.trim()
        when {
            line.isEmpty() -> null
            heading.matches(line) -> Block.Heading(heading.find(line)!!.groupValues[1].trim('*', ' '))
            quote.matches(line) -> quote.find(line)!!.groupValues[1].trim().takeIf { it.isNotEmpty() }?.let { Block.Quote(it) }
            chineseHeading.matches(line) -> Block.Heading(line)
            numbered.matches(line) -> numbered.find(line)!!.groupValues.let { Block.Item(it[1] + ".", it[2]) }
            bullet.matches(line) -> Block.Item("•", bullet.find(line)!!.groupValues[1])
            else -> Block.Para(line)
        }
    }

    /** Matches **bold** and citation marks such as [3], [1][2] or [1,2]. */
    internal val inline = Regex("\\*\\*(.+?)\\*\\*|\\[(\\d{1,2}(?:\\s*[,，、]\\s*\\d{1,2})*)]")

    /**
     * The answer as plain text, for copying, sharing and selecting: no markdown marks, quoted
     * passages in 「」, and the sources it cites listed after it so the marks still lead somewhere.
     */
    fun plain(text: String, citations: List<Citation> = emptyList()): String {
        val body = body(text, citations)
        val sources = sourceLines(text, citations)
        if (sources.isEmpty()) return body
        return body + "\n\n" + sources
    }

    /** The answer as a picture holds it: its words, and apart, its sources and [from], who gave it. */
    fun pictured(text: String, citations: List<Citation>, from: String): Pair<String, String> =
        body(text, citations) to listOf(sourceLines(text, citations), from).filter { it.isNotEmpty() }.joinToString("\n")

    /** The words alone, with any mark that names no source left out: it would lead nowhere. */
    private fun body(text: String, citations: List<Citation>): String {
        val known = citations.takeIf { it.isNotEmpty() }?.mapTo(HashSet()) { it.n }
        return blocks(text).joinToString("\n") { b ->
            when (b) {
                is Block.Heading -> flat(b.text, known)
                is Block.Quote -> flat(b.text, known).let { if (it.startsWith("「") || it.startsWith("“")) it else "「$it」" }
                is Block.Item -> "${b.marker} ${flat(b.text, known)}"
                is Block.Para -> flat(b.text, known)
            }
        }
    }

    /** One line to each source the answer points at, in its order; empty when it points at none. */
    private fun sourceLines(text: String, citations: List<Citation>): String {
        val marks = cited(text)
        return citations.filter { it.n in marks }.distinctBy { it.n }.sortedBy { it.n }
            .joinToString("\n") { "[${it.n}] 《${it.bookTitle}》〈${it.title}〉" }
    }

    /** The answer as it is read aloud: plain text with no citation marks. */
    fun spoken(text: String): String = blocks(text).joinToString("\n") { b ->
        val t = when (b) {
            is Block.Heading -> b.text
            is Block.Quote -> b.text
            is Block.Item -> b.text
            is Block.Para -> b.text
        }
        inline.replace(t) { m -> m.groups[1]?.value ?: "" }.replace("**", "")
    }

    /** The sources the answer itself points at, in the order its marks appear. */
    fun cited(text: String): List<Int> =
        inline.findAll(text).mapNotNull { it.groups[2]?.value }.flatMap(::numbers).distinct().toList()

    private fun numbers(marks: String) = marks.split(',', '，', '、').mapNotNull { it.trim().toIntOrNull() }

    /**
     * The citation a quoted passage comes from, or null. A quote is shown as scripture only
     * when its words (marks, punctuation and spacing aside) lie inside the excerpt of a
     * citation that was itself found verbatim in our text; anything else reads as plain words.
     * [letterings] are the scripts the excerpt may be read in besides its own (an answer in
     * simplified quotes a traditional text in simplified); the check is the same in each.
     */
    fun sourceOf(quote: String, citations: List<Citation>, letterings: List<(String) -> String> = emptyList()): Citation? {
        val words = letters(flat(quote).replace(Regex("\\[\\d+]"), ""))
        if (words.length < 6) return null
        return citations.firstOrNull { c ->
            c.exact && against(c).any { text ->
                letters(text).contains(words) || letterings.any { letters(it(text)).contains(words) }
            }
        }
    }

    /**
     * What a quote is checked against: the cited paragraph as the book on the phone has it, 白話 and
     * all, and failing that the service's own excerpt. A search excerpt is forty characters with
     * ellipses, so checking against it alone left all but the shortest quotes unset.
     */
    private fun against(c: Citation): List<String> = listOfNotNull(c.passage, c.passageTrans, c.excerpt)

    private fun letters(s: String) = buildString(s.length) { for (ch in s) if (Character.isLetterOrDigit(ch)) append(ch) }

    private fun flat(s: String, known: Set<Int>? = null): String = inline.replace(s) { m ->
        m.groups[1]?.value ?: numbers(m.groupValues[2]).filter { known == null || it in known }.joinToString("") { "[$it]" }
    }.replace("**", "")
}

@Composable
fun AnswerText(
    text: String,
    style: TextStyle,
    citeColor: Color,
    onCite: (Int) -> Unit,
    modifier: Modifier = Modifier,
    citations: List<Citation> = emptyList(),
) {
    val blocks = remember(text) { AnswerFormat.blocks(text) }
    val script = LocalScript.current
    val letterings = listOf<(String) -> String>(script::invoke, LocalInterfaceScript.current::invoke)
    // A mark that names no source would lead nowhere, so it is not drawn at all.
    val known = remember(citations) { citations.mapTo(HashSet()) { it.n } }
    /**
     * A passage quoted inside a sentence, 「so」, and found in our text: the common form in Chinese.
     * Each quote is looked up once: checking it reads whole paragraphs, in both scripts, and an
     * answer being written would do it again at every word.
     */
    val found = remember(citations, script) { HashMap<String, Citation?>() }
    val quoted: (String) -> Citation? = { q -> found.getOrPut(q) { AnswerFormat.sourceOf(q, citations, letterings) } }
    // Each line is shown in the letters the rest of the app is in (設定 › 顯示 › 語言), the quoted
    // scripture with it: 蓮寶 copies a passage out of the book word for word and never turns 繁簡
    // itself, so the turning is done here, by the same tables the reader uses. What a quote is
    // looked up by stays the text as written, which is what [AnswerFormat.sourceOf] compares.
    val write: (String) -> AnnotatedString = { t -> inline(script(t), citeColor, onCite, known, quoted) }
    // A quoted line already stands as scripture with its source under it; nothing inside it is a link of its own.
    val writeQuote: (String) -> AnnotatedString = { t -> inline(script(t), citeColor, onCite, known) { null } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(style.fontSize.value.dp * 0.6f)) {
        blocks.forEach { b ->
            when (b) {
                is Block.Heading -> Text(
                    write(b.text),
                    style = style.copy(fontWeight = FontWeight.SemiBold, fontSize = style.fontSize * 1.05f),
                    modifier = Modifier.padding(top = 6.dp),
                )
                is Block.Item -> Row {
                    Text(b.marker, style = style.copy(color = citeColor), modifier = Modifier.width(style.fontSize.value.dp * 1.6f))
                    Text(write(b.text), style = style)
                }
                is Block.Para -> Text(write(b.text), style = style)
                is Block.Quote -> {
                    val source = quoted(b.text)
                    if (source == null) {
                        Text(write(b.text), style = style)
                    } else {
                        // Checked against our text: set as scripture, in the reading face, with where it is from.
                        Column(Modifier.drawLeftRule(Lotus.colors.inkFaint.copy(alpha = 0.4f), 2.dp).padding(start = 14.dp)) {
                            Text(writeQuote(b.text), style = style.copy(fontFamily = ReadingFont))
                            Text(
                                script("《${source.bookTitle}》${source.title}"),
                                style = MaterialTheme.typography.labelMedium,
                                color = Lotus.colors.inkFaint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp).clickable(role = Role.Button) { onCite(source.n) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A run of words in 「」 long enough to be a quotation; at most a paragraph of it. */
private val QUOTED = Regex("[「『“]([^「」『』“”]{6,240})[」』”]")

/**
 * A line as it is shown: bold, citation marks that lead somewhere, and a quoted passage found in
 * our own text set in the reading face, so scripture reads as scripture even inside a sentence.
 */
private fun inline(
    text: String,
    citeColor: Color,
    onCite: (Int) -> Unit,
    known: Set<Int>,
    quoted: (String) -> Citation?,
): AnnotatedString = buildAnnotatedString {
    var at = 0
    for (m in QUOTED.findAll(text)) {
        marks(text.substring(at, m.range.first), citeColor, onCite, known)
        val source = quoted(m.value)
        if (source == null) {
            marks(m.value, citeColor, onCite, known)
        } else {
            withLink(
                LinkAnnotation.Clickable(tag = "cite:${source.n}", styles = TextLinkStyles(SpanStyle(fontFamily = ReadingFont))) { onCite(source.n) },
            ) { marks(m.value, citeColor, onCite, known) }
        }
        at = m.range.last + 1
    }
    marks(text.substring(at), citeColor, onCite, known)
}

/**
 * A web address written out in an answer (a page 蓮寶 found, a 法會's sign-up), up to where the words go on:
 * Chinese punctuation, a bracket or a space ends it, and a full stop or comma at its very end is the sentence's.
 */
internal val WEB_ADDRESS = Regex("""https?://[A-Za-z0-9\-._~:/?#\[\]@!$&'*+,;=%]+""")

/** [text] as plain words, with each web address in it opening the page. */
private fun AnnotatedString.Builder.words(text: String, linkColor: Color) {
    val plain = text.replace("**", "")
    var at = 0
    for (m in WEB_ADDRESS.findAll(plain)) {
        val address = m.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '\'')
        append(plain.substring(at, m.range.first))
        withLink(LinkAnnotation.Url(address, TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)))) { append(address) }
        at = m.range.first + address.length
    }
    append(plain.substring(at))
}

private fun AnnotatedString.Builder.marks(text: String, citeColor: Color, onCite: (Int) -> Unit, known: Set<Int>) {
    var at = 0
    for (m in AnswerFormat.inline.findAll(text)) {
        words(text.substring(at, m.range.first), citeColor)
        val bold = m.groups[1]
        if (bold != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(bold.value) }
        } else {
            m.groupValues[2].split(',', '，', '、').mapNotNull { it.trim().toIntOrNull() }
                // Nothing of that number was found: the mark is left out rather than tapped in vain.
                .filter { it in known }
                .forEach { n ->
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = "cite:$n",
                            styles = TextLinkStyles(
                                SpanStyle(color = citeColor, fontSize = 0.72.em, baselineShift = BaselineShift(0.35f), fontWeight = FontWeight.SemiBold),
                            ),
                        ) { onCite(n) },
                    ) { append("[$n]") }
                }
        }
        at = m.range.last + 1
    }
    words(text.substring(at), citeColor)
}
