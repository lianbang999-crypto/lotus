package org.foyue.lotus.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.foyue.lotus.AppContainer
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.ask.Citation
import org.foyue.lotus.ask.Quote
import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.MessageStatus

/** A message as the chat screen shows it. */
data class MessageUi(
    val id: String,
    val fromUser: Boolean,
    val text: String,
    val quote: Quote?,
    val citations: List<Citation>,
    val status: MessageStatus,
    val failure: AskFailure.Kind?,
    val failureText: String?,
    val faithful: Boolean?,
)

private val json = Json { ignoreUnknownKeys = true }

private fun ChatMessage.toUi(live: String?): MessageUi {
    val (kind, words) = error?.split(':', limit = 2).let { parts ->
        val k = parts?.getOrNull(0)?.let { runCatching { AskFailure.Kind.valueOf(it) }.getOrNull() }
        k to parts?.getOrNull(1)
    }
    return MessageUi(
        id = id,
        fromUser = fromUser,
        text = live ?: text,
        quote = quote?.let { runCatching { json.decodeFromString<Quote>(it) }.getOrNull() },
        citations = citations?.let { runCatching { json.decodeFromString<List<Citation>>(it) }.getOrNull() }.orEmpty(),
        status = status,
        failure = kind,
        failureText = words,
        faithful = faithful,
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val c: AppContainer,
    threadId: String?,
    agent: Agent,
    quote: Quote?,
) : ViewModel() {
    private val _thread = MutableStateFlow(threadId)
    val thread: StateFlow<String?> = _thread.asStateFlow()

    private val _agent = MutableStateFlow(agent)
    val agent: StateFlow<Agent> = _agent.asStateFlow()

    /** The passage the next question is about; consumed by the first send. */
    private val _quote = MutableStateFlow(quote)
    val quote: StateFlow<Quote?> = _quote.asStateFlow()

    val messages: StateFlow<List<MessageUi>> = _thread
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else c.database.chat().messages(id) }
        .combine(c.chat.live) { list, live -> list.map { it.toUi(live[it.id]) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        // An existing thread keeps the agent it was started with.
        if (threadId != null) {
            viewModelScope.launch {
                c.database.chat().thread(threadId).collect { t -> t?.let { _agent.value = Agent.of(it.agent) } }
            }
        }
    }

    fun chooseAgent(a: Agent) {
        if (_thread.value == null) _agent.value = a
    }

    fun clearQuote() {
        _quote.value = null
    }

    fun send(text: String, defaultQuestion: String) {
        val q = _quote.value
        val question = text.trim().ifEmpty { if (q != null) defaultQuestion else return }
        viewModelScope.launch {
            val id = _thread.value ?: c.chat.newThread(_agent.value, q?.let { "《${it.title}》" + question } ?: question)
                .also { _thread.value = it }
            _quote.value = null
            c.chat.send(id, _agent.value, question, q)
        }
    }

    /** Asks the failed or stopped answer's question again. */
    fun retry(answerId: String) {
        val list = messages.value
        val i = list.indexOfFirst { it.id == answerId }
        val asked = list.subList(0, i.coerceAtLeast(0)).lastOrNull { it.fromUser } ?: return
        val id = _thread.value ?: return
        c.chat.send(id, _agent.value, asked.text, asked.quote)
    }

    fun stop() {
        _thread.value?.let(c.chat::stop)
    }
}
