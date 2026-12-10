package org.foyue.lotus.feature.reader

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.share.Poster
import org.foyue.lotus.share.PosterBody
import org.foyue.lotus.share.PosterSheet
import org.foyue.lotus.share.Shared
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.core.ScriptDisplay
import org.foyue.lotus.corpus.CorpusStore
import org.foyue.lotus.corpus.ArticleEntry
import org.foyue.lotus.corpus.BookInfo
import org.foyue.lotus.data.Bookmark
import org.foyue.lotus.data.Record
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.Loading
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.Message
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.drawLeftRule
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.theme.LocalReadingFace
import org.foyue.lotus.ui.theme.Lotus

class BookViewModel(private val c: AppContainer, private val bookId: String) : ViewModel() {
    data class Contents(val book: BookInfo, val entries: List<ArticleEntry>)

    private val _contents = MutableStateFlow<Contents?>(null)
    val contents: StateFlow<Contents?> = _contents.asStateFlow()
    private val _missing = MutableStateFlow(false)
    val missing: StateFlow<Boolean> = _missing.asStateFlow()

    val read: StateFlow<Set<String>> = c.database.reading().readArticleIds()
        .map { it.toHashSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** The reader's 劃線s and notes in this book, in the book's order. */
    val notes: StateFlow<List<Record>> = combine(c.agenda.allNotes(), _contents) { all, contents ->
        val order = contents?.entries?.withIndex()?.associate { (i, e) -> e.id to i } ?: return@combine emptyList()
        all.filter { it.refArticle in order }.sortedWith(
            compareBy<Record>({ order[it.refArticle] }, { it.refParagraph ?: 0 }, { PassageMark.decode(it.data)?.fromOffset ?: 0 }),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The reader's bookmarks in this book, in the book's order. */
    val bookmarks: StateFlow<List<Bookmark>> = combine(c.settings.bookmarks, _contents) { all, contents ->
        val order = contents?.entries?.withIndex()?.associate { (i, e) -> e.id to i } ?: return@combine emptyList()
        all.filter { it.articleId in order }.sortedWith(compareBy({ order[it.articleId] }, { it.paragraph }))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _reciteStart = MutableStateFlow<String?>(null)

    /** For one of the 淨土五經: the article that is the sutra itself, to open for 讀誦. */
    val reciteStart: StateFlow<String?> = _reciteStart.asStateFlow()

    fun removeBookmark(b: Bookmark) {
        c.appScope.launch { c.settings.removeBookmark(b) }
    }

    init {
        viewModelScope.launch {
            val book = c.corpus.book(bookId)
            if (book == null) {
                _missing.value = true
                return@launch
            }
            val entries = c.corpus.contents(bookId)
            _contents.value = Contents(book, entries)
            if (book.collectionId == SUTRAS) {
                val toS = c.script.toSimplified()
                _reciteStart.value = entries.firstOrNull { recitedPractice(it.title, null, listOf(book.title)) { t -> toS.convert(t) } != null }?.id
            }
        }
    }

    private companion object {
        /** The 淨土五經's set, whose books open for 讀誦 from their page. */
        const val SUTRAS = "jing"
    }
}

/** A book of the user's own keeps its own letters here too; see [org.foyue.lotus.feature.reader.ReaderScreen]. */
@Composable
fun BookScreen(bookId: String, onOpen: (Route) -> Unit, onBack: () -> Unit) {
    val corpus = LocalAppContainer.current.corpus
    val own by produceState(false, bookId) {
        value = runCatching { corpus.book(bookId)?.collectionId == CorpusStore.OWN }.getOrDefault(false)
    }
    CompositionLocalProvider(LocalScript provides if (own) ScriptDisplay.Source else LocalScript.current) {
        BookPage(bookId, onOpen, onBack)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookPage(bookId: String, onOpen: (Route) -> Unit, onBack: () -> Unit) {
    val vm = lotusViewModel(key = "book-$bookId") { BookViewModel(it, bookId) }
    val contents by vm.contents.collectAsStateWithLifecycle()
    val missing by vm.missing.collectAsStateWithLifecycle()
    val read by vm.read.collectAsStateWithLifecycle()
    val notes by vm.notes.collectAsStateWithLifecycle()
    val bookmarks by vm.bookmarks.collectAsStateWithLifecycle()
    val reciteStart by vm.reciteStart.collectAsStateWithLifecycle()
    val script = LocalScript.current
    var showNotes by remember { mutableStateOf(false) }
    var poster by remember { mutableStateOf<Poster?>(null) }
    val scope = rememberCoroutineScope()
    val corpus = LocalAppContainer.current.corpus
    poster?.let { PosterSheet(it, onDismiss = { poster = null }) }

    Column(Modifier.fillMaxSize()) {
        // The book's own agent, if one reads it: a new chat that answers only from these texts.
        val agents by LocalAppContainer.current.agents.all.collectAsStateWithLifecycle()
        val reader = contents?.book?.collectionId?.let { id -> agents.firstOrNull { it.service != null && id in it.collections } }
        // The title is the page's own heading below, so the bar carries only its actions.
        TopBar(title = "", onBack = onBack) {
            reciteStart?.let { id ->
                TipIconButton(LotusIcons.Book, stringResource(R.string.reader_recite), onClick = { onOpen(Route.Reader(id, recite = true)) })
            }
            if (notes.isNotEmpty() || bookmarks.isNotEmpty()) {
                TipIconButton(LotusIcons.Highlight, stringResource(R.string.book_marks), onClick = { showNotes = true })
            }
            if (reader != null) {
                TipIconButton(LotusIcons.MessageCircle, stringResource(R.string.book_ask), onClick = { onOpen(Route.Chat(null, reader.agent)) })
            }
            // The book as a poster, its QR code leading to its contents on the site; a book of the user's own is no one else's.
            contents?.book?.takeIf { it.collectionId != "mine" }?.let { book ->
                TipIconButton(LotusIcons.Share, stringResource(R.string.share), onClick = {
                    scope.launch {
                        val set = corpus.shelf().collections.firstOrNull { it.id == book.collectionId }?.title
                        poster = Poster(
                            PosterBody.Book(book.collectionId, script(book.title), script(book.subtitle), set?.let(script::invoke), book.articleCount),
                            Shared.Book(book.id),
                        )
                    }
                })
            }
        }
        val c = contents
        when {
            missing -> Message(stringResource(R.string.not_found))
            c == null -> Loading()
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    // The book opens on its title page: its picture, its name, what it holds, and a fine rule.
                    Column(
                        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BookCover(c.book.collectionId, script(c.book.title), Modifier.width(96.dp))
                        Spacer(Modifier.height(14.dp))
                        Text(
                            script(c.book.title),
                            style = MaterialTheme.typography.headlineSmall.copy(letterSpacing = 0.08.em),
                            fontFamily = LocalReadingFace.current,
                            textAlign = TextAlign.Center,
                        )
                        val sub = bookLine(script(c.book.subtitle), c.book.articleCount, stringResource(R.string.shelf_articles, c.book.articleCount))
                        Spacer(Modifier.height(6.dp))
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(18.dp))
                        Image(
                            painterResource(R.drawable.ornament_rule),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(Lotus.colors.inkFaint.copy(alpha = 0.7f)),
                            contentScale = ContentScale.FillHeight,
                            modifier = Modifier.height(14.dp),
                        )
                    }
                }
                var lastPart: String? = null
                var lastChapter: String? = null
                val bare = untitledParts(c.entries)
                c.entries.forEach { e ->
                    if (e.part in bare) {
                        // The part is its one article: the header opens it, and no row repeats it.
                        stickyHeader(key = "p-${e.sort}") { PartHeader(script(e.part), onClick = { onOpen(Route.Reader(e.id)) }) }
                        lastPart = e.part
                        lastChapter = null
                        subheadRows(e, script, onOpen)
                        return@forEach
                    }
                    if (e.part.isNotBlank() && e.part != lastPart) {
                        stickyHeader(key = "p-${e.sort}") { PartHeader(script(e.part)) }
                        lastChapter = null
                    }
                    if (e.chapter.isNotBlank() && e.chapter != lastChapter) {
                        item(key = "c-${e.sort}") { ChapterHeader(script(e.chapter)) }
                    }
                    lastPart = e.part
                    lastChapter = e.chapter
                    item(key = e.id) {
                        EntryRow(e, isRead = e.id in read, onClick = { onOpen(Route.Reader(e.id)) })
                    }
                    subheadRows(e, script, onOpen)
                }
                item { Spacer(Modifier.navigationBarsPadding()) }
            }
        }
    }

    val c = contents
    if (showNotes && c != null) {
        BookNotesSheet(
            book = c.book,
            titles = c.entries.associate { it.id to it.title },
            notes = notes,
            bookmarks = bookmarks,
            onOpenBookmark = { b ->
                showNotes = false
                onOpen(Route.Reader(b.articleId, b.paragraph))
            },
            onRemoveBookmark = vm::removeBookmark,
            onOpen = { n ->
                showNotes = false
                n.refArticle?.let { onOpen(Route.Reader(it, n.refParagraph)) }
            },
            onDismiss = { showNotes = false },
        )
    }
}

/**
 * Every 劃線 and note in one book, in the book's order, each opening its passage.
 * The whole list can be sent on as plain text.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookNotesSheet(
    book: BookInfo,
    titles: Map<String, String>,
    notes: List<Record>,
    bookmarks: List<Bookmark>,
    onOpenBookmark: (Bookmark) -> Unit,
    onRemoveBookmark: (Bookmark) -> Unit,
    onOpen: (Record) -> Unit,
    onDismiss: () -> Unit,
) {
    val script = LocalScript.current
    val context = LocalContext.current
    val heading = stringResource(R.string.book_marks)
    val notePrefix = stringResource(R.string.book_marks_note)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(heading, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TipIconButton(LotusIcons.Share, stringResource(R.string.book_marks_export), onClick = {
                val text = buildString {
                    append("《${script(book.title)}》$heading\n")
                    notes.groupBy { it.refArticle }.forEach { (id, group) ->
                        append("\n〈${script(titles[id] ?: group.first().refTitle.orEmpty())}〉\n")
                        group.forEach { n ->
                            append("「${script(n.refQuote.orEmpty())}」\n")
                            if (n.body.isNotBlank()) append("$notePrefix${n.body}\n")
                        }
                    }
                }
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
            })
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            if (bookmarks.isNotEmpty()) {
                item(key = "bookmarks") {
                    Text(
                        stringResource(R.string.book_bookmarks),
                        style = MaterialTheme.typography.titleSmall,
                        color = Lotus.colors.inkSoft,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp),
                    )
                }
                items(bookmarks, key = { "b-${it.articleId}-${it.paragraph}" }) { b ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpenBookmark(b) }.padding(start = 24.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(LotusIcons.BookmarkFilled, null, tint = Lotus.colors.inkSoft)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(script(titles[b.articleId] ?: b.title), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(script(b.words), style = MaterialTheme.typography.bodyMedium, fontFamily = LocalReadingFace.current, color = Lotus.colors.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TipIconButton(LotusIcons.Close, stringResource(R.string.reader_bookmark_remove), onClick = { onRemoveBookmark(b) }, tint = Lotus.colors.inkFaint)
                    }
                }
            }
            notes.groupBy { it.refArticle }.forEach { (id, group) ->
                item(key = "t-$id") {
                    Text(
                        script(titles[id] ?: group.first().refTitle.orEmpty()),
                        style = MaterialTheme.typography.titleSmall,
                        color = Lotus.colors.inkSoft,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp),
                    )
                }
                items(group, key = { it.id }) { n ->
                    Column(
                        Modifier.fillMaxWidth().clickable { onOpen(n) }.heightIn(min = 48.dp).padding(horizontal = 24.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            script(n.refQuote.orEmpty()),
                            style = MaterialTheme.typography.bodyLarge,
                            fontFamily = LocalReadingFace.current,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.drawLeftRule(if (n.data != null) Lotus.colors.gold else Lotus.colors.hairline).padding(start = 12.dp),
                        )
                        if (n.body.isNotBlank()) {
                            Text(n.body, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft, modifier = Modifier.padding(start = 14.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Parts holding a single article of the same name, as 嘉言錄's 「一、讚淨土超勝」: the header
 * and the article would say the same thing twice, so the header stands for both.
 */
fun untitledParts(entries: List<ArticleEntry>): Set<String> =
    entries.groupBy { it.part }
        .filter { (part, list) -> part.isNotBlank() && list.size == 1 && list[0].title.trim() == part.trim() }
        .keys

@Composable
private fun PartHeader(text: String, onClick: (() -> Unit)? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        // A part (卷) of the book: a small 藻井 lotus before its name, in the reading face.
        Row(Modifier.heightIn(min = 48.dp).padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(
                painterResource(R.drawable.ornament_juan),
                contentDescription = null,
                colorFilter = ColorFilter.tint(Lotus.colors.inkFaint),
                modifier = Modifier.size(16.dp),
            )
            Text(
                text,
                style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 0.04.em),
                fontFamily = LocalReadingFace.current,
                color = Lotus.colors.ink,
                modifier = Modifier.weight(1f).padding(start = 10.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
            )
            // A header that is itself the article leads on, as a row of the settings list does.
            if (onClick != null) Icon(LotusIcons.ChevronRight, null, tint = Lotus.colors.inkFaint, modifier = Modifier.padding(end = 16.dp).size(20.dp))
        }
        Hairline()
    }
}

@Composable
private fun ChapterHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = Lotus.colors.inkSoft,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp),
    )
}

/** The topics one long article is divided into (嘉言錄's 釋普通疑惑), under it and set in, each opening at its place. */
private fun LazyListScope.subheadRows(e: ArticleEntry, script: ScriptDisplay, onOpen: (Route) -> Unit) {
    e.subheads.forEach { sh ->
        item(key = "${e.id}#${sh.paragraph}") {
            Text(
                script(sh.title),
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = LocalReadingFace.current,
                color = Lotus.colors.inkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(Route.Reader(e.id, sh.paragraph)) }
                    .heightIn(min = 48.dp)
                    .wrapContentHeight(Alignment.CenterVertically)
                    .padding(start = 38.dp, end = 20.dp),
            )
        }
    }
}

@Composable
private fun EntryRow(entry: ArticleEntry, isRead: Boolean, onClick: () -> Unit) {
    val script = LocalScript.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            // One line of title is a whole 48dp place to tap, as every row is.
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.padding(top = 9.dp).size(6.dp).clip(CircleShape).background(if (isRead) Lotus.colors.accent else Lotus.colors.hairline))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(script(entry.title), style = MaterialTheme.typography.bodyLarge, fontFamily = LocalReadingFace.current, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (entry.summary.isNotBlank()) {
                Text(script(entry.summary), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
