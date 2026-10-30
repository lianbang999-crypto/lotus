package org.foyue.lotus.assistant

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.data.ChatDao
import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.MessageStatus
import org.foyue.lotus.data.Record
import java.util.UUID

/**
 * Runs conversations with 蓮寶 in the app scope: the model answers, may call
 * tools, and sees their outcomes, for a few rounds. Reading tools run at once.
 * A tool that would change the user's records stops the loop with a pending
 * card; nothing is written until [respond] brings the user's answer, and only
 * then does the conversation go on.
 *
 * Every step is saved as it happens, so leaving the screen, or the process
 * dying, loses at most the words still streaming.
 */
class AssistantEngine(
    private val dao: ChatDao,
    private val model: ChatModel,
    private val tools: AssistantTools,
    private val systemPrompt: suspend () -> String,
    private val scope: CoroutineScope,
    private val time: TimeSource,
) {
    private val running = HashMap<String, Job>()
    private val _live = MutableStateFlow<Map<String, String>>(emptyMap())
    private val _busy = MutableStateFlow<Set<String>>(emptySet())
    private var lastAt = 0L

    /** messageId → text so far, for answers in progress. */
    val live: StateFlow<Map<String, String>> = _live.asStateFlow()

    /** Ids of tool calls being carried out right now. */
    val busy: StateFlow<Set<String>> = _busy.asStateFlow()

    fun isRunning(threadId: String): Boolean = synchronized(running) { running[threadId]?.isActive == true }

    fun send(threadId: String, text: String) = launch(threadId) {
        // A new message answers any card left open: those changes are not made.
        settleOpenCalls(threadId, declineReason = "用戶沒有確認，改說了別的")
        dao.save(ChatMessage(UUID.randomUUID().toString(), threadId, fromUser = true, text = text, createdAt = next()))
        dao.touch(threadId, now())
        converse(threadId)
    }

    /** Tries again after a failed or stopped answer, without a new message. */
    fun resume(threadId: String) = launch(threadId) { converse(threadId) }

    /** The user's answer to a pending card. */
    fun respond(threadId: String, callId: String, accept: Boolean) = launch(threadId) {
        val history = dao.messagesNow(threadId)
        if (history.any { it.toolCallId == callId }) return@launch
        val call = history.flatMap { it.calls() }.firstOrNull { it.call.id == callId }?.call ?: return@launch
        val outcome = if (accept) carryOut(call) else Outcome.declined("用戶選擇不要")
        saveOutcome(threadId, callId, outcome)
        // Go on once every card of that answer is settled.
        if (openCalls(dao.messagesNow(threadId)).isEmpty()) converse(threadId)
    }

    /**
     * The user's yes to every card still open, given where all of them are shown.
     * Each change is carried out on its own, in order; the answer goes on once.
     */
    fun acceptAll(threadId: String) = launch(threadId) {
        openCalls(dao.messagesNow(threadId)).forEach { s -> saveOutcome(threadId, s.call.id, carryOut(s.call)) }
        if (openCalls(dao.messagesNow(threadId)).isEmpty()) converse(threadId)
    }

    /**
     * The user adjusted a card in the editor and saved [saved] there. That answers
     * the card; the model hears what was actually written.
     */
    fun resolveEdited(threadId: String, callId: String, saved: Record, tags: List<String>) = launch(threadId) {
        val history = dao.messagesNow(threadId)
        if (history.any { it.toolCallId == callId }) return@launch
        // The card shows what the editor wrote, not what was first proposed.
        history.firstOrNull { m -> m.calls().any { it.call.id == callId } }?.let { m ->
            val calls = m.calls().map { s -> if (s.call.id == callId) s.copy(preview = s.preview?.savedAs(saved, tags)) else s }
            dao.save(m.copy(toolCalls = json.encodeToString(CALLS, calls)))
        }
        val outcome = Outcome.done(
            "id" to saved.id,
            "date" to saved.date,
            "title" to saved.title,
            "time" to (saved.time?.let { "%02d:%02d".format(it / 60, it % 60) } ?: ""),
            "remind_before_minutes" to (saved.remindBefore?.toString() ?: ""),
            "repeat" to saved.repeat.name.lowercase(),
            "note" to "用戶在編輯頁修改後才保存，請以這些內容為準",
        )
        saveOutcome(threadId, callId, outcome)
        if (openCalls(dao.messagesNow(threadId)).isEmpty()) converse(threadId)
    }

    fun stop(threadId: String) {
        synchronized(running) { running[threadId] }?.cancel()
    }

    private fun launch(threadId: String, block: suspend () -> Unit) {
        synchronized(running) {
            if (running[threadId]?.isActive == true) return
            running[threadId] = scope.launch {
                try {
                    block()
                } finally {
                    synchronized(running) { running.remove(threadId) }
                }
            }
        }
    }

    private suspend fun converse(threadId: String) {
        repeat(MAX_ROUNDS) {
            val history = dao.messagesNow(threadId)
            if (openCalls(history).isNotEmpty()) return
            var answer = ChatMessage(
                id = UUID.randomUUID().toString(),
                threadId = threadId,
                fromUser = false,
                text = "",
                status = MessageStatus.Streaming,
                createdAt = next(),
            )
            dao.save(answer)
            val text = StringBuilder()
            var turn: LlmMessage.Assistant? = null
            try {
                model.chat(listOf(LlmMessage.System(systemPrompt())) + history.toLlm(), tools.specs).collect { e ->
                    when (e) {
                        is LlmEvent.Text -> {
                            text.append(e.delta)
                            _live.update { it + (answer.id to text.toString()) }
                        }
                        is LlmEvent.Done -> turn = e.message
                    }
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) { dao.save(answer.copy(text = text.toString(), status = MessageStatus.Stopped)) }
                _live.update { it - answer.id }
                throw e
            } catch (e: AskFailure) {
                dao.save(answer.copy(text = text.toString(), status = MessageStatus.Failed, error = e.kind.name + (e.message?.let { ":$it" } ?: "")))
                _live.update { it - answer.id }
                return
            } catch (e: Exception) {
                Log.e(TAG, "Model call failed", e)
                dao.save(answer.copy(text = text.toString(), status = MessageStatus.Failed, error = AskFailure.Kind.Protocol.name))
                _live.update { it - answer.id }
                return
            }

            val calls = turn?.calls.orEmpty()
            // A changing call is checked now; one that cannot be done goes straight back to the model.
            val problems = HashMap<String, String>()
            val offered = HashSet<String>()
            val stored = calls.map { c ->
                val held = restraint(c.name, history, offered)
                if (held != null) {
                    problems[c.id] = held
                    StoredCall(c)
                } else if (!tools.needsConfirmation(c.name)) StoredCall(c)
                else try {
                    StoredCall(c, tools.propose(c))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ToolArgumentException) {
                    problems[c.id] = e.message.orEmpty()
                    StoredCall(c)
                } catch (e: Exception) {
                    Log.e(TAG, "Could not check ${c.name}", e)
                    problems[c.id] = "無法確認這個操作"
                    StoredCall(c)
                }
            }
            answer = answer.copy(
                text = turn?.text ?: text.toString(),
                status = MessageStatus.Done,
                toolCalls = if (stored.isEmpty()) null else json.encodeToString(CALLS, stored),
            )
            dao.save(answer)
            dao.touch(threadId, now())
            _live.update { it - answer.id }
            if (calls.isEmpty()) return

            var waiting = false
            for (s in stored) {
                when {
                    s.call.id in problems && !tools.needsConfirmation(s.call.name) ->
                        saveOutcome(threadId, s.call.id, Outcome.error(problems.getValue(s.call.id)))
                    !tools.needsConfirmation(s.call.name) -> {
                        val outcome = carryOut(s.call)
                        saveOutcome(threadId, s.call.id, outcome)
                        // Choices on screen: the user's tap is the next message. Unusable ones go back to the model.
                        if (tools.endsTurn(s.call.name) && Outcome.statusOf(outcome) == Outcome.DONE) waiting = true
                    }
                    s.preview == null -> saveOutcome(threadId, s.call.id, Outcome.error(problems[s.call.id] ?: "無法確認這個操作"))
                    else -> Unit // waits for the user's card
                }
            }
            if (waiting) return
        }
    }

    /**
     * Why an unasked-for offer named [name] is held back, or null: one per answer ([offered]
     * collects them), and none after the user declined one, unless their newest words ask for it.
     */
    private fun restraint(name: String, history: List<ChatMessage>, offered: MutableSet<String>): String? {
        if (!tools.restrained(name)) return null
        if (!offered.add(name)) return "一次只提議一件，先等用戶回覆這一件"
        val declined = history.flatMap { it.calls() }.filter { it.call.name == name }.map { it.call.id }.toSet()
        val saidNo = history.any { it.toolCallId in declined && Outcome.statusOf(it.text) == Outcome.DECLINED }
        val asked = history.lastOrNull { it.fromUser }?.let { tools.asksFor(name, it.text) } == true
        return if (saidNo && !asked) "用戶在這段對話裡婉拒過，不要再提議；用戶自己要求時才可以" else null
    }

    private suspend fun carryOut(call: ToolCall): String {
        _busy.update { it + call.id }
        return try {
            tools.execute(call)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Tool ${call.name} failed", e)
            Outcome.error("執行失敗")
        } finally {
            _busy.update { it - call.id }
        }
    }

    private suspend fun saveOutcome(threadId: String, callId: String, outcome: String) {
        withContext(NonCancellable) {
            dao.save(
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    threadId = threadId,
                    fromUser = false,
                    text = outcome,
                    createdAt = next(),
                    toolCallId = callId,
                ),
            )
        }
    }

    /** Cards still waiting, and any reading call cut off before it finished. */
    private suspend fun settleOpenCalls(threadId: String, declineReason: String) {
        val history = dao.messagesNow(threadId)
        val answered = history.mapNotNullTo(HashSet()) { it.toolCallId }
        history.flatMap { it.calls() }.filter { it.call.id !in answered }.forEach { s ->
            val outcome = if (tools.needsConfirmation(s.call.name)) Outcome.declined(declineReason) else Outcome.error("被中斷")
            saveOutcome(threadId, s.call.id, outcome)
        }
    }

    private fun openCalls(history: List<ChatMessage>): List<StoredCall> {
        val answered = history.mapNotNullTo(HashSet()) { it.toolCallId }
        return history.flatMap { it.calls() }.filter { it.call.id !in answered }
    }

    private fun now() = time.now().toInstant().toEpochMilli()

    /** Strictly increasing timestamps, so the saved order is the order things happened. */
    private fun next(): Long = synchronized(this) {
        lastAt = maxOf(now(), lastAt + 1)
        lastAt
    }

    companion object {
        private const val TAG = "AssistantEngine"

        /** Model turns per user message; enough to look something up, then act, then answer. */
        const val MAX_ROUNDS = 6

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
        private val CALLS = ListSerializer(StoredCall.serializer())

        fun ChatMessage.calls(): List<StoredCall> =
            toolCalls?.let { runCatching { json.decodeFromString(CALLS, it) }.getOrNull() }.orEmpty()

        /** The saved conversation as the model sees it. Failed or empty answers are left out. */
        fun List<ChatMessage>.toLlm(): List<LlmMessage> = mapNotNull { m ->
            when {
                m.fromUser -> LlmMessage.User(m.text)
                m.toolCallId != null -> LlmMessage.Tool(m.toolCallId, m.text)
                m.calls().isNotEmpty() -> LlmMessage.Assistant(m.text, m.calls().map { it.call })
                m.status == MessageStatus.Failed || m.text.isBlank() -> null
                else -> LlmMessage.Assistant(m.text)
            }
        }
    }
}
