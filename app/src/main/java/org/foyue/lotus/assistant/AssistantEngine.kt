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
import org.foyue.lotus.core.Clip
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.data.ChatDao
import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.MESSAGE_CUT
import org.foyue.lotus.data.MessageStatus
import org.foyue.lotus.data.Record
import java.time.Instant
import java.time.ZoneId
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
    /**
     * The questions the phone answers whole by itself ([LocalAnswer]): 「這週有什麼事？」 and the like,
     * whose answer is rows of the journal and the counter's own numbers. Null leaves every question
     * to the model, as it was.
     */
    private val answeredHere: (suspend (String) -> String?)? = null,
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

    /**
     * [staged]: what the user attached, kept under the message once it is saved. False when a run
     * of this thread is still going: nothing was sent, so the words stay in the user's box.
     */
    fun send(threadId: String, text: String, staged: List<Attachment> = emptyList()) =
        started(threadId) { say(threadId, text, staged) }

    /**
     * The user's next words while 蓮寶 is still answering: it stops where it is and these words go
     * next. What it had written stays in the conversation as the user saw it, marked stopped, and
     * the model is told so when it reads the talk back ([STOPPED]); a card it had put up is
     * declined and a lookup cut off is answered as interrupted, as any new message does.
     *
     * The words are never lost, which is the whole point: before this, a line sent while it worked
     * came back to the box and the user had to stop it by hand and send again.
     */
    fun interrupt(threadId: String, text: String, staged: List<Attachment> = emptyList()) {
        stop(threadId)
        // Queued, so it begins only once the run it stopped has let go of the thread.
        started(threadId, queue = true) { say(threadId, text, staged) }
    }

    private suspend fun say(threadId: String, text: String, staged: List<Attachment>) {
        // A new message answers any card left open: those changes are not made.
        settleOpenCalls(threadId, declineReason = "用戶沒有確認，改說了別的")
        val id = UUID.randomUUID().toString()
        attachments?.keep(id, staged)
        dao.save(ChatMessage(id, threadId, fromUser = true, text = text, createdAt = next()))
        dao.touch(threadId, now())
        // Something attached is for the model to look at, never a sentence carded on the phone.
        if (staged.isNotEmpty() || !(answeredHere(threadId, text) || onPhone(threadId, text))) converse(threadId)
    }

    /**
     * A question whose whole answer is already on the phone ("這週有什麼事？"), written here: no
     * request, no credit, and it works with the phone offline. False for everything else, which
     * is nearly everything.
     */
    private suspend fun answeredHere(threadId: String, text: String): Boolean {
        val said = try {
            answeredHere?.invoke(text)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return false
        dao.save(ChatMessage(id = UUID.randomUUID().toString(), threadId = threadId, fromUser = false, text = said, createdAt = next()))
        dao.touch(threadId, now())
        return true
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
        // A step the user stopped in the middle is marked as interrupted first, as the loop waits
        // for every call to be answered; a card still waiting for a yes is left to the user.
        settleStoppedSteps(threadId)
        val history = dao.messagesNow(threadId)
        val asked = history.lastOrNull { it.fromUser }
        val untouched = asked != null && history.dropWhile { it.id != asked.id }.drop(1).none { it.toolCalls != null || it.toolCallId != null }
        val bare = asked != null && attachments?.of(asked.id).orEmpty().isEmpty()
        if (!(untouched && bare && onPhone(threadId, asked.text))) converse(threadId)
    }

    /**
     * Writes on from an answer the model's length ceiling cut off ([ChatMessage.cut]): one more
     * round, told to go on from where it stopped, with no tools, as it was in the middle of its
     * words. What it writes is an answer of its own under the first, so nothing already read changes.
     */
    fun carryOn(threadId: String) = launch(threadId) {
        val history = dao.messagesNow(threadId)
        if (openCalls(history).isNotEmpty()) return@launch
        if (history.lastOrNull { !it.fromUser && it.toolCallId == null }?.cut != true) return@launch
        converse(threadId, carryingOn = true)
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
     * Runs [block] for the thread, one at a time. A new message while one runs is not
     * taken (the screen offers stop instead, and keeps the words in the box); an answer
     * to a card waits its turn, so a quick second tap is not lost. Stopping cancels the
     * waiting one and the one it waits for.
     */
    private fun launch(threadId: String, queue: Boolean = false, block: suspend () -> Unit) {
        started(threadId, queue, block)
    }

    /** [launch], saying whether [block] was taken: false when a run is going and [queue] is false. */
    private fun started(threadId: String, queue: Boolean = false, block: suspend () -> Unit): Boolean {
        synchronized(running) {
            val before = running[threadId]?.takeIf { it.isActive }
            if (before != null && !queue) return false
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
            return true
        }
    }

    /**
     * [carryingOn]: this run goes on with an answer the length ceiling cut off. Such a round is
     * offered no tools, so it asks for none and the loop ends with its words.
     */
    private suspend fun converse(threadId: String, carryingOn: Boolean = false) {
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
            // The model's own word that it wrote to the length ceiling: the answer stops mid-sentence.
            var cutOff = false
            // Greetings and thanks: the small model, if it answers in words; otherwise on as usual.
            if (used == 0 && tryClosingSmallTalk(threadId, answer, history, asked)) return
            try {
                val window = history.window()
                val latest = history.getOrNull(asked)?.text.orEmpty()
                // A question that has already asked a book is a 請教 whatever its words looked like, so
                // the round that writes the answer is the careful model's (docs/PERFORMANCE.md).
                val asked_ = history.drop(asked + 1).flatMap { it.calls() }.any { it.call.name in ASKS_A_BOOK }
                val brief = systemPrompt(latest)
                    .copy(closing = closing && !carryingOn, resume = carryingOn, earlier = window.earlier)
                    .let { if (asked_) it.copy(asking = true) else it }
                val sent = window.sent
                val turn = history.getOrNull(asked)?.id
                // Carrying an answer on offers no tools: the model stopped in the middle of its words.
                val offered = if (closing || carryingOn) emptyList() else tools.specsFor(latest)
                model.chat(listOf(LlmMessage.Brief(brief)) + sent.toLlm(attachments, time.now().zone), offered, turn).collect { e ->
                    when (e) {
                        is LlmEvent.Text -> {
                            text.append(e.delta)
                            _live.update { it + (answer.id to text.toString()) }
                        }
                        is LlmEvent.Done -> {
                            reply = e.message
                            cutOff = e.cut
                        }
                    }
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) { dao.save(answer.copy(text = text.toString(), status = MessageStatus.Stopped)) }
                _live.update { it - answer.id }
                throw e
            } catch (e: AskFailure) {
                dao.save(answer.copy(text = text.toString(), status = MessageStatus.Failed, error = e.kept()))
                _live.update { it - answer.id }
                return
            } catch (e: Exception) {
                Log.e(TAG, "Model call failed", e)
                dao.save(answer.copy(text = text.toString(), status = MessageStatus.Failed, error = AskFailure.Kind.Protocol.name))
                _live.update { it - answer.id }
                return
            }

            // With no tools offered, a call is the model's mistake; its words are the answer.
            val calls = if (closing || carryingOn) emptyList() else reply?.calls.orEmpty()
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
            val words = reply?.text ?: text.toString()
            // Nothing said and nothing asked for: read as a failure rather than left as silence
            // under the question, so 重試 stands there and the thread can be taken up again.
            val silent = words.isBlank() && stored.isEmpty()
            // Cut while writing its words: kept as such, so the chat says the answer is unfinished and
            // offers to write on. Cut while asking for a tool only leaves broken arguments, which the
            // tool itself refuses and the model hears about; there is nothing there to carry on.
            val cut = cutOff && stored.isEmpty() && words.isNotBlank()
            answer = answer.copy(
                text = words,
                status = if (silent) MessageStatus.Failed else MessageStatus.Done,
                error = when {
                    silent -> AskFailure.Kind.Protocol.name
                    cut -> MESSAGE_CUT
                    else -> null
                },
                toolCalls = if (stored.isEmpty()) null else json.encodeToString(CALLS, stored),
            )
            dao.save(answer)
            dao.touch(threadId, now())
            _live.update { it - answer.id }
            if (silent) return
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
            small.chat(listOf(LlmMessage.Brief(brief)) + history.window().sent.toLlm(zone = time.now().zone), emptyList(), question.id).collect { e ->
                if (e is LlmEvent.Text) said.append(e.delta)
            }
        } catch (e: CancellationException) {
            // Stopped on a greeting: the answer row is already in the thread, so it is
            // left stopped and not streaming, which would wait for words that never come.
            withContext(NonCancellable) { dao.save(answer.copy(text = said.toString().trim(), status = MessageStatus.Stopped)) }
            throw e
        } catch (e: AskFailure) {
            // Refused for want of credits (every word costs them now): the question that would follow
            // is refused in the same breath, so it is said here once, with the way on, instead of being
            // asked a second time for nothing.
            if (e.kind != AskFailure.Kind.RateLimited) return false
            dao.save(answer.copy(text = said.toString().trim(), status = MessageStatus.Failed, error = e.kept()))
            dao.touch(threadId, now())
            return true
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

    /** Every lookup left open by a stop, marked as interrupted. A card waiting for a yes stays. */
    private suspend fun settleStoppedSteps(threadId: String) {
        val history = dao.messagesNow(threadId)
        openCalls(history).filter { !waitsForYes(it) }.forEach {
            saveOutcome(threadId, it.call.id, Outcome.error("被中斷"))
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
        private const val HAND_ON = Prompt.HAND_ON

        /** The few words after a card made on the phone, kept or not. */
        /**
         * The tools that make a question a 請教: once one has been called, the question is answered on
         * the careful model however plain its words were ([PromptBrief.asking]).
         */
        private val ASKS_A_BOOK = setOf(RecordTools.ASK, RecordTools.SEARCH, RecordTools.READ_PASSAGE)

        private const val KEPT = "記好了。"
        private const val NOT_KEPT = "好，不記。"

        /** Told to the model when it asks a second book in one question (the web's `ONE_BOOK` says the same). */
        const val ONE_BOOK = "這個問題已經請教過一位法師的書了：只依那一部的回答作答，不再請教另一部；那部書沒說到就如實說"


        /** The questions the model is sent at most, the current one included. */
        /** Told to the model about an answer of its own that the user stopped. See [cutOff]. */
        const val STOPPED = "\n\n（用戶在這裡叫你停下來了，這段話沒說完。不要重說一次，也不要接著說下去；聽他接下來說什麼。）"

        const val WINDOW_TURNS = 24

        /** About how many characters of history the model is sent; older questions go first. */
        const val WINDOW_CHARS = 24_000

        /** An earlier question's tool results longer than this are cut short. */
        private const val OLD_RESULT_CHARS = 400

        /** An earlier question's or answer's own words, cut past this: a long paste must not eat the day. */
        private const val OLD_TEXT_CHARS = 1_200

        /** Lines of the user's own earlier words carried in the brief once their turns fall out. */
        const val EARLIER_LINES = 8
        private const val EARLIER_CHARS = 80
        private const val EARLIER_ALL = 600

        /**
         * What the model is sent of a long conversation: [sent], and [earlier], the user's own
         * words from the turns that no longer fit (the brief carries them, so the thread of the
         * day is not simply gone).
         */
        data class Window(val sent: List<ChatMessage>, val earlier: List<String>)

        /**
         * The part of a long conversation the model is sent: the last [WINDOW_TURNS] questions
         * within about [WINDOW_CHARS], each whole from the user's message on, so no tool result is
         * cut from its call. Earlier questions are shortened first and only then fitted — a long
         * result of three days ago must not push a whole question of today out — their long tool
         * results kept as their gist and their own words cut at [OLD_TEXT_CHARS]; the current
         * question's are whole. What still does not fit leaves the user's own words in [Window.earlier].
         * Nothing saved changes.
         */
        fun List<ChatMessage>.window(): Window {
            val starts = indices.filter { this[it].fromUser }
            if (starts.isEmpty()) return Window(this, emptyList())
            val current = starts.last()
            val short = mapIndexed { i, m -> if (i < current) shorter(m) else m }
            var first = starts.takeLast(WINDOW_TURNS).first()
            fun chars(from: Int) = short.subList(from, short.size).sumOf { it.text.length + (it.toolCalls?.length ?: 0) }
            for (s in starts.filter { it >= first && it < current }) {
                if (chars(first) <= WINDOW_CHARS) break
                first = starts.first { it > s }
            }
            return Window(short.subList(first, short.size), earlierWords(subList(0, first)))
        }

        /** An earlier message as the model needs it: the gist of a long result, the first part of long words. */
        private fun shorter(m: ChatMessage): ChatMessage = when {
            m.toolCallId != null -> if (m.text.length > OLD_RESULT_CHARS) m.copy(text = shortened(m.text)) else m
            m.text.length > OLD_TEXT_CHARS -> m.copy(text = Clip.to(m.text, OLD_TEXT_CHARS) + "……")
            else -> m
        }

        /**
         * The last few things the user said in the turns that fell out, each a line of their own
         * words. Only theirs: an answer of 蓮寶's that is gone is gone, but what the user said
         * still bears on the question (他說過這幾天感冒).
         */
        private fun earlierWords(dropped: List<ChatMessage>): List<String> {
            val lines = ArrayDeque<String>()
            var chars = 0
            for (m in dropped.asReversed()) {
                if (!m.fromUser || m.text.isBlank()) continue
                if (lines.size >= EARLIER_LINES) break
                val line = Clip.to(m.text.trim().replace('\n', ' '), EARLIER_CHARS)
                if (chars + line.length > EARLIER_ALL) break
                lines.addFirst(line)
                chars += line.length
            }
            return lines.toList()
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
         * A user's message carries what they attached: a file's words, and the newest pictures;
         * an earlier question's file goes as its first part only, as the window shortens its words.
         *
         * A conversation goes on day after day (the 蓮寶 page folds each day, nothing is deleted),
         * so the first question of every day before the newest one carries its date: without it the
         * talk reads as one long today and 蓮寶 answers what was asked three days ago as if now.
         */
        fun List<ChatMessage>.toLlm(attachments: AttachmentSource? = null, zone: ZoneId = ZoneId.systemDefault()): List<LlmMessage> {
            var pictures = MAX_PICTURES
            val questions = filter { it.fromUser }
            val newest = questions.lastOrNull()?.id
            val brought = if (attachments == null) emptyMap() else questions.asReversed().mapNotNull { m ->
                attachments.attached(m.id, pictures > 0)?.also { pictures -= it.images.size }
                    ?.let { a -> m.id to if (m.id == newest) a else a.copy(text = Clip.to(a.text, OLD_RESULT_CHARS)) }
            }.toMap()
            return toLlm(brought, dated(zone))
        }

        /** The id of each day's first question, the newest day's left out: that one is simply now. */
        private fun List<ChatMessage>.dated(zone: ZoneId): Map<String, String> {
            val days = filter { it.fromUser }.groupBy { dayOf(it, zone) }
            val today = days.keys.maxOrNull() ?: return emptyMap()
            return days.filterKeys { it != today }.values.mapNotNull { it.firstOrNull()?.id?.to(dayOf(it.first(), zone)) }.toMap()
        }

        private fun dayOf(m: ChatMessage, zone: ZoneId): String =
            Instant.ofEpochMilli(m.createdAt).atZone(zone).toLocalDate().toString()

        private fun List<ChatMessage>.toLlm(brought: Map<String, Attached>, dates: Map<String, String> = emptyMap()): List<LlmMessage> {
            // An answer the user cut off, with something of theirs after it: it is told so below.
            val asked = indexOfLast { it.fromUser }
            return mapIndexedNotNull { i, m ->
                when {
                    m.fromUser -> {
                        val day = dates[m.id]?.let { "（$it）" }
                        val a = brought[m.id]
                        val words = listOfNotNull(day, a?.text, m.text).filter { it.isNotBlank() }.joinToString("\n\n")
                        LlmMessage.User(words, a?.images.orEmpty())
                    }
                    m.toolCallId != null -> LlmMessage.Tool(m.toolCallId, m.text)
                    m.calls().isNotEmpty() -> LlmMessage.Assistant(m.text + cutOff(m, i, asked), m.calls().map { it.call })
                    m.status == MessageStatus.Failed || m.text.isBlank() -> null
                    else -> LlmMessage.Assistant(m.text + cutOff(m, i, asked))
                }
            }
        }

        /**
         * Words added to an answer of 蓮寶's own that the user stopped in the middle, so that the
         * model reads it as cut off rather than as all it had to say — without them it tends to
         * say the same thing over, or to go on with what the user did not want to hear.
         *
         * Only where the user has said something since: a stopped answer that is still the last
         * thing in the conversation is waiting for 重試, which asks the question again, and there
         * the model should answer afresh rather than be told to drop it.
         */
        private fun cutOff(m: ChatMessage, at: Int, asked: Int): String =
            if (m.status == MessageStatus.Stopped && at < asked) STOPPED else ""
    }
}
