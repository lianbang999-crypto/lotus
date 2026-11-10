package org.foyue.lotus.ask

import kotlinx.serialization.Serializable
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
    val exact: Boolean = false,
    /** A web page 蓮寶 searched: opened in the browser, never set as scripture. */
    val url: String? = null,
)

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

class CitationResolver(private val corpus: CorpusStore) {
    suspend fun resolve(sources: List<RawSource>): List<Citation> = sources.map { s ->
        val articleId = corpus.articleIdForSource(s.sourceRef)
        val paragraph = articleId?.let { id -> TextLocator.locate(corpus.paragraphTexts(id), s.excerpt) }
        Citation(
            n = s.n,
            title = s.title,
            bookTitle = s.bookTitle,
            excerpt = s.excerpt.replace("（白话）", "\n").trim(),
            articleId = articleId,
            paragraph = paragraph,
            exact = paragraph != null,
        )
    }
}
