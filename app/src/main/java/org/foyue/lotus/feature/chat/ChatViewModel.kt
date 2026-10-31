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

/**
 * A conversation with 蓮寶 as shown: tool outcomes fold into the cards of the
 * answer that asked for them, and the sources a scripture lookup returned are
 * attached to the answers of that turn, so their [n] marks open the passages.
 */
private fun lotusUi(list: List<ChatMessage>, live: Map<String, String>, busy: Set<String>, running: Boolean): List<MessageUi> {
    val outcomes = list.filter { it.toolCallId != null }.associate { it.toolCallId!! to it.text }
    val toolOf = list.flatMap { it.calls() }.associate { it.call.id to it.call.name }
    var turnSources = emptyList<Citation>()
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
            out.add(m.toUi(null))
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
        out.add(m.toUi(live[m.id], calls, turnSources))
    }
    return out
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

/** How many passages or items the 「＋」 offers. */
private const val PICK_LIMIT = 40

/** An item as 蓮寶 is told of it: what, when, and the id its tools take. */
private fun itemLine(o: Occurrence): String {
    val r = o.item
    val what = r.title.ifBlank { r.body.lineSequence().firstOrNull().orEmpty() }.take(80)
    val at = o.day.toString() + (r.time?.let { " %02d:%02d".format(it / 60, it % 60) } ?: "")
    return "「$what」（$at，id: ${r.id}）"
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
            if (_agent.value == Agent.Lotus) {
                lotusUi(list, assistantLive, busy, _thread.value?.let(c.assistant::isRunning) == true)
            } else {
                list.map { it.toUi(live[it.id]) }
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

    init {
        if (main) {
            viewModelScope.launch {
                // A main thread the user deleted from the side chats is simply begun again.
                val id = c.settings.mainThread.first().takeIf { it.isNotBlank() }
                if (id != null && c.database.chat().thread(id).first() != null) _thread.value = id
            }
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

    /** What the 「＋」 can show 蓮寶: the user's 劃線 and 筆記, newest first. */
    val passages: StateFlow<List<Record>> = c.database.records().ofType(RecordType.Note.id)
        .map { list -> list.filter { it.refArticle != null && !it.refQuote.isNullOrBlank() }.take(PICK_LIMIT) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** ...and the journal's items from a week back to two weeks ahead, each once. */
    val items: StateFlow<List<Occurrence>> = c.agenda.occurrences(c.time.today().minusDays(7), c.time.today().plusDays(13))
        .map { list -> list.distinctBy { it.item.id }.take(PICK_LIMIT) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** A journal item the user chose to show 蓮寶 with the next message. */
    private val _item = MutableStateFlow<Occurrence?>(null)
    val item: StateFlow<Occurrence?> = _item.asStateFlow()

    /** A passage of the user's own, shown as 「問這一段」 shows one; it replaces a journal item. */
    fun showPassage(note: Record) {
        val article = note.refArticle ?: return
        _item.value = null
        _quote.value = Quote(article, "", note.refParagraph ?: 0, note.refTitle.orEmpty(), note.refQuote.orEmpty())
    }

    fun showItem(o: Occurrence) {
        _quote.value = null
        _item.value = o
    }

    fun clearItem() {
        _item.value = null
    }

    fun send(text: String, defaultQuestion: String) {
        val q = _quote.value
        val shown = _item.value
        val question = text.trim().ifEmpty {
            when {
                q != null -> defaultQuestion
                shown != null -> c.appContext.getString(R.string.chat_item_default_question)
                else -> return
            }
        }
        viewModelScope.launch {
            val id = _thread.value ?: run {
                val title = if (main) c.appContext.getString(R.string.chat_main_title) else q?.let { "《${it.title}》" + question } ?: question
                c.chat.newThread(_agent.value, title).also { id ->
                    _thread.value = id
                    if (main) c.settings.setMainThread(id)
                }
            }
            _quote.value = null
            _item.value = null
            if (_agent.value == Agent.Lotus) {
                // 蓮寶 reads the passage, or the item with its id, as part of the message.
                val about = q?.let { "關於《${it.title}》這一段：「${it.text}」\n\n" }
                    ?: shown?.let { "關於手帳裡這一條：${itemLine(it)}\n\n" }
                c.assistant.send(id, about.orEmpty() + question)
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

    /** Asks the failed or stopped answer's question again. */
    fun retry(answerId: String) {
        val list = messages.value
        val i = list.indexOfFirst { it.id == answerId }
        val asked = list.subList(0, i.coerceAtLeast(0)).lastOrNull { it.fromUser } ?: return
        val id = _thread.value ?: return
        if (_agent.value == Agent.Lotus) c.assistant.resume(id) else c.chat.send(id, _agent.value, asked.text, asked.quote)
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
