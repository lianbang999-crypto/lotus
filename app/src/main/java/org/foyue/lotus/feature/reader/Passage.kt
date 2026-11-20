package org.foyue.lotus.feature.reader

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.foyue.lotus.corpus.Paragraph
import org.foyue.lotus.data.Record

/** Which text of a paragraph a selection lies in: the original or its vernacular. */
enum class Layer { Orig, Trans }

/** A place in an article: a character offset into one paragraph's text. */
data class Spot(val paragraph: Int, val offset: Int) : Comparable<Spot> {
    override fun compareTo(other: Spot) =
        if (paragraph != other.paragraph) paragraph.compareTo(other.paragraph) else offset.compareTo(other.offset)
}

/** A run of text in one layer, [from] inclusive to [to] exclusive. Always ordered. */
data class Span(val layer: Layer, val from: Spot, val to: Spot) {
    val isEmpty: Boolean get() = from >= to

    /** The part of this span inside paragraph [index] whose text is [length] long, or null. */
    fun within(index: Int, length: Int): IntRange? {
        if (index < from.paragraph || index > to.paragraph) return null
        val s = if (index == from.paragraph) from.offset else 0
        val e = if (index == to.paragraph) to.offset else length
        return if (e > s) s until e else null
    }

    companion object {
        fun of(layer: Layer, a: Spot, b: Spot) = if (a <= b) Span(layer, a, b) else Span(layer, b, a)
    }
}

/**
 * A span as five plain numbers, and back: all a turn of the phone can carry across, as what is
 * picked must be picked again on the page the system builds anew.
 */
fun intsOf(span: Span): IntArray =
    intArrayOf(span.layer.ordinal, span.from.paragraph, span.from.offset, span.to.paragraph, span.to.offset)

fun spanOf(v: IntArray): Span? {
    if (v.size != 5) return null
    val layer = Layer.entries.getOrNull(v[0]) ?: return null
    return Span(layer, Spot(v[1], v[2]), Spot(v[3], v[4]))
}

fun Paragraph.layerText(layer: Layer): String? = when (layer) {
    Layer.Orig -> orig
    Layer.Trans -> trans
}

/** The words of [span] in [paragraphs], one paragraph to a line. */
fun textOf(paragraphs: List<Paragraph>, span: Span): String =
    (span.from.paragraph..span.to.paragraph).mapNotNull { i ->
        val t = paragraphs.getOrNull(i)?.layerText(span.layer) ?: return@mapNotNull null
        span.within(i, t.length)?.let { r -> t.substring(r.first.coerceAtMost(t.length), (r.last + 1).coerceAtMost(t.length)) }
    }.joinToString("\n")

private const val SENTENCE_ENDS = "。！？；!?;\n"
private val CLOSERS = "」』”’）)】》〉"

/**
 * The sentence of [text] around [offset]: from just after the previous full stop
 * (or line break) to its own full stop and any closing quote after it. Chinese has
 * no spaces between words, so a sentence is the natural thing for one gesture to pick.
 */
fun sentenceAround(text: String, offset: Int): IntRange {
    if (text.isEmpty()) return IntRange.EMPTY
    val at = offset.coerceIn(0, text.length - 1)
    var s = at
    while (s > 0 && !(text[s - 1] in SENTENCE_ENDS || (text[s - 1] in CLOSERS && s >= 2 && text[s - 2] in SENTENCE_ENDS))) s--
    var e = at
    while (e < text.length && text[e] !in SENTENCE_ENDS) e++
    if (e < text.length && text[e] != '\n') e++
    while (e < text.length && text[e] in CLOSERS) e++
    while (s < e && text[s].isWhitespace()) s++
    while (e > s && text[e - 1].isWhitespace()) e--
    return if (e > s) s until e else at..at
}

/**
 * Maps offsets between a source text and its display conversion (繁簡). Conversion
 * is almost always one character for one; when a phrase changes length the mapping
 * goes through the converted prefixes instead.
 */
class ScriptOffsets(private val source: String, private val convert: (String) -> String) {
    private val display = convert(source)
    private val same = display.length == source.length

    fun toDisplay(sourceOffset: Int): Int =
        if (same) sourceOffset.coerceIn(0, display.length)
        else convert(source.substring(0, sourceOffset.coerceIn(0, source.length))).length

    fun toSource(displayOffset: Int): Int {
        if (same) return displayOffset.coerceIn(0, source.length)
        var lo = 0
        var hi = source.length
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (convert(source.substring(0, mid)).length < displayOffset) lo = mid + 1 else hi = mid
        }
        return lo
    }
}

/** Where a 劃線 or a note on part of a passage lies, kept in [Record.data]. Offsets are in the source text. */
@Serializable
data class PassageMark(
    val layer: Layer,
    @SerialName("fp") val fromParagraph: Int,
    @SerialName("fo") val fromOffset: Int,
    @SerialName("tp") val toParagraph: Int,
    @SerialName("to") val toOffset: Int,
) {
    val span: Span get() = Span(layer, Spot(fromParagraph, fromOffset), Spot(toParagraph, toOffset))

    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun of(span: Span) = PassageMark(span.layer, span.from.paragraph, span.from.offset, span.to.paragraph, span.to.offset)

        fun decode(data: String?): PassageMark? =
            data?.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

/** A reading note that marks part of a passage, with where it lies today. */
data class Marked(val record: Record, val span: Span)

/**
 * Where [note]'s marked words lie in [paragraphs] now. The words are checked against
 * the text: if the article was revised and they moved, they are looked for in the same
 * paragraph. If they are gone, or stand there more than once so that which was meant
 * cannot be told, nothing is drawn rather than a mark in the wrong place (the note
 * itself is kept).
 */
fun locate(note: Record, paragraphs: List<Paragraph>): Span? {
    val mark = PassageMark.decode(note.data) ?: return null
    val quote = note.refQuote ?: return null
    val span = mark.span
    if (!span.isEmpty && span.to.paragraph < paragraphs.size && textOf(paragraphs, span) == quote) return span
    if (quote.contains('\n')) return null
    val text = paragraphs.getOrNull(mark.fromParagraph)?.layerText(mark.layer) ?: return null
    val at = text.indexOf(quote).takeIf { it >= 0 && quote.isNotEmpty() } ?: return null
    if (text.indexOf(quote, at + 1) >= 0) return null
    return Span(mark.layer, Spot(mark.fromParagraph, at), Spot(mark.fromParagraph, at + quote.length))
}
