package org.foyue.lotus.feature.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.foyue.lotus.AppContainer
import org.foyue.lotus.core.Clip
import org.foyue.lotus.core.today
import org.foyue.lotus.corpus.Article
import org.foyue.lotus.corpus.ArticleEntry
import org.foyue.lotus.data.Bookmark
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.data.ReaderFont
import org.foyue.lotus.data.ReaderInk
import org.foyue.lotus.data.ReaderMargin
import org.foyue.lotus.data.ReaderPaper
import org.foyue.lotus.data.ReaderSettings
import org.foyue.lotus.data.ReadingMode
import org.foyue.lotus.data.ReadingPosition
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.ScriptMode

/** What a note is written on: a paragraph, or a run of words in it ([span], in source offsets). */
data class NoteTarget(val paragraph: Int, val quote: String, val span: Span? = null)

sealed interface ReaderState {
    data object Loading : ReaderState
    data object Missing : ReaderState

    /**
     * [startParagraph]/[startOffset] are where to open; [highlight] marks a paragraph
     * the user jumped to (from search or a citation) so it can be shown briefly.
     */
    data class Ready(
        val article: Article,
        val startParagraph: Int,
        val startOffset: Int,
        val highlight: Int?,
    ) : ReaderState
}

/** How long an article stays open before it counts as read that day: past a mistaken tap, short of a short passage. */
internal const val READ_AFTER_MS = 15_000L

