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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import kotlinx.coroutines.flow.first
import org.foyue.lotus.assistant.Quota
import org.foyue.lotus.core.SecretStore
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.ask.Citation
import org.foyue.lotus.ask.Quote
import org.foyue.lotus.assistant.AssistantEngine.Companion.calls
import org.foyue.lotus.assistant.Outcome
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.assistant.RecordTools
import org.foyue.lotus.core.today
import org.foyue.lotus.data.Category
import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.MessageStatus
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.foyue.lotus.feature.journal.Occurrence
import org.foyue.lotus.assistant.Attachment
import org.foyue.lotus.assistant.AttachmentStore

enum class CallState { Running, Pending, Done, Declined, Failed }

/** A tool 蓮寶 used, as a card under its answer. */
data class CallUi(
    val id: String,
    val name: String,
    val arguments: String,
    val preview: Preview?,
    val state: CallState,
    /** The outcome's reason when declined or failed. */
    val reason: String?,
)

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
    val calls: List<CallUi> = emptyList(),
    /** When it was said, in epoch milliseconds. */
    val at: Long = 0L,
    /** What the user attached to it. */
    val attachments: List<Attachment> = emptyList(),
    /** The few fixed words after a card made on the phone ("記好了。"): no model said them. */
    val byPhone: Boolean = false,
)

private val json = Json { ignoreUnknownKeys = true }

private fun ChatMessage.toUi(live: String?, calls: List<CallUi> = emptyList(), sources: List<Citation>? = null): MessageUi {
    val (kind, words) = error?.split(':', limit = 2).let { parts ->
        val k = parts?.getOrNull(0)?.let { runCatching { AskFailure.Kind.valueOf(it) }.getOrNull() }
        k to parts?.getOrNull(1)
    }
    return MessageUi(
        id = id,
        fromUser = fromUser,
        text = live ?: text,
        quote = quote?.let { runCatching { json.decodeFromString<Quote>(it) }.getOrNull() },
        citations = sources ?: citations?.let { runCatching { json.decodeFromString<List<Citation>>(it) }.getOrNull() }.orEmpty(),
        status = status,
        failure = kind,
        failureText = words,
        faithful = faithful,
        calls = calls,
        at = createdAt,
    )
}

/** How many cards wait for a yes in each conversation: a change shown on a card that nothing has answered yet. */
internal fun waitingCards(list: List<ChatMessage>): Map<String, Int> {
    val answered = list.mapNotNull { it.toolCallId }.toSet()
    return list.filter { it.toolCallId == null }
        .flatMap { m -> m.calls().filter { it.preview != null && it.call.id !in answered }.map { m.threadId } }
        .groupingBy { it }.eachCount()
}

/**
 * A conversation with 蓮寶 as shown: tool outcomes fold into the cards of the
 * answer that asked for them, and the sources a scripture lookup returned are
 * attached to the answers of that turn, so their [n] marks open the passages.
 */
