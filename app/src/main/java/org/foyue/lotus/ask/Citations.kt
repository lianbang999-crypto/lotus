package org.foyue.lotus.ask

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.foyue.lotus.corpus.CorpusStore

/**
 * A source cited by an answer, matched to the local corpus.
 *
 * [exact] is true only when the service's excerpt was found verbatim (ignoring
 * whitespace) in that paragraph of our text. Otherwise the citation opens the
 * article but makes no claim about where in it the passage is.
 */
@Serializable
data class Citation(
    val n: Int,
    val title: String,
    val bookTitle: String,
    val excerpt: String,
    val articleId: String? = null,
    val paragraph: Int? = null,
    /**
     * The id the answering service knows this article by, kept so that a source from a book that
     * was not on the phone can be found once the book is downloaded (`CorpusStore.articleIdForSource`).
     */
    val ref: String = "",
    val exact: Boolean = false,
    /** A web page 蓮寶 searched: opened in the browser, never set as scripture. */
    val url: String? = null,
    /**
     * The cited paragraph as the book on the phone has it, read when the answer is shown and never
     * stored: a quote is checked against the text itself, not against the service's short excerpt,
     * and the card shows the 原文 rather than a snippet with ellipses.
     */
    @Transient val passage: String? = null,
    /** That paragraph's 白話, where the article has one: a quote of it is still from this passage. */
    @Transient val passageTrans: String? = null,
) {
    /** Where this citation points, as one key: a paragraph of an article on the phone. */
    val at: String? get() = articleId?.let { id -> paragraph?.let { "$id#$it" } }

    /**
     * How this citation is looked up in the books on the phone: the paragraph it already names, or
     * the article the service knows. Null for a web page, which is not looked for in the books.
     */
    val key: String? get() = if (url != null) null else at ?: ref.takeIf { it.isNotBlank() }?.let { "ref:$it" } ?: articleId
}

/** Pure text matching, kept separate from storage so it can be tested on the JVM. */
object TextLocator {
    private const val PROBE = 14
    private val VERNACULAR_MARK = "（白话）"

    fun normalize(s: String): String = buildString(s.length) {
        for (ch in s) if (!ch.isWhitespace()) append(ch)
    }

    /**
     * Index of the paragraph containing [excerpt], or null. Several probes from
     * different parts of the excerpt are tried, so a heading or numbering the
     * service kept (and the local text dropped) at the start does not defeat the match.
     */
    fun locate(paragraphs: List<Pair<String, String?>>, excerpt: String): Int? {
        val normalized = paragraphs.map { (o, t) -> normalize(o) to normalize(t.orEmpty()) }
        val parts = excerpt.split(VERNACULAR_MARK).map(::normalize).filter { it.length >= 6 }
        for (part in parts) {
            for (probe in probes(part)) {
                val hit = normalized.indexOfFirst { (o, t) -> o.contains(probe) || t.contains(probe) }
                if (hit >= 0) return hit
            }
        }
        return null
    }

    private fun probes(s: String): List<String> {
        if (s.length <= PROBE) return listOf(s)
        val last = s.length - PROBE
        return listOf(0, s.length / 3, s.length * 2 / 3, last)
            .map { it.coerceAtMost(last) }
            .distinct()
            .map { s.substring(it, it + PROBE) }
    }
}

/** The 文言 of an excerpt that carries its 白話 after a mark; the whole of one that does not. */
internal fun original(excerpt: String): String {
    val orig = excerpt.substringBefore("（白话）").trim()
    return orig.ifEmpty { excerpt.replace("（白话）", "").trim() }
}

class CitationResolver(private val corpus: CorpusStore) {
    suspend fun resolve(sources: List<RawSource>): List<Citation> = sources.map { s ->
        val articleId = corpus.articleIdForSource(s.sourceRef)
        val paragraph = articleId?.let { id -> TextLocator.locate(corpus.paragraphTexts(id), s.excerpt) }
        Citation(
            n = s.n,
            title = s.title,
            bookTitle = s.bookTitle,
            ref = s.sourceRef,
            // 印光大師's 文鈔 answers in 文言 with a 白話 after it; the citation keeps the 文言,
            // which is what the article's own words are. The 白話 is read in the reader, 對照.
            excerpt = original(s.excerpt),
            articleId = articleId,
            paragraph = paragraph,
            exact = paragraph != null,
        )
    }
}
