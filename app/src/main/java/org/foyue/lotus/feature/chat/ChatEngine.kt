package org.foyue.lotus.feature.chat

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.ask.AskClient
import org.foyue.lotus.ask.AskEvent
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.ask.AskRequest
import org.foyue.lotus.ask.Citation
import org.foyue.lotus.ask.CitationResolver
import org.foyue.lotus.ask.Quote
import org.foyue.lotus.ask.Turn
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.data.ChatDao
import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.ChatThread
import org.foyue.lotus.data.MessageStatus
import java.util.UUID

/**
 * Runs conversations in the app scope, so an answer keeps arriving (and is saved)
 * even if the user leaves the chat screen. The database is the record; [live]
 * carries the text of answers still streaming, so the UI can show every word
 * without a database write per token.
 */
class ChatEngine(
    private val dao: ChatDao,
    private val clients: (Agent) -> AskClient?,
    private val resolver: CitationResolver,
    private val scope: CoroutineScope,
    private val time: TimeSource,
    /** Told when an answer in a thread is done (not stopped or failed). */
    private val onDone: (threadId: String) -> Unit = {},
) {
    private val running = HashMap<String, Job>()
    private val _live = MutableStateFlow<Map<String, String>>(emptyMap())

    /** messageId → text so far, for answers in progress. */
    val live: StateFlow<Map<String, String>> = _live.asStateFlow()

    init {
        scope.launch { dao.settleInterrupted() }
    }

    private fun now() = time.now().toInstant().toEpochMilli()

    /** Creates a thread for [agent]; returns its id. The title is the first question. */
    suspend fun newThread(agent: Agent, firstQuestion: String): String {
        val id = UUID.randomUUID().toString()
        val at = now()
        dao.insertThread(ChatThread(id, agent.id, threadTitle(firstQuestion), at, at))
        return id
    }

    fun isRunning(threadId: String): Boolean = synchronized(running) { running[threadId]?.isActive == true }

    /** Sends [question] (optionally about [quote]) and streams the answer into the thread. */
    fun send(threadId: String, agent: Agent, question: String, quote: Quote?) {
        synchronized(running) {
            if (running[threadId]?.isActive == true) return
            running[threadId] = scope.launch { converse(threadId, agent, question, quote) }
        }
    }

    /** Asks the thread's last question again, under it, without saying it twice. */
    fun retry(threadId: String, agent: Agent) {
        synchronized(running) {
            if (running[threadId]?.isActive == true) return
            running[threadId] = scope.launch {
                val list = dao.messagesNow(threadId)
                val asked = list.indexOfLast { it.fromUser }
                if (asked < 0) return@launch
                val q = list[asked]
                converse(threadId, agent, q.text, q.quote?.let { runCatching { Json.decodeFromString<Quote>(it) }.getOrNull() }, before = list.subList(0, asked))
            }
        }
    }

    fun stop(threadId: String) {
        synchronized(running) { running[threadId] }?.cancel()
    }

    /** [before]: on a retry, the thread before the question already in it; the question is then not saved again. */
    private suspend fun converse(threadId: String, agent: Agent, question: String, quote: Quote?, before: List<ChatMessage>? = null) {
        val history = (before ?: dao.messagesNow(threadId))
            .filter { it.status == MessageStatus.Done && it.text.isNotBlank() }
            .map { Turn(it.fromUser, it.text) }

        val userAt = now()
        if (before == null) dao.save(
            ChatMessage(
                id = UUID.randomUUID().toString(),
                threadId = threadId,
                fromUser = true,
                text = question,
                quote = quote?.let { Json.encodeToString(it) },
                createdAt = userAt,
            ),
        )
        var answer = ChatMessage(
            id = UUID.randomUUID().toString(),
            threadId = threadId,
            fromUser = false,
            text = "",
            status = MessageStatus.Streaming,
            createdAt = userAt + 1,
        )
        dao.save(answer)
        dao.touch(threadId, userAt)

        val text = StringBuilder()
        var citations: List<Citation> = emptyList()
        var lastSaved = 0L
        try {
            val client = clients(agent) ?: throw AskFailure(AskFailure.Kind.Unavailable, "No service for ${agent.id}")
            client.ask(AskRequest(question, history, quote)).collect { e ->
                when (e) {
                    is AskEvent.Sources -> {
                        citations = resolver.resolve(e.sources)
                        answer = answer.copy(citations = Json.encodeToString(citations))
                        dao.save(answer)
                    }
                    is AskEvent.Delta -> {
                        text.append(e.text)
                        _live.update { it + (answer.id to text.toString()) }
                        // Persist now and then so a crash loses at most a moment of text.
                        if (now() - lastSaved > 2_000) {
                            lastSaved = now()
                            dao.save(answer.copy(text = text.toString()))
                        }
                    }
                    is AskEvent.Done -> answer = answer.copy(faithful = e.faithful)
                }
            }
            // Nothing came back at all: read as a failure, so the question is not left in silence.
            answer = if (text.isBlank()) {
                answer.copy(text = "", status = MessageStatus.Failed, error = AskFailure.Kind.Protocol.name)
            } else {
                answer.copy(text = text.toString(), status = MessageStatus.Done)
            }
        } catch (e: CancellationException) {
            answer = answer.copy(text = text.toString(), status = MessageStatus.Stopped)
            throw e
        } catch (e: AskFailure) {
            answer = answer.copy(
                text = text.toString(),
                status = MessageStatus.Failed,
                error = e.kind.name + (e.message?.let { ":$it" } ?: ""),
            )
        } catch (e: Exception) {
            answer = answer.copy(text = text.toString(), status = MessageStatus.Failed, error = AskFailure.Kind.Protocol.name)
        } finally {
            withContext(NonCancellable) {
                dao.save(answer)
                dao.touch(threadId, now())
            }
            _live.update { it - answer.id }
            synchronized(running) { running.remove(threadId) }
        }
        if (answer.status == MessageStatus.Done) onDone(threadId)
    }
}

/**
 * A conversation's name: its first question on one line. Words handed over from another app come in 「」, which
 * name nothing, so the side panel reads 明天下午三點… and not 「明天下午三點…」.
 */
internal fun threadTitle(first: String): String {
    val line = first.trim().let { if (it.startsWith('「') && it.indexOf('」') > 0) it.substring(1).replaceFirst("」", " ") else it }
    return line.replace(Regex("\\s+"), " ").trim().take(40)
}
