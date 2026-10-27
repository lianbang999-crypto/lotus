package org.foyue.lotus.feature.reader

import org.foyue.lotus.ui.components.LotusIcons
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.ui.components.PageTitle
import org.foyue.lotus.ui.components.TabTopBar
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.corpus.BookInfo
import org.foyue.lotus.corpus.RemoteBook
import org.foyue.lotus.corpus.Shelf
import org.foyue.lotus.ui.components.Loading
import org.foyue.lotus.ui.components.Message
import org.foyue.lotus.ui.components.SectionHeader
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

data class RecentArticle(val articleId: String, val title: String, val bookTitle: String)

/** Where a book on the shelf is: on the phone, or to be downloaded (again, for a newer version). */
sealed interface BookState {
    /** In the APK or downloaded; [downloaded] ones can be removed again. */
    data class Here(val downloaded: Boolean) : BookState
    data class Available(val book: RemoteBook, val update: Boolean) : BookState
    data class Downloading(val fraction: Float) : BookState
}

data class ShelfBook(val info: BookInfo, val state: BookState)

data class ShelfCollection(val id: String, val title: String, val subtitle: String, val books: List<ShelfBook>)

/**
 * The shelf: every book on the phone, and in each collection the books that can
 * be downloaded. Without the network it shows what is here, and says so.
 */
internal fun shelfOf(
    local: Shelf,
    remote: List<RemoteBook>?,
    versions: Map<String, String>,
    progress: Map<String, Float>,
): List<ShelfCollection> {
    val listed = remote.orEmpty().associateBy { it.id }
    return local.collections.map { col ->
        val here = col.books.map { b ->
            val r = listed[b.id]
            val state = when {
                b.id in progress -> BookState.Downloading(progress.getValue(b.id))
                r != null && b.id in versions && versions[b.id] != r.version -> BookState.Available(r, update = true)
                else -> BookState.Here(downloaded = b.id in versions)
            }
            ShelfBook(b, state)
        }
        val ids = col.books.mapTo(HashSet()) { it.id }
        val away = remote.orEmpty().filter { it.collection == col.id && it.id !in ids }.map { r ->
            val info = BookInfo(r.id, r.collection, r.title, r.subtitle, r.articles, r.sort)
            ShelfBook(info, progress[r.id]?.let { BookState.Downloading(it) } ?: BookState.Available(r, update = false))
        }
        ShelfCollection(col.id, col.title, col.subtitle, (here + away).sortedBy { it.info.sort })
    }
}

class ShelfViewModel(private val c: AppContainer) : ViewModel() {
    private val local = MutableStateFlow<Result<Shelf>?>(null)
    private val versions = MutableStateFlow<Map<String, String>>(emptyMap())
    private val remote = MutableStateFlow<List<RemoteBook>?>(null)

    /** True once the list of downloadable books could not be had at all. */
    private val _offline = MutableStateFlow(false)
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    /** A download that failed, by book title, until the screen has said so. */
    private val _failed = MutableStateFlow<String?>(null)
    val failed: StateFlow<String?> = _failed.asStateFlow()

