package org.foyue.lotus.feature.reader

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import org.foyue.lotus.corpus.BookInfo
import org.foyue.lotus.corpus.CollectionInfo
import org.foyue.lotus.corpus.Shelf
import org.foyue.lotus.ui.components.Loading
import org.foyue.lotus.ui.components.Message
import org.foyue.lotus.ui.components.SectionHeader
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

data class RecentArticle(val articleId: String, val title: String, val bookTitle: String)

class ShelfViewModel(private val c: AppContainer) : ViewModel() {
    private val _shelf = MutableStateFlow<Result<Shelf>?>(null)
    val shelf: StateFlow<Result<Shelf>?> = _shelf.asStateFlow()

    val recent: StateFlow<List<RecentArticle>> = c.database.reading().recent(3)
        .map { positions ->
            val titles = c.corpus.titles(positions.map { it.articleId })
            positions.mapNotNull { p -> titles[p.articleId]?.let { RecentArticle(p.articleId, it.first, it.second) } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch { _shelf.value = runCatching { c.corpus.shelf() } }
    }
}

/** Collections with more books than [COLLAPSE_OVER] start collapsed to [COLLAPSED_BOOKS]. */
private const val COLLAPSE_OVER = 12
private const val COLLAPSED_BOOKS = 8

@Composable
fun ShelfScreen(onOpen: (Route) -> Unit) {
    val vm = lotusViewModel { ShelfViewModel(it) }
    val shelf by vm.shelf.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()

    when (val s = shelf) {
        null -> Loading()
        else -> s.fold(
            onSuccess = { ShelfContent(it, recent, onOpen) },
            onFailure = { Message(stringResource(R.string.not_found)) },
        )
    }
}

@Composable
private fun ShelfContent(shelf: Shelf, recent: List<RecentArticle>, onOpen: (Route) -> Unit) {
    val script = LocalScript.current
    val expanded = rememberSaveable { mutableStateOf(setOf<String>()) }
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Text(
                stringResource(R.string.shelf_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 12.dp),
            )
        }
        item { SearchPill(onClick = { onOpen(Route.Search) }) }

        if (recent.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.shelf_continue), modifier = Modifier.padding(top = 8.dp)) }
            items(recent, key = { "recent-" + it.articleId }) { r ->
                ContinueRow(r, onClick = { onOpen(Route.Reader(r.articleId)) })
            }
        }

        shelf.collections.forEach { collection ->
            item(key = "c-" + collection.id) {
                SectionHeader(script(collection.title), script(collection.subtitle), Modifier.padding(top = 16.dp))
            }
            val open = collection.id in expanded.value || collection.books.size <= COLLAPSE_OVER
            val visible = if (open) collection.books else collection.books.take(COLLAPSED_BOOKS)
            items(visible, key = { "b-" + it.id }) { book ->
                BookRow(book, spine = collection.spineColor(), onClick = { onOpen(Route.Book(book.id)) })
            }
            if (collection.books.size > COLLAPSE_OVER) {
                item(key = "more-" + collection.id) {
                    TextButton(
                        onClick = {
                            expanded.value = if (open) expanded.value - collection.id else expanded.value + collection.id
                        },
                        modifier = Modifier.padding(start = 8.dp),
                    ) {
                        Text(
                            if (open) stringResource(R.string.shelf_show_less)
                            else stringResource(R.string.shelf_show_all, collection.books.size),
                            color = Lotus.colors.accent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionInfo.spineColor(): Color = when (id) {
    "wenchao" -> Lotus.colors.accent
    "jing" -> Lotus.colors.gold
    else -> Lotus.colors.good
}

@Composable
private fun SearchPill(onClick: () -> Unit) {
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = Lotus.colors.inkFaint)
        Text(stringResource(R.string.shelf_search_hint), color = Lotus.colors.inkFaint, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ContinueRow(item: RecentArticle, onClick: () -> Unit) {
    val script = LocalScript.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(Lotus.colors.accent))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(script(item.title), style = MaterialTheme.typography.titleMedium, fontFamily = ReadingFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(script(item.bookTitle), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1)
        }
    }
}

@Composable
private fun BookRow(book: BookInfo, spine: Color, onClick: () -> Unit) {
    val script = LocalScript.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(6.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(spine.copy(alpha = 0.75f)),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(script(book.title), style = MaterialTheme.typography.titleMedium, fontFamily = ReadingFont, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOf(script(book.subtitle), stringResource(R.string.shelf_articles, book.articleCount)).filter { it.isNotBlank() }
            Text(sub.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1)
        }
    }
}
