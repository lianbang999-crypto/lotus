package org.foyue.lotus.assistant

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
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
    /** 蓮寶's instructions for a question saying [latest], so what it keeps in mind can follow the question. */
    /** What is true now, from which 蓮寶's instructions are put together (docs/PROMPTS.md). */
    private val systemPrompt: suspend (latest: String) -> PromptBrief,
    private val scope: CoroutineScope,
    private val time: TimeSource,
    /** Told when 蓮寶 finished an answer in a thread, for work that follows it (keeping 關於我). */
    private val onAnswered: (threadId: String) -> Unit = {},
    /** A small model for greetings and thanks ([AssistantTools.smallTalk]), free through the service; null for none. */
    private val small: ChatModel? = null,
    /** The files the user attached to their messages; null where there are none (tests). */
    private val attachments: AttachmentSource? = null,
    /** Told when a run in a thread has ended (not stopped), with how many cards wait for a yes. */
    private val onSettled: (threadId: String, waiting: Int) -> Unit = { _, _ -> },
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

    /** [staged]: what the user attached, kept under the message once it is saved. */
    fun send(threadId: String, text: String, staged: List<Attachment> = emptyList()) = launch(threadId) {
        // A new message answers any card left open: those changes are not made.
        settleOpenCalls(threadId, declineReason = "用戶沒有確認，改說了別的")
        val id = UUID.randomUUID().toString()
        attachments?.keep(id, staged)
        dao.save(ChatMessage(id, threadId, fromUser = true, text = text, createdAt = next()))
        dao.touch(threadId, now())
        // Something attached is for the model to look at, never a sentence carded on the phone.
        if (staged.isNotEmpty() || !onPhone(threadId, text)) converse(threadId)
    }

    /**
     * A plain sentence ("明天三點看醫生") made into its card on the phone, with no model:
     * nothing sent, no credit used. False when it is not that plain, or the card cannot be made.
     */
    private suspend fun onPhone(threadId: String, text: String): Boolean {
        val call = tools.onPhone(text) ?: return false
        if (!tools.needsConfirmation(call.name)) return doneOnPhone(threadId, call)
        val preview = try {
            tools.propose(call)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return false
        }
        val stored = listOf(StoredCall(call, preview, onPhone = true))
        dao.save(
            ChatMessage(
                id = UUID.randomUUID().toString(),
                threadId = threadId,
                fromUser = false,
                text = "",
                createdAt = next(),
                toolCalls = json.encodeToString(CALLS, stored),
            ),
        )
        return true
    }

    /**
     * After the last open card is answered: a card made on the phone gets its few words
     * here; any other goes back to the model.
     */
    private suspend fun goOn(threadId: String) {
        val history = dao.messagesNow(threadId)
        if (openCalls(history).isNotEmpty()) return
        val last = history.lastOrNull { !it.fromUser && it.toolCallId == null }
        val calls = last?.calls().orEmpty()
        if (calls.isEmpty() || !calls.all { it.onPhone }) return converse(threadId)
        val accepted = calls.any { s -> history.any { it.toolCallId == s.call.id && Outcome.statusOf(it.text) == Outcome.DONE } }
        dao.save(
            ChatMessage(
                id = UUID.randomUUID().toString(),
                threadId = threadId,
                fromUser = false,
                text = if (accepted) KEPT else NOT_KEPT,
                createdAt = next(),
            ),
        )
        dao.touch(threadId, now())
    }

    /**
     * A plain sentence whose call needs no yes ("暫停" for 聽): done at once, its quiet line and a word after it,
     * all on the phone, as an answer the model gave would be kept.
     */
    private suspend fun doneOnPhone(threadId: String, call: ToolCall): Boolean {
        dao.save(
            ChatMessage(
                id = UUID.randomUUID().toString(),
                threadId = threadId,
                fromUser = false,
                text = "",
                createdAt = next(),
                toolCalls = json.encodeToString(CALLS, listOf(StoredCall(call, onPhone = true))),
            ),
        )
        val outcome = carryOut(threadId, call)
        saveOutcome(threadId, call.id, outcome)
        tools.saidOnPhone(call, outcome)?.let { said ->
            dao.save(ChatMessage(id = UUID.randomUUID().toString(), threadId = threadId, fromUser = false, text = said, createdAt = next()))
        }
        dao.touch(threadId, now())
        return true
    }

    /** Tries again after a failed or stopped answer, without a new message. */
    /**
     * Asks again after a failed or stopped answer. A plain sentence that never reached a card is
     * carded on the phone first, so a dropped network does not stand between the user and it.
     */
    fun resume(threadId: String) = launch(threadId) {
        val history = dao.messagesNow(threadId)
        val asked = history.lastOrNull { it.fromUser }
        val untouched = asked != null && history.dropWhile { it.id != asked.id }.drop(1).none { it.toolCalls != null || it.toolCallId != null }
        val bare = asked != null && attachments?.of(asked.id).orEmpty().isEmpty()
        if (!(untouched && bare && onPhone(threadId, asked.text))) converse(threadId)
    }

    /** The user's answer to a pending card. */
    fun respond(threadId: String, callId: String, accept: Boolean) = launch(threadId, queue = true) {
        val history = dao.messagesNow(threadId)
        if (history.any { it.toolCallId == callId }) return@launch
        val call = history.flatMap { it.calls() }.firstOrNull { it.call.id == callId }?.call ?: return@launch
        val outcome = if (accept) Outcome.confirmed(carryOut(threadId, call)) else Outcome.declined("用戶選擇不要")
        saveOutcome(threadId, callId, outcome)
        // Go on once every card of that answer is settled.
        goOn(threadId)
    }

    /**
     * The user's yes to every card still open, given where all of them are shown.
     * Each change is carried out on its own, in order; the answer goes on once.
     */
    fun acceptAll(threadId: String) = launch(threadId, queue = true) {
        openCalls(dao.messagesNow(threadId)).forEach { s -> saveOutcome(threadId, s.call.id, Outcome.confirmed(carryOut(threadId, s.call))) }
        goOn(threadId)
    }

    /**
     * The user adjusted a card in the editor and saved [saved] there. That answers
     * the card; the model hears what was actually written.
     */
    fun resolveEdited(threadId: String, callId: String, saved: Record, tags: List<String>) = launch(threadId, queue = true) {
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
            "note" to "用戶在編輯頁修改後才保存，請以這些內容為準；已經寫好，不要再請用戶確認",
        )
        saveOutcome(threadId, callId, outcome)
        goOn(threadId)
    }

    fun stop(threadId: String) {
        synchronized(running) { running[threadId] }?.cancel()
    }

    /**
     * Runs [block] for the thread, one at a time. A new message while one runs is
     * ignored (the screen offers stop instead); an answer to a card waits its turn,
     * so a quick second tap is not lost. Stopping cancels the waiting one and the
     * one it waits for.
     */
    private fun launch(threadId: String, queue: Boolean = false, block: suspend () -> Unit) {
        synchronized(running) {
            val before = running[threadId]?.takeIf { it.isActive }
            if (before != null && !queue) return
            val job = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    before?.join()
                    block()
                    onSettled(threadId, openCalls(dao.messagesNow(threadId)).size)
                } catch (e: CancellationException) {
                    before?.cancel()
                    throw e
                } finally {
                    synchronized(running) { if (running[threadId] === coroutineContext[Job]) running.remove(threadId) }
                }
            }
            running[threadId] = job
            job.start()
        }
    }

    private suspend fun converse(threadId: String) {
        while (true) {
            val history = dao.messagesNow(threadId)
            if (openCalls(history).isNotEmpty()) return
            // The rounds of this question so far, cards and retries included: the service allows a few per question.
            val asked = history.indexOfLast { it.fromUser }
            val used = history.drop(asked + 1).count { !it.fromUser && it.toolCallId == null }
            // The last round has no tools, so it ends in words; one past it is a retry that the service may refuse.
            val closing = used >= MAX_ROUNDS - 1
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
            var reply: LlmMessage.Assistant? = null
            // Greetings and thanks: the small model, if it answers in words; otherwise on as usual.
            if (used == 0 && tryClosingSmallTalk(threadId, answer, history, asked)) return
            try {
                val brief = systemPrompt(history.getOrNull(asked)?.text.orEmpty()).copy(closing = closing)
                val turn = history.getOrNull(asked)?.id
                model.chat(listOf(LlmMessage.Brief(brief)) + history.window().toLlm(attachments), if (closing) emptyList() else tools.specs, turn).collect { e ->
                    when (e) {
                        is LlmEvent.Text -> {
                            text.append(e.delta)
                            _live.update { it + (answer.id to text.toString()) }
                        }
                        is LlmEvent.Done -> reply = e.message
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

            // With no tools offered, a call is the model's mistake; its words are the answer.
            val calls = if (closing) emptyList() else reply?.calls.orEmpty()
            // A changing call is checked now; one that cannot be done goes straight back to the model.
            val problems = HashMap<String, String>()
            val offered = HashSet<String>()
            // Once this question has read the user's records, anything sent out waits for a yes.
            val readPrivate = history.drop(asked + 1).flatMap { it.calls() }.any { tools.readsPrivate(it.call.name) }
            val stored = calls.map { c ->
                val held = restraint(c.name, history, offered) ?: once(c.name, history.drop(asked + 1), offered)
                if (held != null) {
                    problems[c.id] = held
                    StoredCall(c)
                } else if (!tools.needsConfirmation(c.name) && !(readPrivate && tools.sendsOut(c.name))) StoredCall(c)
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
                text = reply?.text ?: text.toString(),
                status = MessageStatus.Done,
                toolCalls = if (stored.isEmpty()) null else json.encodeToString(CALLS, stored),
            )
            dao.save(answer)
            dao.touch(threadId, now())
            _live.update { it - answer.id }
            if (calls.isEmpty() || closing) {
                onAnswered(threadId)
                return
            }

            var waiting = false
            for (s in stored) {
                when {
                    s.call.id in problems && !waitsForYes(s) ->
                        saveOutcome(threadId, s.call.id, Outcome.error(problems.getValue(s.call.id)))
                    !waitsForYes(s) -> {
                        val outcome = carryOut(threadId, s.call)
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
     * Answers [answer] with the small model when the question is small talk. True when it
     * did; false (nothing shown) when it is not small talk, the small model hands it on
     * with [HAND_ON], or fails, so the usual model answers instead.
     */
    private suspend fun tryClosingSmallTalk(threadId: String, answer: ChatMessage, history: List<ChatMessage>, asked: Int): Boolean {
        val small = small ?: return false
        val question = history.getOrNull(asked) ?: return false
        if (!question.fromUser || !tools.smallTalk(question.text)) return false
        if (attachments?.of(question.id).orEmpty().isNotEmpty()) return false
        val said = StringBuilder()
        try {
            val brief = systemPrompt(question.text).copy(task = PromptBrief.Task.SmallTalk)
            small.chat(listOf(LlmMessage.Brief(brief)) + history.window().toLlm(), emptyList(), question.id).collect { e ->
                if (e is LlmEvent.Text) said.append(e.delta)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return false
        }
        val words = said.toString().trim()
        if (words.isEmpty() || HAND_ON in words) return false
        dao.save(answer.copy(text = words, status = MessageStatus.Done))
        dao.touch(threadId, now())
        onAnswered(threadId)
        return true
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

    /**
     * Why a call made once a question is held: asked already in this question (an error not counting), or twice in
     * one answer. [offered] is the answer's own set, shared with [restraint], whose names never overlap these.
     */
    private fun once(name: String, question: List<ChatMessage>, offered: MutableSet<String>): String? {
        if (!tools.oncePerQuestion(name)) return null
        val ids = question.flatMap { it.calls() }.filter { it.call.name == name }.map { it.call.id }.toSet()
        val done = question.any { it.toolCallId in ids && Outcome.statusOf(it.text) != Outcome.ERROR }
        return if (!offered.add(name) || done) ONE_BOOK else null
    }

    /** A call shown as a card: every change, and words held back from going out. */
    private fun waitsForYes(s: StoredCall): Boolean = tools.needsConfirmation(s.call.name) || s.preview != null

    private suspend fun carryOut(threadId: String, call: ToolCall): String {
        _busy.update { it + call.id }
        return try {
            // Numbered on from the sources this turn has already found, so one [n] never names two things.
            TurnSources.renumber(tools.execute(call), from = sourcesSoFar(threadId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Tool ${call.name} failed", e)
            Outcome.error("執行失敗")
        } finally {
            _busy.update { it - call.id }
        }
    }

    /** How many sources the tools of this turn (since the user's last words) have already returned. */
    private suspend fun sourcesSoFar(threadId: String): Int {
        val history = dao.messagesNow(threadId)
        val turn = history.indexOfLast { it.fromUser }
        return history.drop(turn + 1).filter { it.toolCallId != null }.sumOf { TurnSources.count(it.text) }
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
            val outcome = if (waitsForYes(s)) Outcome.declined(declineReason) else Outcome.error("被中斷")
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

        /**
         * Model rounds per user message, cards and retries included; enough to look something
         * up, act, and answer. Kept under the service's MAX_ROUNDS (server/wrangler.toml).
         */
        const val MAX_ROUNDS = 6

        /** What the small model says when a greeting turns out to need the full 蓮寶 (the service's words ask for it). */
        private const val HAND_ON = OwnPrompt.HAND_ON

        /** The few words after a card made on the phone, kept or not. */
        private const val KEPT = "記好了。"
        private const val NOT_KEPT = "好，不記。"

        /** Told to the model when it asks a second book in one question (the web's `ONE_BOOK` says the same). */
        const val ONE_BOOK = "這個問題已經請教過一位法師的書了：只依那一部的回答作答，不再請教另一部；那部書沒說到就如實說"


        /** The questions the model is sent at most, the current one included. */
        const val WINDOW_TURNS = 12

        /** About how many characters of history the model is sent; older questions go first. */
        const val WINDOW_CHARS = 24_000

        /** An earlier question's tool results longer than this are cut short. */
        private const val OLD_RESULT_CHARS = 400

        /**
         * The part of a long conversation the model is sent: the last [WINDOW_TURNS]
         * questions within about [WINDOW_CHARS], each whole from the user's message on,
         * so no tool result is cut from its call. Earlier questions' long tool results
         * are shortened; the current question's are kept whole. Nothing saved changes.
         */
        fun List<ChatMessage>.window(): List<ChatMessage> {
            val starts = indices.filter { this[it].fromUser }
            if (starts.isEmpty()) return this
            var first = starts.takeLast(WINDOW_TURNS).first()
            val current = starts.last()
            fun size(from: Int) = subList(from, this.size).sumOf { it.text.length + (it.toolCalls?.length ?: 0) }
            for (s in starts.filter { it >= first && it < current }) {
                if (size(first) <= WINDOW_CHARS) break
                first = starts.first { it > s }
            }
            return subList(first, this.size).mapIndexed { i, m ->
                if (first + i < current && m.toolCallId != null && m.text.length > OLD_RESULT_CHARS) m.copy(text = shortened(m.text)) else m
            }
        }

        /** A long earlier result kept as its gist: a scripture answer's opening and titles, otherwise a note to look again. */
        private fun shortened(result: String): String {
            val o = runCatching { json.parseToJsonElement(result) as? JsonObject }.getOrNull()
            val answer = (o?.get("answer") as? JsonPrimitive)?.content
            if (o != null && answer != null) {
                val titles = (o["sources"] as? JsonArray).orEmpty().mapNotNull {
                    ((it as? JsonObject)?.get("title") as? JsonPrimitive)?.content
                }
                return buildJsonObject {
                    o["source"]?.let { put("source", it) }
                    put("answer", JsonPrimitive(answer.take(OLD_RESULT_CHARS - 100) + "……"))
                    put("sources", JsonPrimitive(titles.joinToString("、")))
                }.toString()
            }
            return "（較早的結果，已省略；要用到時請再查一次）"
        }

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
        private val CALLS = ListSerializer(StoredCall.serializer())

        fun ChatMessage.calls(): List<StoredCall> =
            toolCalls?.let { runCatching { json.decodeFromString(CALLS, it) }.getOrNull() }.orEmpty()

        /** Pictures sent with one request, newest first; an older one goes as a word only. */
        const val MAX_PICTURES = 6

        /**
         * The saved conversation as the model sees it. Failed or empty answers are left out.
         * A user's message carries what they attached: a file's words, and the newest pictures.
         */
        fun List<ChatMessage>.toLlm(attachments: AttachmentSource? = null): List<LlmMessage> {
            var pictures = MAX_PICTURES
            val brought = if (attachments == null) emptyMap() else filter { it.fromUser }.asReversed().mapNotNull { m ->
                attachments.attached(m.id, pictures > 0)?.also { pictures -= it.images.size }?.let { m.id to it }
            }.toMap()
            return toLlm(brought)
        }

        private fun List<ChatMessage>.toLlm(brought: Map<String, Attached>): List<LlmMessage> = mapNotNull { m ->
            when {
                m.fromUser -> brought[m.id]?.let { a ->
                    LlmMessage.User(listOf(a.text, m.text).filter { it.isNotBlank() }.joinToString("\n\n"), a.images)
                } ?: LlmMessage.User(m.text)
                m.toolCallId != null -> LlmMessage.Tool(m.toolCallId, m.text)
                m.calls().isNotEmpty() -> LlmMessage.Assistant(m.text, m.calls().map { it.call })
                m.status == MessageStatus.Failed || m.text.isBlank() -> null
                else -> LlmMessage.Assistant(m.text)
            }
        }
    }
}
