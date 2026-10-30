package org.foyue.lotus.feature.reader

import org.foyue.lotus.ui.components.LotusIcons

import androidx.compose.material3.Icon

import androidx.compose.material3.IconButton

import org.foyue.lotus.LocalAppContainer

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.corpus.ArticleEntry
import org.foyue.lotus.corpus.BookInfo
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.Loading
import org.foyue.lotus.ui.components.Message
import org.foyue.lotus.ui.components.TopBar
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
    val script = LocalScript.current

    Column(Modifier.fillMaxSize()) {
        // The book's own agent, if one reads it: a new chat that answers only from these texts.
        val agents by LocalAppContainer.current.agents.all.collectAsStateWithLifecycle()
        val reader = contents?.book?.collectionId?.let { id -> agents.firstOrNull { it.service != null && id in it.collections } }
        TopBar(title = script(contents?.book?.title.orEmpty()), onBack = onBack) {
            if (reader != null) {
                IconButton(onClick = { onOpen(Route.Chat(null, reader.agent)) }) {
                    Icon(LotusIcons.MessageCircle, stringResource(R.string.book_ask))
                }
            }
        }
        val c = contents
        when {
            missing -> Message(stringResource(R.string.not_found))
            c == null -> Loading()
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                        Text(script(c.book.title), style = MaterialTheme.typography.headlineSmall, fontFamily = ReadingFont)
                        val sub = listOf(script(c.book.subtitle), stringResource(R.string.shelf_articles, c.book.articleCount))
                            .filter { it.isNotBlank() }.joinToString(" · ")
                        Text(sub, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
                    }
                }
                var lastPart: String? = null
                var lastChapter: String? = null
                c.entries.forEach { e ->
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
}

@Composable
private fun PartHeader(text: String) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            color = Lotus.colors.accent,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        )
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