private fun lotusUi(
    list: List<ChatMessage>,
    live: Map<String, String>,
    busy: Set<String>,
    running: Boolean,
    attached: (String) -> List<Attachment>,
): List<MessageUi> {
    val outcomes = list.filter { it.toolCallId != null }.associate { it.toolCallId!! to it.text }
    val toolOf = list.flatMap { it.calls() }.associate { it.call.id to it.call.name }
    var turnSources = emptyList<Citation>()
    // Whether the turn's cards so far were all made on the phone, with no model.
    var phoneTurn = false
    val out = ArrayList<MessageUi>()
    for (m in list) {
        if (m.toolCallId != null) {
            if (toolOf[m.toolCallId] in SOURCE_TOOLS) {
                turnSources = turnSources + sourcesOf(m.text, turnSources.size)
            }
            continue
        }
        if (m.fromUser) {
            turnSources = emptyList()
            phoneTurn = false
            out.add(m.toUi(null).copy(attachments = attached(m.id)))
            continue
        }
        val calls = m.calls().map { s ->
            val outcome = outcomes[s.call.id]
            val status = outcome?.let(Outcome::statusOf)
            val state = when {
                outcome == null && s.call.id in busy -> CallState.Running
                outcome == null && s.preview != null -> CallState.Pending
                outcome == null -> if (running) CallState.Running else CallState.Failed
                status == Outcome.DECLINED -> CallState.Declined
                status == Outcome.ERROR -> CallState.Failed
                else -> CallState.Done
            }
            val reason = outcome?.let { runCatching { (json.parseToJsonElement(it) as? JsonObject)?.get("reason")?.jsonPrimitive?.content }.getOrNull() }
            CallUi(s.call.id, s.call.name, s.call.arguments, s.preview, state, reason)
        }
        val stored = m.calls()
        val byPhone = phoneTurn && stored.isEmpty() && m.status == MessageStatus.Done
        if (stored.isNotEmpty()) phoneTurn = stored.all { it.onPhone }
        out.add(m.toUi(live[m.id], calls, turnSources).copy(byPhone = byPhone))
    }
    return out
}

/**
 * Failed answers with nothing in them that a later try at the same question follows: kept in the
 * thread (the service counts them), but only the newest try is shown, so 重試 never piles up errors.
 */
internal fun superseded(list: List<ChatMessage>): Set<String> {
    val gone = HashSet<String>()
    var failed: String? = null
    for (m in list) {
        when {
            m.fromUser -> failed = null
            m.toolCallId != null -> Unit
            else -> {
                failed?.let(gone::add)
                failed = m.id.takeIf { m.status == MessageStatus.Failed && m.text.isBlank() && m.toolCalls == null }
            }
        }
    }
    return gone
}

/** The tools whose outcomes carry sources for the answer's [n] marks. */
private val SOURCE_TOOLS = setOf(RecordTools.ASK, RecordTools.SEARCH, RecordTools.WEB_SEARCH)

