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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.corpus.ArticleEntry
import org.foyue.lotus.corpus.BookInfo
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
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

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

    init {
        viewModelScope.launch {
            val book = c.corpus.book(bookId)
            if (book == null) _missing.value = true
            else _contents.value = Contents(book, c.corpus.contents(bookId))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookScreen(bookId: String, onOpen: (Route) -> Unit, onBack: () -> Unit) {
    val vm = lotusViewModel(key = "book-$bookId") { BookViewModel(it, bookId) }
    val contents by vm.contents.collectAsStateWithLifecycle()
    val missing by vm.missing.collectAsStateWithLifecycle()
    val read by vm.read.collectAsStateWithLifecycle()
    val notes by vm.notes.collectAsStateWithLifecycle()
    val script = LocalScript.current
    var showNotes by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        // The book's own agent, if one reads it: a new chat that answers only from these texts.
        val agents by LocalAppContainer.current.agents.all.collectAsStateWithLifecycle()
        val reader = contents?.book?.collectionId?.let { id -> agents.firstOrNull { it.service != null && id in it.collections } }
        // The title is the page's own heading below, so the bar carries only its actions.
        TopBar(title = "", onBack = onBack) {
            if (notes.isNotEmpty()) {
                TipIconButton(LotusIcons.Highlight, stringResource(R.string.book_marks), onClick = { showNotes = true })
            }
            if (reader != null) {
                TipIconButton(LotusIcons.MessageCircle, stringResource(R.string.book_ask), onClick = { onOpen(Route.Chat(null, reader.agent)) })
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
                        Image(painterResource(coverOf(c.book.collectionId)), contentDescription = null, modifier = Modifier.size(72.dp))
                        Spacer(Modifier.height(14.dp))
                        Text(
                            script(c.book.title),
                            style = MaterialTheme.typography.headlineSmall.copy(letterSpacing = 0.08.em),
                            fontFamily = ReadingFont,
                            textAlign = TextAlign.Center,
                        )
                        val sub = listOf(script(c.book.subtitle), stringResource(R.string.shelf_articles, c.book.articleCount))
                            .filter { it.isNotBlank() }.joinToString(" · ")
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
private fun BookNotesSheet(
    book: BookInfo,
    titles: Map<String, String>,
    notes: List<Record>,
    onOpen: (Record) -> Unit,
    onDismiss: () -> Unit,
) {
    val script = LocalScript.current
    val context = LocalContext.current
    val heading = stringResource(R.string.book_marks)
    val notePrefix = stringResource(R.string.book_marks_note)
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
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
                        Modifier.fillMaxWidth().clickable { onOpen(n) }.padding(horizontal = 24.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            script(n.refQuote.orEmpty()),
                            style = MaterialTheme.typography.bodyLarge,
                            fontFamily = ReadingFont,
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
        Row(Modifier.padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(
                painterResource(R.drawable.ornament_juan),
                contentDescription = null,
                colorFilter = ColorFilter.tint(Lotus.colors.inkFaint),
                modifier = Modifier.size(14.dp),
            )
            Text(
                text,
                style = MaterialTheme.typography.titleSmall.copy(letterSpacing = 0.06.em),
                fontFamily = ReadingFont,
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

@Composable
private fun EntryRow(entry: ArticleEntry, isRead: Boolean, onClick: () -> Unit) {
    val script = LocalScript.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.padding(top = 9.dp).size(6.dp).clip(CircleShape).background(if (isRead) Lotus.colors.accent else Lotus.colors.hairline))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(script(entry.title), style = MaterialTheme.typography.bodyLarge, fontFamily = ReadingFont, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (entry.summary.isNotBlank()) {
                Text(script(entry.summary), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
