package org.foyue.lotus.assistant

/** One page a web search found: what the search service says of it, not checked. */
data class WebResult(val title: String, val url: String, val snippet: String, val site: String, val date: String?)

/** The words of one public page, as the service read them; [cut] when there was more. */
data class WebPage(val url: String, val title: String, val text: String, val cut: Boolean)

/**
 * The web, for 蓮寶: a search and the reading of one page, both done by the project's
 * service, so the phone sends only the words searched for or the address to read.
 * Failures are thrown as [org.foyue.lotus.ask.AskFailure] with the service's own words.
 */
interface Web {
    suspend fun search(query: String, freshness: String?): List<WebResult>

    suspend fun read(url: String): WebPage
}
