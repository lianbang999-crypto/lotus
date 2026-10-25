package org.foyue.lotus.ask

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/**
 * Who answers in a chat. [Lotus] is the life and practice assistant, which can
 * act on the journal and consult the other two; those are the corpus-grounded
 * question-answering services, each answering only from its own texts.
 */
enum class Agent(val id: String) {
    // The id stays "baolian": it is stored in every existing chat thread.
    Lotus("baolian"),

    /** 印光大師文鈔, served by wenchao.foyue.org. */
    Wenchao("wenchao"),

    /** 大安法師講記與問答 (and the five Pure Land sutras), served by foyue.org. */
    Daan("daan");

    companion object {
        fun of(id: String): Agent = entries.firstOrNull { it.id == id } ?: Wenchao

        /** Which agent can answer about an article, by the collection it belongs to. */
        fun forCollection(collectionId: String): Agent = if (collectionId == "wenchao") Wenchao else Daan
    }
}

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

class AskFailure(val kind: Kind, message: String? = null, cause: Throwable? = null) : Exception(message, cause) {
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