class ReaderViewModel(
    private val c: AppContainer,
    private val articleId: String,
    private val jumpTo: Int?,
) : ViewModel() {
    private val _state = MutableStateFlow<ReaderState>(ReaderState.Loading)
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    val settings: StateFlow<ReaderSettings> =
        c.settings.reader.stateIn(viewModelScope, SharingStarted.Eagerly, ReaderSettings())
    val script: StateFlow<ScriptMode> = c.settings.script.stateIn(viewModelScope, SharingStarted.Eagerly, ScriptMode.Source)

    /** The reader's own notes on this article, by paragraph. */
    val notes: StateFlow<Map<Int, List<Record>>> = c.agenda.notesFor(articleId)
        .map { list -> list.groupBy { it.refParagraph ?: 0 } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _contents = MutableStateFlow<List<ArticleEntry>>(emptyList())

    /** The book this article stands in, for the 目錄 the page itself opens; read once the article is. */
    val contents: StateFlow<List<ArticleEntry>> = _contents.asStateFlow()

    /** The paragraphs of this article that carry a bookmark. */
    val bookmarks: StateFlow<Set<Int>> = c.settings.bookmarks
        .map { list -> list.filter { it.articleId == articleId }.map { it.paragraph }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /**
     * Every 劃線 and note of this whole book, in the book's order, and the bookmarks with them: what
     * one has marked is looked for while reading, not only from the book's page.
     */
    val bookNotes: StateFlow<List<Record>> = combine(c.agenda.allNotes(), _contents) { all, entries ->
        val order = entries.withIndex().associate { (i, e) -> e.id to i }
        if (order.isEmpty()) return@combine emptyList()
        all.filter { it.refArticle in order }.sortedWith(
            compareBy<Record>({ order[it.refArticle] }, { it.refParagraph ?: 0 }, { PassageMark.decode(it.data)?.fromOffset ?: 0 }),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val bookBookmarks: StateFlow<List<Bookmark>> = combine(c.settings.bookmarks, _contents) { all, entries ->
        val order = entries.withIndex().associate { (i, e) -> e.id to i }
        if (order.isEmpty()) return@combine emptyList()
        all.filter { it.articleId in order }.sortedWith(compareBy({ order[it.articleId] }, { it.paragraph }))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun removeBookmark(b: Bookmark) {
        c.appScope.launch { c.settings.removeBookmark(b) }
    }

    private val _recited = MutableStateFlow<String?>(null)

    /** In 讀誦: the user's own 功課 this article finishes, for its end to offer 記一遍; null for none. */
    val recited: StateFlow<String?> = _recited.asStateFlow()

    private val _counted = MutableStateFlow(false)

    /** While the one 遍 is being written: the word is not tappable again until it is answered. */
    private val _counting = MutableStateFlow(false)
    val counting: StateFlow<Boolean> = _counting.asStateFlow()

    /** Whether 記一遍 was tapped on this page, so it is not offered twice. */
    val counted: StateFlow<Boolean> = _counted.asStateFlow()

    init {
        viewModelScope.launch {
            val article = c.corpus.article(articleId)
            if (article == null) {
                _state.value = ReaderState.Missing
                return@launch
            }
            c.appScope.launch { _contents.value = runCatching { c.corpus.contents(article.book.id) }.getOrDefault(emptyList()) }
            // Read, not merely opened: the day's reading in the journal, and 打卡, hold an article once it has stayed open
            // a little while, so that one opened by mistake and left at once is not said to have been read.
            val now = c.time.now()
            viewModelScope.launch {
                kotlinx.coroutines.delay(READ_AFTER_MS)
                c.appScope.launch { c.database.reading().logRead(now.toLocalDate().toString(), articleId, now.toInstant().toEpochMilli()) }
            }
            val last = article.paragraphs.lastIndex.coerceAtLeast(0)
            _state.value = if (jumpTo != null) {
                ReaderState.Ready(article, jumpTo.coerceIn(0, last), 0, jumpTo)
            } else {
                val saved = c.database.reading().get(articleId)
                when {
                    saved == null -> ReaderState.Ready(article, 0, 0, null)
                    // Same text as when the position was saved: restore exactly.
                    saved.contentHash == article.contentHash ->
                        ReaderState.Ready(article, saved.paragraph.coerceIn(0, last), saved.offset, null)
                    // The text changed underneath: the paragraph start is the honest fallback.
                    else -> ReaderState.Ready(article, saved.paragraph.coerceIn(0, last), 0, null)
                }
            }
        }
    }

    /** Looks up, once the article is open, which 功課 of the user's own its reading finishes. */
    fun findRecited() {
        val ready = _state.value as? ReaderState.Ready ?: return
        viewModelScope.launch {
            val next = ready.article.nextId?.let { c.corpus.titles(listOf(it))[it]?.first }
            val toS = c.script.toSimplified()
            c.settings.counter.collect { s ->
                // The titles are matched against the 功課's names; what is kept is the 功課 itself.
                val own = s.own.filter { s.unitOf(it) == PracticeUnit.Bian }.associateBy { s.nameOf(it) }
                val name = recitedPractice(ready.article.title, next, own.keys.toList()) { toS.convert(it) }
                _recited.value = name?.let { own[it] }
            }
        }
    }

    /**
     * 記一遍: one 遍 of [practice], through the counter like any other. The page says it is counted
     * only once the number is written; a write that failed leaves the word there to tap again,
     * and a second tap then adds one 遍, never two.
     */
    fun countOnce(practice: String) {
        if (_counted.value || _counting.value) return
        _counting.value = true
        c.appScope.launch {
            try {
                _counted.value = c.counter.reciteAndWait(practice, 1)
            } finally {
                _counting.value = false
            }
        }
    }

    /** A bookmark at [paragraph], or taken away if there is one. */
    fun toggleBookmark(paragraph: Int) {
        val ready = _state.value as? ReaderState.Ready ?: return
        val words = ready.article.paragraphs.getOrNull(paragraph)?.orig.orEmpty().take(BOOKMARK_WORDS)
        val mark = Bookmark(articleId, paragraph, ready.article.title, words, System.currentTimeMillis())
        c.appScope.launch { c.settings.toggleBookmark(mark) }
    }

    fun setMargin(margin: ReaderMargin) {
        viewModelScope.launch { c.settings.setReaderMargin(margin) }
    }

    /** Saved in the app scope so the last position survives leaving the screen. */
    fun savePosition(paragraph: Int, offset: Int) {
        val ready = _state.value as? ReaderState.Ready ?: return
        val position = ReadingPosition(
            articleId = articleId,
            paragraph = paragraph,
            offset = offset,
            contentHash = ready.article.contentHash,
            updatedAt = System.currentTimeMillis(),
        )
        c.appScope.launch { c.database.reading().save(position) }
    }

    fun setMode(mode: ReadingMode) {
        viewModelScope.launch { c.settings.setReadingMode(mode) }
    }

    fun setPaper(paper: ReaderPaper) {
        viewModelScope.launch { c.settings.setReaderPaper(paper) }
    }

    fun setFontSize(size: Int) {
        viewModelScope.launch { c.settings.setFontSize(size) }
    }

    /** 讀誦's size is its own, so reciting large leaves every other page as it was. */
    fun setReciteSize(size: Int) {
        viewModelScope.launch { c.settings.setReciteSize(size) }
    }

    fun setFont(font: ReaderFont) {
        viewModelScope.launch { c.settings.setReaderFont(font) }
    }

    fun setInk(ink: ReaderInk) {
        viewModelScope.launch { c.settings.setReaderInk(ink) }
    }

    fun setSpeakRate(rate: Float) {
        viewModelScope.launch { c.settings.setSpeakRate(rate) }
    }

    fun setLineSpacing(spacing: Float) {
        viewModelScope.launch { c.settings.setLineSpacing(spacing) }
    }

    fun setScript(mode: ScriptMode) {
        viewModelScope.launch { c.settings.setScript(mode) }
    }

    /**
     * Writes a new note on [target], or new text for [existing], then calls [onSaved].
     * The passage is kept with the note in its source script.
     */
    fun saveNote(target: NoteTarget, existing: Record?, text: String, onSaved: () -> Unit) {
        val body = text.trim()
        if (body.isEmpty()) return
        val note = existing?.copy(body = body) ?: newNote(target)?.copy(body = body) ?: return
        viewModelScope.launch {
            withContext(NonCancellable) { c.agenda.save(note) }
            onSaved()
        }
    }

    /** Draws a 劃線 under [span]: a reading note with no words of its own. */
    fun mark(span: Span, quote: String) {
        val note = newNote(NoteTarget(span.from.paragraph, quote, span)) ?: return
        c.appScope.launch { c.agenda.save(note) }
    }

    private fun newNote(target: NoteTarget): Record? {
        val ready = _state.value as? ReaderState.Ready ?: return null
        return c.agenda.create(RecordType.Note, c.time.today()).copy(
            refArticle = articleId,
            refParagraph = target.paragraph,
            refTitle = ready.article.title,
            // A marked run keeps its words whole, so it can be found again in the text.
            refQuote = if (target.span != null) target.quote else Clip.to(target.quote, EXCERPT_CHARS),
            refHash = ready.article.contentHash,
            data = target.span?.let { PassageMark.of(it).encode() },
        )
    }

    fun deleteNote(note: Record, onDeleted: () -> Unit) {
        viewModelScope.launch {
            withContext(NonCancellable) { c.agenda.delete(note) }
            onDeleted()
        }
    }

    private companion object {
        const val EXCERPT_CHARS = 500
        const val BOOKMARK_WORDS = 40
    }
}
