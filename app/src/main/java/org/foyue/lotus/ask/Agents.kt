package org.foyue.lotus.ask

import androidx.annotation.StringRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import org.foyue.lotus.R

/**
 * Who answers in a chat, by the id stored in its thread. [Lotus] is the life and
 * practice assistant, which can act on the journal and consult the others; every
 * other agent answers only from its own texts. What each one is lives in [AgentRegistry].
 */
@JvmInline
value class Agent(val id: String) {
    companion object {
        // The id stays "baolian": it is stored in every existing chat thread.
        val Lotus = Agent("baolian")
        val Wenchao = Agent("wenchao")
        val Daan = Agent("daan")
    }
}

/** Words an agent shows: a string resource for the agents the app ships with, plain text for one from the service. */
sealed interface Label {
    data class Res(@StringRes val id: Int) : Label
    data class Plain(val text: String) : Label
}

/** How the app reaches a scripture agent's service; each kind has its own client in `ask/`. */
enum class ServiceKind(val id: String) {
    /** `/api/ai` as on wenchao.foyue.org; needs the 文鈔 key. */
    Wenchao("wenchao"),

    /** `/api/ask` (問法) as on foyue.org; open. */
    Foyue("foyue"),
}

/** One agent: what it is called, which texts it answers from, and where it is served. */
data class AgentInfo(
    val agent: Agent,
    val name: Label,
    val hint: Label,
    /** What the chat says while it is looking. */
    val thinking: Label,
    /** How 蓮寶's instructions name its texts, e.g. 《印光大師文鈔》. */
    val source: String,
    /** The corpus collections it answers about; a passage in one of them is asked of this agent. */
    val collections: Set<String>,
    /** Null for 蓮寶, which runs on the model rather than on a scripture service. */
    val service: ServiceKind?,
    val baseUrl: String = "",
)

/**
 * A scripture agent listed by the project's service, beside the book packs in
 * `index.json`, so a new one needs no new app. Only services of a kind the app
 * has a client for, at an https address, are taken.
 */
@Serializable
data class RemoteAgent(
    val id: String,
    val name: String,
    val hint: String = "",
    val thinking: String = "",
    val source: String,
    val collections: List<String> = emptyList(),
    val service: String,
    val url: String,
) {
    fun info(): AgentInfo? {
        val kind = ServiceKind.entries.firstOrNull { it.id == service } ?: return null
        if (!url.startsWith("https://") || id.isBlank() || name.isBlank()) return null
        return AgentInfo(
            agent = Agent(id),
            name = Label.Plain(name),
            hint = Label.Plain(hint),
            thinking = if (thinking.isBlank()) Label.Res(R.string.chat_thinking) else Label.Plain(thinking),
            source = source,
            collections = collections.toSet(),
            service = kind,
            baseUrl = url.trimEnd('/'),
        )
    }
}

/**
 * Every agent the app knows: the ones it ships with, then those the service
 * lists. A listed agent never replaces a shipped one. Adding an agent is one
 * entry here or one in the service's `index.json`; 蓮寶's instructions, its
 * `ask_scripture` tool, the reader's 「問這一段」 and the agent menu all follow.
 */
class AgentRegistry(private val shipped: List<AgentInfo> = SHIPPED) {
    private val _all = MutableStateFlow(shipped)

    val all: StateFlow<List<AgentInfo>> = _all.asStateFlow()

    /** The agents that answer from texts: everyone but 蓮寶. */
    val scripture: List<AgentInfo> get() = _all.value.filter { it.service != null }

    fun listed(remote: List<RemoteAgent>) {
        val ids = shipped.mapTo(HashSet()) { it.agent }
        _all.value = shipped + remote.mapNotNull { it.info() }.filter { ids.add(it.agent) }
    }

    /** What [agent] is; one no longer listed keeps its id as its name, and has no service. */
    fun of(agent: Agent): AgentInfo = _all.value.firstOrNull { it.agent == agent }
        ?: AgentInfo(agent, Label.Plain(agent.id), Label.Plain(""), Label.Res(R.string.chat_thinking), agent.id, emptySet(), null)

    /** Who to ask about a passage in [collection]; null when no agent answers about it. */
    fun forCollection(collection: String): AgentInfo? = scripture.firstOrNull { collection in it.collections }

    companion object {
        val SHIPPED = listOf(
            AgentInfo(
                Agent.Lotus,
                Label.Res(R.string.agent_lotus),
                Label.Res(R.string.agent_lotus_hint),
                Label.Res(R.string.chat_thinking_lotus),
                source = "蓮寶",
                collections = emptySet(),
                service = null,
            ),
            AgentInfo(
                Agent.Wenchao,
                Label.Res(R.string.agent_wenchao),
                Label.Res(R.string.agent_wenchao_hint),
                Label.Res(R.string.chat_thinking_wenchao),
                source = "《印光大師文鈔》",
                collections = setOf("wenchao"),
                service = ServiceKind.Wenchao,
                baseUrl = "https://wenchao.foyue.org",
            ),
            AgentInfo(
                Agent.Daan,
                Label.Res(R.string.agent_daan),
                Label.Res(R.string.agent_daan_hint),
                Label.Res(R.string.chat_thinking_daan),
                source = "大安法師文庫",
                // foyue.org also answers about the five Pure Land sutras.
                collections = setOf("daan", "jing"),
                service = ServiceKind.Foyue,
                baseUrl = "https://foyue.org",
            ),
        )
    }
}
