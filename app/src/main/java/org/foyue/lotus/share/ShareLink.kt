package org.foyue.lotus.share

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * What a poster's QR code and a shared link lead to: the same thing on the site (lotus.foyue.org/s, readable by anyone,
 * with a way to open it in 蓮寶 or to download it), and, scanned on a phone that has 蓮寶, the same thing in the app.
 * A link names only what was shared: no one's id, no code of who shared it, nothing counted against anyone.
 */
sealed interface Shared {
    /** An article of the books, at [paragraph] when one was chosen. */
    data class Passage(val articleId: String, val paragraph: Int? = null) : Shared

    data class Book(val bookId: String) : Shared

    /** A series of 聽, at its [recording] when one was on. */
    data class Series(val seriesId: String, val recording: Int? = null) : Shared

    /** 蓮寶 itself: the site's home, where it is downloaded. */
    data object App : Shared
}

object ShareLinks {
    const val SITE = "https://lotus.foyue.org"
    private const val HOST = "lotus.foyue.org"

    /** The word the site's download carries for a visit that came from a poster (docs/INSIGHT.md 下載渠道). */
    const val FROM = "poster"

    fun of(s: Shared): String = when (s) {
        is Shared.Passage -> "$SITE/s?a=${enc(s.articleId)}" + (s.paragraph?.let { "&p=$it" } ?: "")
        is Shared.Book -> "$SITE/s?b=${enc(s.bookId)}"
        is Shared.Series -> "$SITE/s?l=${enc(s.seriesId)}" + (s.recording?.let { "&r=$it" } ?: "")
        Shared.App -> "$SITE/?from=$FROM"
    }

    /**
     * What [link] leads to, or null for anything else: https://lotus.foyue.org/s?… as the poster carries it, or
     * lotus://s?… as the site's 在蓮寶裡打開 hands it over. An id is taken only as the corpus and the catalog write
     * them, so a link can name nothing but a place to open.
     */
    fun parse(link: String?): Shared? {
        val uri = runCatching { URI(link?.trim() ?: return null) }.getOrNull() ?: return null
        val ours = when (uri.scheme?.lowercase()) {
            "https", "http" -> uri.host?.lowercase() == HOST && uri.path?.trimEnd('/') in setOf("/s", "/s.html")
            "lotus" -> uri.host?.lowercase() == "s"
            else -> false
        }
        if (!ours) return null
        val q = query(uri.rawQuery)
        fun id(key: String) = q[key]?.takeIf { ID.matches(it) }
        fun number(key: String) = q[key]?.toIntOrNull()?.takeIf { it in 0..MAX_INDEX }
        id("a")?.let { return Shared.Passage(it, number("p")) }
        id("b")?.let { return Shared.Book(it) }
        id("l")?.let { return Shared.Series(it, number("r")) }
        return null
    }

    private fun query(raw: String?): Map<String, String> = raw.orEmpty().split('&').mapNotNull { part ->
        val eq = part.indexOf('=')
        if (eq <= 0) null else part.substring(0, eq) to runCatching { URLDecoder.decode(part.substring(eq + 1), "UTF-8") }.getOrDefault("")
    }.toMap()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** The corpus's and the catalog's ids: letters, digits and a few marks. */
    private val ID = Regex("[A-Za-z0-9._-]{1,80}")
    private const val MAX_INDEX = 100_000
}