    val shelf: StateFlow<Result<List<ShelfCollection>>?> = combine(local, remote, versions, c.books.progress) { l, r, v, p ->
        l?.map { shelfOf(it, r, v, p) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val recent: StateFlow<List<RecentArticle>> = c.database.reading().recent(3)
        .map { positions ->
            val titles = c.corpus.titles(positions.map { it.articleId })
            positions.mapNotNull { p -> titles[p.articleId]?.let { RecentArticle(p.articleId, it.first, it.second) } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch { refresh() }
        viewModelScope.launch {
            remote.value = c.books.index()
            _offline.value = remote.value == null
        }
    }

    private suspend fun refresh() {
        local.value = runCatching { c.corpus.shelf() }
        versions.value = runCatching { c.corpus.packVersions() }.getOrDefault(emptyMap())
    }

    /** Runs in the app scope: leaving the shelf does not stop a download. */
    fun download(book: RemoteBook) {
        if (book.id in c.books.progress.value) return
        c.appScope.launch {
            runCatching { c.books.install(book) }.onFailure { _failed.value = book.title }
            refresh()
        }
    }

    fun remove(bookId: String) {
        viewModelScope.launch {
            c.corpus.removeBook(bookId)
            refresh()
        }
    }

    fun failureShown() {
        _failed.value = null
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
    val offline by vm.offline.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val failedText = failed?.let { stringResource(R.string.shelf_download_failed, LocalScript.current(it)) }
    LaunchedEffect(failedText) {
        failedText?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            vm.failureShown()
        }
    }

    // The bar stays put; the shelf scrolls under it.
    Column(Modifier.fillMaxSize()) {
        TabTopBar()
        Box(Modifier.weight(1f).fillMaxWidth()) { ShelfBody(shelf, recent, offline, onOpen, vm) }
    }
}

@Composable
private fun ShelfBody(shelf: Result<List<ShelfCollection>>?, recent: List<RecentArticle>, offline: Boolean, onOpen: (Route) -> Unit, vm: ShelfViewModel) {
    when (val s = shelf) {
        null -> Loading()
        else -> s.fold(
            onSuccess = {
                ShelfContent(
                    it, recent, offline, onOpen,
                    onDownload = vm::download,
                    onRemove = vm::remove,
                )
            },
            onFailure = { Message(stringResource(R.string.not_found)) },
        )
    }
}

@Composable
private fun ShelfContent(
    shelf: List<ShelfCollection>,
    recent: List<RecentArticle>,
    offline: Boolean,
    onOpen: (Route) -> Unit,
    onDownload: (RemoteBook) -> Unit,
    onRemove: (String) -> Unit,
) {
    val script = LocalScript.current
    val expanded = rememberSaveable { mutableStateOf(setOf<String>()) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item { PageTitle(stringResource(R.string.shelf_title)) }
        item { SearchPill(onClick = { onOpen(Route.Search) }) }

        if (recent.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.shelf_continue), modifier = Modifier.padding(top = 8.dp)) }
            items(recent, key = { "recent-" + it.articleId }) { r ->
                ContinueRow(r, onClick = { onOpen(Route.Reader(r.articleId)) })
            }
        }

        if (offline) {
            item {
                Text(
                    stringResource(R.string.shelf_offline),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }

        shelf.forEach { collection ->
            item(key = "c-" + collection.id) {
                SectionHeader(script(collection.title), script(collection.subtitle), Modifier.padding(top = 16.dp))
            }
            val open = collection.id in expanded.value || collection.books.size <= COLLAPSE_OVER
            val visible = if (open) collection.books else collection.books.take(COLLAPSED_BOOKS)
            items(visible, key = { "b-" + it.info.id }) { book ->
                BookRow(
                    book,
                    onOpen = { onOpen(Route.Book(book.info.id)) },
                    onDownload = onDownload,
                    onRemove = { onRemove(book.info.id) },
                )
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
        Icon(LotusIcons.Search, contentDescription = null, tint = Lotus.colors.inkFaint)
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

/**
 * A book: tap to open one that is here, or to download one that is not. A
 * downloaded book can be removed again from its long-press menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookRow(book: ShelfBook, onOpen: () -> Unit, onDownload: (RemoteBook) -> Unit, onRemove: () -> Unit) {
    val script = LocalScript.current
    val context = LocalContext.current
    val state = book.state
    var menu by remember { mutableStateOf(false) }
    val title = script(book.info.title)
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .combinedClickable(
                    onClick = {
                        when (state) {
                            is BookState.Here -> onOpen()
                            is BookState.Available -> if (state.update) onOpen() else onDownload(state.book)
                            is BookState.Downloading -> Unit
                        }
                    },
                    onLongClick = if (state == BookState.Here(downloaded = true) || (state is BookState.Available && state.update)) ({ menu = true }) else null,
                )
                .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val here = state is BookState.Here || (state is BookState.Available && state.update)
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = ReadingFont,
                    color = if (here) Lotus.colors.ink else Lotus.colors.inkSoft,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val status = when (state) {
                    is BookState.Here -> null
                    is BookState.Available -> stringResource(
                        if (state.update) R.string.shelf_update_size else R.string.shelf_download_size,
                        Formatter.formatShortFileSize(context, state.book.bytes),
                    )
                    is BookState.Downloading -> stringResource(R.string.shelf_downloading, (state.fraction * 100).toInt())
                }
                val sub = listOf(script(book.info.subtitle), stringResource(R.string.shelf_articles, book.info.articleCount), status.orEmpty())
                    .filter { it.isNotBlank() }
                Text(sub.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1)
            }
            when (state) {
                is BookState.Available -> IconButton(onClick = { onDownload(state.book) }) {
                    Icon(
                        LotusIcons.Download,
                        contentDescription = stringResource(if (state.update) R.string.shelf_update_cd else R.string.shelf_download_cd, title),
                        tint = Lotus.colors.inkSoft,
                    )
                }
                is BookState.Downloading -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { state.fraction },
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = Lotus.colors.accent,
                        trackColor = Lotus.colors.hairline,
                    )
                }
                is BookState.Here -> Unit
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.shelf_remove)) },
                onClick = { menu = false; onRemove() },
            )
        }
    }
}
