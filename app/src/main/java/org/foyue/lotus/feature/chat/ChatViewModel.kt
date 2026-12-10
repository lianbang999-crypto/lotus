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
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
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
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.core.Clip
import org.foyue.lotus.ask.Citation
import org.foyue.lotus.ask.Label
import org.foyue.lotus.ask.TextLocator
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
    /** The last answer of its turn that has words: where the turn's sources are shown. */
    val turnEnd: Boolean = false,
    /** The last tool that only read something earlier in this turn, so that an answer being begun says what it is reading. */
    val after: String? = null,
    /** Whole as far as it goes, but stopped at the model's length ceiling: the chat says so and offers to write on. */
    val cut: Boolean = false,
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
        // While the words are still streaming there is nothing to carry on from.
        cut = cut && live == null,
    )
}

/** How many cards wait for a yes in each conversation: a change shown on a card that nothing has answered yet. */
internal fun waitingCards(list: List<ChatMessage>): Map<String, Int> =
    waitingCards(list.filter { it.toolCallId == null }, list.mapNotNull { it.toolCallId }.toSet())

/** The same from the messages that asked for tools ([calls]) and the ids of the calls that have an answer. */
internal fun waitingCards(calls: List<ChatMessage>, answered: Set<String>): Map<String, Int> {
    return calls.filter { it.toolCallId == null }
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
    /** What a book agent said of its own citation check, when 蓮寶 asked one. */
    var turnFaithful: Boolean? = null
    // Whether the turn's cards so far were all made on the phone, with no model.
    var phoneTurn = false
    // What the turn has read so far, the latest last.
    var read: String? = null
    val out = ArrayList<MessageUi>()
    for (m in list) {
        if (m.toolCallId != null) {
            if (toolOf[m.toolCallId] in SOURCE_TOOLS) {
                turnSources = turnSources + numbered(sourcesOf(m.text), turnSources)
                faithfulOf(m.text)?.let { if (!it) turnFaithful = false }
            }
            continue
        }
        if (m.fromUser) {
            turnSources = emptyList()
            turnFaithful = null
            phoneTurn = false
            read = null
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
        out.add(m.toUi(live[m.id], calls, turnSources).copy(byPhone = byPhone, faithful = m.faithful ?: turnFaithful, after = read))
        // A door read nothing, so it never becomes what the next answer is said to be reading.
        stored.lastOrNull { it.preview == null && it.call.name != RecordTools.CHOICES && it.call.name != RecordTools.OPEN }
            ?.let { read = it.call.name }
    }
    return turnEnds(out)
}

/**
 * The one line of the user's that can be put right and asked again: the newest, once its answer is
 * written, and only while nothing it led to was written into the journal. A card kept stays kept,
 * so asking again over it would leave the record standing beside a new one; that is said anew instead.
 */
internal fun editableLine(list: List<MessageUi>): String? {
    val i = list.indexOfLast { it.fromUser }
    if (i < 0) return null
    val after = list.subList(i + 1, list.size)
    if (after.any { m -> m.status == MessageStatus.Streaming || m.calls.any { it.state == CallState.Running } }) return null
    if (after.any { m -> m.calls.any { it.preview != null && it.state == CallState.Done } }) return null
    return list[i].id.takeIf { list[i].text.isNotBlank() }
}

/**
 * Which answer ends its turn: the last one with words in it, whether or not it also carries a card.
 * The turn's sources are shown there, and not under a step along the way ("我查一下").
 */
internal fun turnEnds(list: List<MessageUi>): List<MessageUi> {
    val out = list.toMutableList()
    var ended = false
    for (k in out.indices.reversed()) {
        val m = out[k]
        when {
            m.fromUser -> ended = false
            !ended && m.text.isNotBlank() -> {
                out[k] = m.copy(turnEnd = true)
                ended = true
            }
        }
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

/** A citation looked up in the books on the phone: where it is, and the paragraph's own words. */
private data class Found(val articleId: String, val paragraph: Int?, val orig: String?, val trans: String?)

/** How many of a conversation's newest citations are read from the books at once. */
private const val MOST_PASSAGES = 300

/** The tools whose outcomes carry sources for the answer's [n] marks. */
private val SOURCE_TOOLS = setOf(
    RecordTools.ASK,
    RecordTools.SEARCH,
    RecordTools.READ_PASSAGE,
    RecordTools.WEB_SEARCH,
    RecordTools.READ_PAGE,
)

/**
 * The turn's sources with [next] added to them. The tools number their sources on from what the
 * turn already found, so the marks the model writes are the ones shown; a conversation from before
 * that (or a source that numbers its own way) is moved past what is there, as two sources sharing
 * one number would leave a mark pointing at either.
 */
internal fun numbered(next: List<Citation>, have: List<Citation>): List<Citation> {
    if (have.isEmpty() || next.none { s -> have.any { it.n == s.n } }) return next
    val from = have.maxOf { it.n }
    return next.map { it.copy(n = it.n + from) }
}

/** A book agent's own citation check, as the ask_scripture outcome carries it. */
private fun faithfulOf(outcome: String): Boolean? =
    runCatching { (json.parseToJsonElement(outcome) as? JsonObject)?.get("faithful")?.jsonPrimitive?.booleanOrNull }.getOrNull()

/** Sources from an ask_scripture, search_corpus, web_search or read_page outcome. */
private fun sourcesOf(outcome: String): List<Citation> {
    val o = runCatching { json.parseToJsonElement(outcome) as? JsonObject }.getOrNull() ?: return emptyList()
    return (o["sources"] as? JsonArray).orEmpty().mapNotNull { e ->
        val s = e as? JsonObject ?: return@mapNotNull null
        Citation(
            n = s["n"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null,
            title = s["title"]?.jsonPrimitive?.content.orEmpty(),
            bookTitle = s["book"]?.jsonPrimitive?.content.orEmpty(),
            excerpt = s["excerpt"]?.jsonPrimitive?.content.orEmpty(),
            articleId = s["articleId"]?.jsonPrimitive?.content,
            paragraph = s["paragraph"]?.jsonPrimitive?.intOrNull,
            ref = s["ref"]?.jsonPrimitive?.content.orEmpty(),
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

    /**
     * The cited passages as the books on the phone have them, by [Citation.key]. Looked up when an
     * answer is shown and never stored: a quote is checked against the text itself, the card shows
     * the 原文 rather than the service's short excerpt, and a source from a book that was not on the
     * phone is found once the book is downloaded. A book still missing simply has no entry.
     */
    private val passages = MutableStateFlow<Map<String, Found>>(emptyMap())

    /** Keys looked up already, found or not, so an answer being written looks nothing up twice. */
    private val looked = HashSet<String>()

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
        .onEach { list -> lookUp(recentCitations(list)) }
        .combine(passages) { list, texts -> list.map { m -> m.withPassages(texts) } }
        // Off the main thread: while an answer streams this runs for every few words it brings, and over the whole
        // conversation, which 蓮寶's main one only ever grows. Working on its own thread, words that come quicker than
        // it can follow are taken together (each source being a state that keeps only its latest), so a long
        // history slows the words a little rather than holding the page.
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun MessageUi.withPassages(texts: Map<String, Found>): MessageUi {
        if (citations.isEmpty()) return this
        return copy(
            citations = citations.map { cit ->
                val f = cit.key?.let(texts::get) ?: return@map cit
                cit.copy(
                    articleId = f.articleId,
                    paragraph = f.paragraph ?: cit.paragraph,
                    // Found in the text on the phone, whether at the answer or after the book came.
                    exact = cit.exact || f.paragraph != null,
                    passage = f.orig,
                    passageTrans = f.trans,
                )
            },
        )
    }

    /**
     * The citations of the newest answers, at most [MOST_PASSAGES]. A conversation of a year holds
     * more passages than are worth reading, or holding, for days the user is not looking at; an
     * older answer keeps the service's excerpt, as it did before any of this was read.
     */
    private fun recentCitations(list: List<MessageUi>): List<Citation> {
        val out = ArrayList<Citation>()
        for (m in list.asReversed()) {
            out += m.citations
            if (out.size >= MOST_PASSAGES) break
        }
        return out
    }

    /** Looks each citation up once, in the background; the answer is shown meanwhile. */
    fun lookUp(citations: List<Citation>) {
        val missing = synchronized(looked) { citations.filter { it.key != null && looked.add(it.key!!) } }
            .distinctBy { it.key }
        if (missing.isEmpty()) return
        viewModelScope.launch {
            val found = missing.mapNotNull { cit ->
                val key = cit.key ?: return@mapNotNull null
                // A book downloaded since the answer: the article is found again by the id its service uses.
                val id = cit.articleId ?: cit.ref.takeIf { it.isNotBlank() }?.let { c.corpus.articleIdForSource(it) }
                    ?: return@mapNotNull null
                val index = cit.paragraph ?: TextLocator.locate(c.corpus.paragraphTexts(id), cit.excerpt)
                val text = index?.let { c.corpus.passageText(id, it) }
                key to Found(id, index, text?.first, text?.second)
            }
            if (found.isNotEmpty()) passages.update { it + found }
        }
    }

    /**
     * Looks a source up again, now, as the user opens its card: they may have just downloaded the
     * book it stands in, and a lookup that found nothing is not tried again by itself.
     */
    fun recheck(citation: Citation) {
        val key = citation.key ?: return
        synchronized(looked) { looked.remove(key) }
        lookUp(listOf(citation))
    }

    val categories: StateFlow<Map<String, Category>> = c.agenda.categories()
        .map { list -> list.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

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

    /** What stood in the box before a line was taken up to be put right, given back if the change is let go. */
    private var beforeEdit: Pair<Quote?, List<Attachment>>? = null

    /** Takes the user's line [m] up again into the box: its passage and copies of what it brought, staged anew. */
    fun beginEdit(m: MessageUi) {
        if (beforeEdit == null) beforeEdit = _quote.value to _staged.value
        _staged.value.filter { a -> beforeEdit?.second?.contains(a) != true }.forEach(c.attachments::drop)
        _quote.value = m.quote
        _staged.value = c.attachments.restage(m.attachments)
    }

    /** The change let go: the box holds what it held before, and the copies staged for it go. */
    fun cancelEdit() {
        val (q, kept) = beforeEdit ?: return
        _staged.value.filter { it !in kept }.forEach(c.attachments::drop)
        _quote.value = q
        _staged.value = kept
        beforeEdit = null
    }

    /**
     * [replacing]: the user's line being put right. It and everything after it go from the
     * conversation in the same step as the new line is sent, so the answer is written afresh.
     */
    /**
     * [onNotSent]: nothing was sent, with the words handed back for the box. Only the race now:
     * a run that began in the moment between the check and the send. Words sent while 蓮寶 works
     * are no longer handed back — they stop it where it is and go next ([AssistantEngine.interrupt]).
     */
    fun send(text: String, defaultQuestion: String, replacing: String? = null, onNotSent: (String) -> Unit = {}) {
        val replaced = replacing?.let { r -> messages.value.firstOrNull { it.id == r } }?.takeIf { it.id == editableLine(messages.value) }
        beforeEdit = null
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
            // Still writing an answer or carrying out a tool: these words stop it there and go next,
            // rather than coming back to the box for the user to stop it by hand and send again.
            val cutting = _agent.value == Agent.Lotus && _thread.value?.let { c.assistant.isRunning(it) } == true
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
            if (replaced != null) {
                val gone = messages.value.dropWhile { it.id != replaced.id }.map { it.id }
                if (speaking.value in gone) stopReading()
                withContext(NonCancellable) { c.database.chat().deleteFrom(id, replaced.at) }
            }
            if (_agent.value == Agent.Lotus) {
                // 蓮寶 reads the passage as part of the message, and sees what was attached.
                val about = q?.let { "關於《${it.title}》這一段：「${it.text}」\n\n" }
                val words = about.orEmpty() + question
                if (cutting) c.assistant.interrupt(id, words, staged)
                else if (!c.assistant.send(id, words, staged)) {
                    // A run began in the moment between: put back what was taken out of the box.
                    _quote.value = q
                    _staged.value = staged
                    onNotSent(text)
                }
            } else {
                c.chat.send(id, _agent.value, question, q)
            }
        }
    }

    /** The user's answer to one of 蓮寶's cards. */
    fun respond(callId: String, accept: Boolean) {
        _thread.value?.let { c.assistant.respond(it, callId, accept) }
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

    /**
     * 繼續 under an answer the model's length ceiling cut off: it writes on from where it stopped.
     * Only the newest, as the words go on under it; only 蓮寶, whose rounds the engine keeps.
     */
    fun carryOn(answerId: String) {
        val list = messages.value
        if (list.lastOrNull()?.id != answerId || !list.last().cut) return
        val id = _thread.value ?: return
        if (_agent.value == Agent.Lotus) c.assistant.carryOn(id)
    }

    /** Who is reading an answer aloud, by its message id. */
    val speaking: StateFlow<String?> = c.speaker.speaking

    fun readAloud(m: MessageUi) {
        c.speaker.toggle(m.id, AnswerFormat.spoken(m.text))
    }

    fun stopReading() = c.speaker.stop()

    /**
     * 回報: one answer sent to the project as a problem (never shown in 蓮友園地), its words and the user's line, with the
     * version, Android's and the phone's model, as the dialog says; nothing else of the conversation goes. True once
     * the service has it.
     */
    suspend fun report(m: MessageUi, note: String): Boolean {
        val words = AnswerFormat.plain(m.text, m.citations).trim()
        if (words.isEmpty()) return false
        val about = org.foyue.lotus.assistant.FeedbackAbout(
            org.foyue.lotus.BuildConfig.VERSION_NAME, "Android ${android.os.Build.VERSION.RELEASE}",
            "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim(),
        )
        // For the project's own reading on admin.html: which agent wrote it, then the user's line; the answer as its log.
        val text = "【回報回答 · ${agent.value.id}】" + note.trim().takeIf { it.isNotEmpty() }?.let { "\n$it" }.orEmpty()
        return try {
            c.service.feedback("bug", text, "", log = words.take(REPORT_WORDS_MAX), about = about, open = false)
            true
        } catch (e: org.foyue.lotus.ask.AskFailure) {
            false
        }
    }

    /**
     * Keeps an answer as a reading note, linked to the first passage it quoted
     * exactly, so the note opens there; the answer's own words stay as they were.
     */
    fun saveNote(m: MessageUi, onSaved: () -> Unit) {
        val words = AnswerFormat.plain(m.text, m.citations).trim()
        if (words.isEmpty()) return
        viewModelScope.launch {
            // Kept among the user's own notes, it says whose words these are, as a shared picture does:
            // what the AI put together is never left to read as the user's own, or as the text itself.
            val body = words + "\n\n" + c.appContext.getString(R.string.chat_shared_from, agentName())
            // The first passage the answer points at, not merely the first one looked up.
            val order = AnswerFormat.cited(m.text).mapNotNull { n -> m.citations.firstOrNull { it.n == n } }
            val cite = (order + m.citations).firstOrNull { it.exact && it.articleId != null && it.paragraph != null }
            val article = cite?.articleId?.let { c.corpus.article(it) }
            val passage = article?.paragraphs?.firstOrNull { it.index == cite.paragraph }
            var note = c.agenda.create(RecordType.Note, c.time.today()).copy(body = body)
            if (article != null && passage != null) {
                note = note.copy(
                    refArticle = article.id,
                    refParagraph = passage.index,
                    refTitle = article.title,
                    refQuote = Clip.to(passage.orig, EXCERPT_CHARS),
                    refHash = article.contentHash,
                )
            }
            withContext(NonCancellable) { c.agenda.save(note) }
            onSaved()
        }
    }

    /** The agent's name as it is written off screen, in the interface's own script. */
    private suspend fun agentName(): String {
        val name = when (val n = c.agents.of(_agent.value).name) {
            is Label.Res -> c.appContext.getString(n.id)
            is Label.Plain -> n.text
        }
        return c.interfaceScript()(name)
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
    val quotaNotice: StateFlow<Quota?> = combine(c.service.quota, c.settings.quotaNoticeDismissed, _agent) { q, dismissed, a ->
        q?.takeIf { a == Agent.Lotus && it.nearlyUsed && dismissed != c.time.today().toString() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Whether 蓮寶's credits have run out on the project's service: asking again will not help, so
     * the shop is the way on.
     */
    val outOfCredits: StateFlow<Boolean> = combine(c.service.quota, _agent) { q, a ->
        a == Agent.Lotus && q?.usedUp == true
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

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

/** How much of a reported answer goes with it: within what the service keeps of a message's log (16,000). */
private const val REPORT_WORDS_MAX = 15_000