/** Sources from an ask_scripture, search_corpus or web_search outcome, numbered after those already in the turn. */
private fun sourcesOf(outcome: String, offset: Int): List<Citation> {
    val o = runCatching { json.parseToJsonElement(outcome) as? JsonObject }.getOrNull() ?: return emptyList()
    return (o["sources"] as? JsonArray).orEmpty().mapNotNull { e ->
        val s = e as? JsonObject ?: return@mapNotNull null
        Citation(
            n = (s["n"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null) + offset,
            title = s["title"]?.jsonPrimitive?.content.orEmpty(),
            bookTitle = s["book"]?.jsonPrimitive?.content.orEmpty(),
            excerpt = s["excerpt"]?.jsonPrimitive?.content.orEmpty(),
            articleId = s["articleId"]?.jsonPrimitive?.content,
            paragraph = s["paragraph"]?.jsonPrimitive?.intOrNull,
            exact = s["verified"]?.jsonPrimitive?.booleanOrNull == true,
            url = s["url"]?.jsonPrimitive?.content?.takeIf { it.startsWith("https://") || it.startsWith("http://") },
        )
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val c: AppContainer,
    threadId: String?,
    agent: Agent,
    quote: Quote?,
    /** The 蓮寶 tab's one long conversation: found again each time, made on the first word. */
    private val main: Boolean = false,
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
        .combine(combine(c.chat.live, c.assistant.live, c.assistant.busy, ::Triple)) { list, (live, assistantLive, busy) ->
            val shown = superseded(list).let { gone -> list.filter { it.id !in gone } }
            if (_agent.value == Agent.Lotus) {
                lotusUi(shown, assistantLive, busy, _thread.value?.let(c.assistant::isRunning) == true, ::attachedTo)
            } else {
                shown.map { it.toUi(live[it.id]) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categories: StateFlow<Map<String, Category>> = c.agenda.categories()
        .map { list -> list.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Timed items still ahead in the coming week, each at its next occurrence, for the panel's 「稍後」. */
    val upcoming: StateFlow<List<Occurrence>> = c.agenda.occurrences(c.time.today(), c.time.today().plusDays(6))
        .map { list ->
            val now = c.time.now()
            val minute = now.hour * 60 + now.minute
            list.filter { o -> o.item.time != null && !o.done && (o.day > now.toLocalDate() || o.item.time >= minute) }
                .distinctBy { it.item.id }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** A book agent is one conversation: asked from anywhere, it goes on from where it was. */
    private val finding = if (threadId == null && !main && agent != Agent.Lotus) {
        viewModelScope.launch { c.database.chat().latestOf(agent.id)?.let { _thread.value = it.id } }
    } else null

    init {
        if (main) {
            viewModelScope.launch {
                // A main thread the user deleted from the side chats is simply begun again. Followed, not read once,
                // so that one begun elsewhere (words handed over from the journal's quick add) shows here.
                c.settings.mainThread.collect { id ->
                    if (id.isNotBlank() && id != _thread.value && c.database.chat().thread(id).first() != null) _thread.value = id
                }
            }
        }
        // A conversation deleted from the side panel while open here: the page starts afresh, and the next word begins a new one.
        viewModelScope.launch {
            _thread.flatMapLatest { id -> if (id == null) flowOf(true) else c.database.chat().thread(id).map { it != null } }
                .collect { there -> if (!there) _thread.value = null }
        }
        // An existing thread keeps the agent it was started with.
        if (threadId != null) {
            viewModelScope.launch {
                c.database.chat().thread(threadId).collect { t -> t?.let { _agent.value = Agent(it.agent) } }
            }
        }
    }

    fun clearQuote() {
        _quote.value = null
    }

    /** A sent message's attachments, read once each: they never change after it is sent. */
    private val seen = HashMap<String, List<Attachment>>()

    private fun attachedTo(id: String): List<Attachment> = synchronized(seen) { seen.getOrPut(id) { c.attachments.of(id) } }

    /** What the user attached for the next message (the 「＋」); nothing leaves the phone until it is sent. */
    private val _staged = MutableStateFlow<List<Attachment>>(emptyList())
    val staged: StateFlow<List<Attachment>> = _staged.asStateFlow()

    /** Tells the screen a picked file could not be read, or one too many was picked. */
    private val _attachNotice = MutableStateFlow<Int?>(null)
    val attachNotice: StateFlow<Int?> = _attachNotice.asStateFlow()

    fun attach(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var unreadable = false
            for (u in uris) {
                val room = AttachmentStore.MAX_PER_MESSAGE - _staged.value.size
                if (room <= 0) {
                    _attachNotice.value = R.string.chat_attach_full
                    break
                }
                val got = c.attachments.stage(u)
                if (got.isEmpty()) unreadable = true
                got.drop(room).forEach(c.attachments::drop)
                if (got.size > room) _attachNotice.value = R.string.chat_attach_full
                _staged.value = _staged.value + got.take(room)
            }
            if (unreadable) _attachNotice.value = R.string.chat_attach_unreadable
        }
    }

    fun unattach(a: Attachment) {
        _staged.value = _staged.value - a
        c.attachments.drop(a)
    }

    fun clearAttachNotice() {
        _attachNotice.value = null
    }

    fun send(text: String, defaultQuestion: String) {
        val q = _quote.value
        val staged = _staged.value
        // Something attached may go on its own; the words are then left to the model to ask about.
        val question = text.trim().ifEmpty {
            when {
                q != null -> defaultQuestion
                staged.isNotEmpty() -> ""
                else -> return
            }
        }
        viewModelScope.launch {
            finding?.join()
            val id = _thread.value ?: run {
                val title = if (main) c.appContext.getString(R.string.chat_main_title)
                else q?.let { "《${it.title}》" + question } ?: question.ifEmpty { staged.first().name }
                c.chat.newThread(_agent.value, title).also { id ->
                    _thread.value = id
                    if (main) c.settings.setMainThread(id)
                }
            }
            _quote.value = null
            _staged.value = emptyList()
            if (_agent.value == Agent.Lotus) {
                // 蓮寶 reads the passage as part of the message, and sees what was attached.
                val about = q?.let { "關於《${it.title}》這一段：「${it.text}」\n\n" }
                c.assistant.send(id, about.orEmpty() + question, staged)
            } else {
                c.chat.send(id, _agent.value, question, q)
            }
        }
    }

    /** The user's answer to one of 蓮寶's cards. */
    fun respond(callId: String, accept: Boolean) {
        _thread.value?.let { c.assistant.respond(it, callId, accept) }
    }

    fun acceptAll() {
        _thread.value?.let { c.assistant.acceptAll(it) }
    }

    /**
     * Asks the failed or stopped answer's question again. Asking again takes the thread up where
     * it stands, so only the newest answer can be retried; the button is shown on no other.
     */
    fun retry(answerId: String) {
        val list = messages.value
        if (list.lastOrNull()?.id != answerId) return
        val id = _thread.value ?: return
        if (_agent.value == Agent.Lotus) c.assistant.resume(id) else c.chat.retry(id, _agent.value)
    }

    /** Who is reading an answer aloud, by its message id. */
    val speaking: StateFlow<String?> = c.speaker.speaking

    fun readAloud(m: MessageUi) {
        c.speaker.toggle(m.id, AnswerFormat.spoken(m.text))
    }

    fun stopReading() = c.speaker.stop()

    /**
     * Keeps an answer as a reading note, linked to the first passage it quoted
     * exactly, so the note opens there; the answer's own words stay as they were.
     */
    fun saveNote(m: MessageUi, onSaved: () -> Unit) {
        val body = AnswerFormat.plain(m.text, m.citations).trim()
        if (body.isEmpty()) return
        viewModelScope.launch {
            val cite = m.citations.firstOrNull { it.exact && it.articleId != null && it.paragraph != null }
            val article = cite?.articleId?.let { c.corpus.article(it) }
            val passage = article?.paragraphs?.firstOrNull { it.index == cite.paragraph }
            var note = c.agenda.create(RecordType.Note, c.time.today()).copy(body = body)
            if (article != null && passage != null) {
                note = note.copy(
                    refArticle = article.id,
                    refParagraph = passage.index,
                    refTitle = article.title,
                    refQuote = passage.orig.take(EXCERPT_CHARS),
                    refHash = article.contentHash,
                )
            }
            withContext(NonCancellable) { c.agenda.save(note) }
            onSaved()
        }
    }

    /** One message taken back by the user, with what its cards came to; it is gone from the phone. */
    fun delete(m: MessageUi) {
        if (speaking.value == m.id) stopReading()
        viewModelScope.launch {
            withContext(NonCancellable) { c.database.chat().deleteMessages(listOf(m.id), m.calls.map { it.id }) }
        }
    }

    fun stop() {
        val id = _thread.value ?: return
        if (_agent.value == Agent.Lotus) c.assistant.stop(id) else c.chat.stop(id)
    }

    /**
     * Today's allowance, for the line above the input: only for 蓮寶 on the
     * project's service, once four fifths are gone, until put away for the day.
     */
    val quotaNotice: StateFlow<Quota?> = combine(c.service.quota, c.secrets.present, c.settings.quotaNoticeDismissed, _agent) { q, keys, dismissed, a ->
        q?.takeIf { a == Agent.Lotus && SecretStore.MODEL_KEY !in keys && it.nearlyUsed && dismissed != c.time.today().toString() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refreshQuota() {
        if (_agent.value == Agent.Lotus) viewModelScope.launch { c.service.refreshQuota() }
    }

    fun dismissQuotaNotice() {
        viewModelScope.launch { c.settings.dismissQuotaNotice(c.time.today().toString()) }
    }

    private companion object {
        const val EXCERPT_CHARS = 500
    }
}
