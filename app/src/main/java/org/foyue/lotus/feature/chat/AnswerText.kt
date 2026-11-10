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
        val body = blocks(text).joinToString("\n") { b ->
            when (b) {
                is Block.Heading -> flat(b.text)
                is Block.Quote -> flat(b.text).let { if (it.startsWith("「") || it.startsWith("“")) it else "「$it」" }
                is Block.Item -> "${b.marker} ${flat(b.text)}"
                is Block.Para -> flat(b.text)
            }
        }
        val cited = inline.findAll(text).mapNotNull { it.groups[2]?.value }.flatMap(::numbers).toSet()
        val sources = citations.filter { it.n in cited }.distinctBy { it.n }.sortedBy { it.n }
        if (sources.isEmpty()) return body
        return body + "\n\n" + sources.joinToString("\n") { "[${it.n}] 《${it.bookTitle}》〈${it.title}〉" }
    }

    /** The answer as a picture holds it: its words, and apart, its sources and [from], who gave it. */
    fun pictured(text: String, citations: List<Citation>, from: String): Pair<String, String> {
        val all = plain(text, citations)
        val body = plain(text)
        val sources = all.removePrefix(body).trim()
        return body to listOf(sources, from).filter { it.isNotEmpty() }.joinToString("\n")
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
            c.exact && (letters(c.excerpt).contains(words) || letterings.any { letters(it(c.excerpt)).contains(words) })
        }
    }

    private fun letters(s: String) = buildString(s.length) { for (ch in s) if (Character.isLetterOrDigit(ch)) append(ch) }

    private fun flat(s: String): String = inline.replace(s) { m ->
        m.groups[1]?.value ?: numbers(m.groupValues[2]).joinToString("") { "[$it]" }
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
    Column(modifier, verticalArrangement = Arrangement.spacedBy(style.fontSize.value.dp * 0.6f)) {
        blocks.forEach { b ->
            when (b) {
                is Block.Heading -> Text(
                    inline(b.text, citeColor, onCite),
                    style = style.copy(fontWeight = FontWeight.SemiBold, fontSize = style.fontSize * 1.05f),
                    modifier = Modifier.padding(top = 6.dp),
                )
                is Block.Item -> Row {
                    Text(b.marker, style = style.copy(color = citeColor), modifier = Modifier.width(style.fontSize.value.dp * 1.6f))
                    Text(inline(b.text, citeColor, onCite), style = style)
                }
                is Block.Para -> Text(inline(b.text, citeColor, onCite), style = style)
                is Block.Quote -> {
                    val source = AnswerFormat.sourceOf(b.text, citations, letterings)
                    if (source == null) {
                        Text(inline(b.text, citeColor, onCite), style = style)
                    } else {
                        // Checked against our text: set as scripture, in the reading face, with where it is from.
                        Column(Modifier.drawLeftRule(Lotus.colors.inkFaint.copy(alpha = 0.4f), 2.dp).padding(start = 14.dp)) {
                            Text(inline(b.text, citeColor, onCite), style = style.copy(fontFamily = ReadingFont))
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

private fun inline(text: String, citeColor: Color, onCite: (Int) -> Unit): AnnotatedString = buildAnnotatedString {
    var at = 0
    for (m in AnswerFormat.inline.findAll(text)) {
        append(text.substring(at, m.range.first).replace("**", ""))
        val bold = m.groups[1]
        if (bold != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(bold.value) }
        } else {
            m.groupValues[2].split(',', '，', '、').mapNotNull { it.trim().toIntOrNull() }.forEach { n ->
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
    append(text.substring(at).replace("**", ""))
}
