package org.foyue.lotus.ask

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** A passage the reader asked about. [sourceRef] is the id the answering service knows it by. */
@Serializable
data class Quote(
    val articleId: String,
    val sourceRef: String,
    val paragraph: Int,
    val title: String,
    val text: String,
)

data class Turn(val fromUser: Boolean, val text: String)

data class AskRequest(
    val question: String,
    val history: List<Turn> = emptyList(),
    val quote: Quote? = null,
)

/** A source exactly as the service reported it, before it is matched to the local corpus. */
data class RawSource(
    val n: Int,
    val sourceRef: String,
    val title: String,
    val bookTitle: String,
    val excerpt: String,
)

sealed interface AskEvent {
    data class Sources(val sources: List<RawSource>) : AskEvent
    data class Delta(val text: String) : AskEvent

    /** [faithful] is the service's own citation self-check, when it reports one. */
    data class Done(val faithful: Boolean?) : AskEvent
}

/**
 * [code] is the service's own name for the refusal ("daily_quota", "busy", "too_many_rounds"), when it gave one:
 * the chat says those in the app's own words rather than showing the service's, which are written in 繁體 alone.
 */
class AskFailure(val kind: Kind, message: String? = null, cause: Throwable? = null, val code: String? = null) : Exception(message, cause) {
    /**
     * What is kept on a failed answer, read back by the chat: the kind, and after it the code when there is one,
     * else the service's words. A row kept by an older version holds those words here, and still reads.
     */
    fun kept(): String = kind.name + ((code ?: message)?.let { ":$it" } ?: "")

    enum class Kind {
        /** The service needs an access key and none is configured. */
        NeedsKey,

        /** The configured key was refused. */
        Unauthorized,
        RateLimited,
        Unavailable,
        Network,
        Protocol,
    }
}

fun interface AskClient {
    /** A cold stream: Sources (once), Delta…, Done. Cancelling collection cancels the request. */
    fun ask(request: AskRequest): Flow<AskEvent>
}
