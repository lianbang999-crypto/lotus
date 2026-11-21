package org.foyue.lotus.feature.reader

import org.foyue.lotus.ui.components.LotusIcons
import android.text.format.Formatter
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.foyue.lotus.corpus.OwnBookError
import org.foyue.lotus.corpus.OwnBookParser
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import org.foyue.lotus.ui.components.InkRing
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.MenuPress
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberMenuPress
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.foundation.lazy.rememberLazyListState
import org.foyue.lotus.ui.nav.OnTabReselected
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.nav.glideToTop
import org.foyue.lotus.ui.components.PageTitle
import org.foyue.lotus.ui.components.TabTopBar
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalScript
import androidx.compose.material3.AlertDialog
import org.foyue.lotus.corpus.BookInfo
import org.foyue.lotus.corpus.CorpusStore
import org.foyue.lotus.corpus.RemoteBook
import org.foyue.lotus.corpus.Shelf
import org.foyue.lotus.ui.components.Loading
import org.foyue.lotus.ui.components.Message
import org.foyue.lotus.ui.components.SectionHeader
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.theme.LocalDarkTheme
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

data class RecentArticle(val articleId: String, val title: String, val bookTitle: String)

/** Where a book is: on the phone, or to be downloaded (again, for a newer version). */
sealed interface BookState {
    /** In the APK or downloaded; [downloaded] ones can be removed again. */
    data class Here(val downloaded: Boolean) : BookState
    data class Available(val book: RemoteBook, val update: Boolean) : BookState
    data class Downloading(val fraction: Float) : BookState
}

data class ShelfBook(val info: BookInfo, val state: BookState)

data class ShelfCollection(val id: String, val title: String, val subtitle: String, val books: List<ShelfBook>)

/**
 * Whether a set's line says again what the rows under it say: a list of its books' names
 * ("嘉言錄 · 白話精選 · …"), or words a book's title already holds (淨土五經 over 淨土五經
 * (印光大師校訂本)). [same] puts all into one script, as titles and lines may be written in either.
 */
internal fun namesBooks(subtitle: String, titles: List<String>, same: (String) -> String = { it }): Boolean {
    val line = same(subtitle.trim())
    if (line.isEmpty()) return false
    val names = titles.map(same)
    if (names.any { line in it }) return true
    val parts = line.split('·', '、').map { it.trim() }.filter { it.isNotEmpty() }
    return parts.size >= 2 && parts.any { p -> names.any { it.startsWith(p) || p.startsWith(it) } }
}

/** A set without the line, where it only says what the rows under it say. */
internal fun ShelfCollection.withoutListing(same: (String) -> String): ShelfCollection =
    if (namesBooks(subtitle, books.map { it.info.title }, same)) copy(subtitle = "") else this

/**
 * A book's line on its own page: its fuller name and how many articles, unless the name
 * already gives the number (820 問, not 820 問 · 820 篇).
 */
internal fun bookLine(subtitle: String, count: Int, articles: String): String =
    listOfNotNull(subtitle.takeIf { it.isNotBlank() }, articles.takeUnless { count.toString() in subtitle }).joinToString(" · ")

/**
 * The shelf: only the books on the phone. What else may be had waits on the download
 * page, for the reader to go and choose; the shelf does not offer it.
 */
internal fun shelfOf(local: Shelf, versions: Map<String, String>, progress: Map<String, Float>): List<ShelfCollection> =
    local.collections.mapNotNull { col ->
        if (col.books.isEmpty()) return@mapNotNull null
        val books = col.books.map { b ->
            ShelfBook(b, progress[b.id]?.let { BookState.Downloading(it) } ?: BookState.Here(downloaded = b.id in versions))
        }
        ShelfCollection(col.id, col.title, col.subtitle, books)
    }

/**
 * The download page: every book the index lists, by collection, each with where it
 * stands: to download, newer than the one here, coming down, or already here.
 */
internal fun libraryOf(
    local: Shelf,
    remote: List<RemoteBook>,
    versions: Map<String, String>,
    progress: Map<String, Float>,
): List<ShelfCollection> {
    val collections = local.collections.associateBy { it.id }
    return remote.groupBy { it.collection }.map { (id, books) ->
        val col = collections[id]
        val shelfBooks = books.sortedBy { it.sort }.map { r ->
            val state = when {
                r.id in progress -> BookState.Downloading(progress.getValue(r.id))
                r.id !in versions -> BookState.Available(r, update = false)
                versions[r.id] != r.version -> BookState.Available(r, update = true)
                else -> BookState.Here(downloaded = true)
            }
            ShelfBook(BookInfo(r.id, r.collection, r.title, r.subtitle, r.articles, r.sort), state)
        }
        ShelfCollection(id, col?.title ?: id, col?.subtitle.orEmpty(), shelfBooks)
    }.sortedBy { c -> local.collections.indexOfFirst { it.id == c.id }.let { if (it < 0) Int.MAX_VALUE else it } }
}

/** What the download page holds that is not here yet, for the plain line under its entry. */
data class LibraryCount(val notHere: Int, val updates: Int)

class ShelfViewModel(private val c: AppContainer) : ViewModel() {
    private val local = MutableStateFlow<Result<Shelf>?>(null)
    private val versions = MutableStateFlow<Map<String, String>>(emptyMap())
    private val remote = MutableStateFlow<List<RemoteBook>?>(null)

    val shelf: StateFlow<Result<List<ShelfCollection>>?> = combine(local, versions, c.books.progress) { l, v, p ->
        val traditional = c.script.toTraditional()
        l?.map { shelf ->
            shelfOf(shelf, v, p).map { it.withoutListing(traditional::convert) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** How many books the download page has that are not here, or newer; null until the list is had. */
    val library: StateFlow<LibraryCount?> = combine(remote, versions) { r, v ->
        r?.let { books -> LibraryCount(books.count { it.id !in v }, books.count { it.id in v && v[it.id] != it.version }) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Where one is in each book read lately, the latest first: one row a book, a few books at most. */
    val recent: StateFlow<List<RecentArticle>> = c.database.reading().recent(RECENT_LOOK)
        .map { positions ->
            val titles = c.corpus.titles(positions.map { it.articleId })
            positions.mapNotNull { p -> titles[p.articleId]?.let { RecentArticle(p.articleId, it.first, it.second) } }
                .distinctBy { it.bookTitle }
                .take(RECENT_BOOKS)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch { refresh() }
        viewModelScope.launch { remote.value = c.books.index() }
        // A book downloaded or removed on the download page shows here as soon as it is done.
        viewModelScope.launch { c.books.progress.collect { refresh() } }
    }

    private suspend fun refresh() {
        local.value = runCatching { c.corpus.shelf() }
        versions.value = runCatching { c.corpus.packVersions() }.getOrDefault(emptyMap())
    }

    fun remove(bookId: String) {
        viewModelScope.launch {
            c.corpus.removeBook(bookId)
            refresh()
        }
    }

    /** While a book of the user's own is being taken in. */
    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing.asStateFlow()

    /** How the last import ended, until the screen has said so: the new book, or why not. */
    private val _imported = MutableStateFlow<ImportResult?>(null)
    val imported: StateFlow<ImportResult?> = _imported.asStateFlow()

    /**
     * Reads the file the user chose and keeps it as a book of their own. The file is read
     * once, here on the phone, and goes nowhere else.
     */
    fun import(uri: Uri) {
        if (_importing.value) return
        _importing.value = true
        c.appScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val resolver = c.appContext.contentResolver
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
                        if (cur.moveToFirst()) cur.getString(0) else null
                    } ?: uri.lastPathSegment.orEmpty()
                    val bytes = resolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(1 shl 16)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            if (out.size() > MAX_OWN_BYTES) throw OwnBookError(OwnBookError.Kind.Unreadable)
                        }
                        out.toByteArray()
                    } ?: throw OwnBookError(OwnBookError.Kind.Unreadable)
                    OwnBookParser.parse(name, bytes)
                }
            }.mapCatching { book -> ImportResult.Added(c.corpus.addOwnBook(book), book.title, book.chapters.size) }
                .getOrElse { e -> ImportResult.Failed((e as? OwnBookError)?.kind ?: OwnBookError.Kind.Unreadable) }
            refresh()
            _importing.value = false
            _imported.value = result
        }
    }

    fun importShown() {
        _imported.value = null
    }

    private companion object {
        /** A book file larger than this is not taken in (30 MB holds a very long book). */
        const val MAX_OWN_BYTES = 30 shl 20

        /** How many places read lately are looked through, and how many books' rows are shown from them. */
        const val RECENT_LOOK = 60
        const val RECENT_BOOKS = 3
    }
}

sealed interface ImportResult {
    data class Added(val bookId: String, val title: String, val chapters: Int) : ImportResult
    data class Failed(val kind: OwnBookError.Kind) : ImportResult
}

@Composable
fun ShelfScreen(onOpen: (Route) -> Unit) {
    val vm = lotusViewModel { ShelfViewModel(it) }
    val shelf by vm.shelf.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val library by vm.library.collectAsStateWithLifecycle()
    val importing by vm.importing.collectAsStateWithLifecycle()
    val imported by vm.imported.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::import) }
    val failedText = (imported as? ImportResult.Failed)?.let {
        stringResource(
            when (it.kind) {
                OwnBookError.Kind.Unsupported -> R.string.own_unsupported
                OwnBookError.Kind.Empty -> R.string.own_empty
                OwnBookError.Kind.Unreadable -> R.string.own_unreadable
            },
        )
    }
    // A book taken in simply opens, its page saying what it holds; one that could not be is said in one
    // quiet line at the foot of the shelf, as the reader says things, never a system Toast.
    var said by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(imported) {
        val done = imported ?: return@LaunchedEffect
        vm.importShown()
        if (done is ImportResult.Added) onOpen(Route.Book(done.bookId)) else said = failedText
    }

    // The bar stays put; the shelf scrolls under it.
    Column(Modifier.fillMaxSize()) {
        // No action of its own: a book's 劃線與筆記 open from its page, search from the shelf.
        TabTopBar()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (val s = shelf) {
                null -> Loading()
                else -> s.fold(
                    onSuccess = {
                        ShelfContent(
                            it, recent, library, importing, onOpen,
                            onRemove = vm::remove,
                            onImport = { pick.launch(arrayOf("text/plain", "application/epub+zip", org.foyue.lotus.corpus.Docx.MIME, "application/octet-stream")) },
                        )
                    },
                    onFailure = { Message(stringResource(R.string.not_found)) },
                )
            }
            ReaderWord(said, onGone = { said = null })
        }
    }
}

/** Roughly how wide a book and its share of the gap are at the usual font size; a larger font makes fewer, larger books. */
private val BOOK_SPAN = 120.dp

/** A set with more rows than this starts folded to [FOLDED_ROWS]. */
private const val FOLD_OVER_ROWS = 4
private const val FOLDED_ROWS = 3

@Composable
private fun ShelfContent(
    shelf: List<ShelfCollection>,
    recent: List<RecentArticle>,
    library: LibraryCount?,
    importing: Boolean,
    onOpen: (Route) -> Unit,
    onRemove: (String) -> Unit,
    onImport: () -> Unit,
) {
    val script = LocalScript.current
    val expanded = rememberSaveable { mutableStateOf(setOf<String>()) }
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = ((maxWidth / fontScale) / BOOK_SPAN).toInt().coerceAtLeast(2)
        val list = rememberLazyListState()
        OnTabReselected(Tab.Read) { list.glideToTop() }
        LazyColumn(
            Modifier.fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item { PageTitle(stringResource(R.string.shelf_title)) }
            item { SearchPill(onClick = { onOpen(Route.Search) }) }

            recent.forEach { r ->
                item(key = "recent-" + r.articleId) { ContinueRow(r, onClick = { onOpen(Route.Reader(r.articleId)) }) }
            }

            shelf.forEach { collection ->
                item(key = "c-" + collection.id) {
                    SectionHeader(script(collection.title), script(collection.subtitle), Modifier.padding(top = 12.dp))
                }
                val rows = collection.books.chunked(columns)
                val folds = rows.size > FOLD_OVER_ROWS
                val open = collection.id in expanded.value || !folds
                items(if (open) rows else rows.take(FOLDED_ROWS), key = { "r-" + it.first().info.id }) { row ->
                    ShelfRow(row, columns, onOpen = { onOpen(Route.Book(it)) }, onRemove = onRemove)
                }
                if (folds) {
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

            // The one way to more books: a door at the end of the shelf, said plainly, never pressed on the reader.
            item(key = "library") {
                val line = when {
                    library == null -> null
                    library.updates > 0 -> stringResource(R.string.library_entry_updates, library.notHere, library.updates)
                    else -> stringResource(R.string.library_entry_count, library.notHere)
                }
                ShelfDoor(LotusIcons.BookDownload, stringResource(R.string.library_title), line, Modifier.padding(top = 20.dp)) { onOpen(Route.Library) }
            }
            // A book of one's own, from a file on the phone; it stays on the phone.
            item(key = "own") {
                ShelfDoor(
                    LotusIcons.BookUpload,
                    stringResource(R.string.own_add),
                    stringResource(if (importing) R.string.own_adding else R.string.own_add_line),
                    onClick = { if (!importing) onImport() },
                )
            }
        }
    }
}

/** One shelf: books standing on a plank, as many as fit, left to right. */
@Composable
private fun ShelfRow(books: List<ShelfBook>, columns: Int, onOpen: (String) -> Unit, onRemove: (String) -> Unit) {
    val dark = LocalDarkTheme.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Bottom) {
            books.forEach { book -> ShelfItem(book, Modifier.weight(1f), onOpen = { onOpen(book.info.id) }, onRemove = { onRemove(book.info.id) }) }
            repeat(columns - books.size) { Spacer(Modifier.weight(1f)) }
        }
        // The plank, in the same line and flat colour as the books on it.
        val shape = RoundedCornerShape(2.dp)
        Box(
            Modifier.fillMaxWidth().height(7.dp).clip(shape)
                .background(if (dark) Color(0xFF4A3B2E) else Color(0xFFEFE2CC))
                .border(1.dp, Color(0xFF6B4A2F), shape),
        )
    }
}

/** A book on the shelf: a tap opens it; a downloaded one can be taken off from its long-press menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShelfItem(book: ShelfBook, modifier: Modifier, onOpen: () -> Unit, onRemove: () -> Unit) {
    val title = LocalScript.current(book.info.title)
    val state = book.state
    var menu by remember { mutableStateOf(false) }
    val press = rememberMenuPress()
    Box(modifier.menuPress(press)) {
        Box(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { if (state is BookState.Here) onOpen() },
                    onLongClick = if (state == BookState.Here(downloaded = true)) ({ menu = true }) else null,
                )
                .semantics { contentDescription = title },
            contentAlignment = Alignment.Center,
        ) {
            BookCover(book.info.collectionId, title, Modifier.fillMaxWidth())
            if (state is BookState.Downloading) {
                InkRing(
                    Lotus.colors.accent,
                    Modifier.background(Lotus.colors.paper, CircleShape).padding(4.dp),
                    size = 20.dp,
                    progress = state.fraction,
                )
            }
        }
        RemoveBook(book, title, menu, press, onDismiss = { menu = false }, onRemove = onRemove)
    }
}

/** A way off the shelf: an icon, what it is, a plain line, and a chevron. */
@Composable
private fun ShelfDoor(icon: ImageVector, title: String, line: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = Lotus.colors.ink)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            line?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint) }
        }
        Icon(LotusIcons.ChevronRight, contentDescription = null, tint = Lotus.colors.inkFaint)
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

/** The one place the reader left off, at the head of the shelf. */
@Composable
private fun ContinueRow(item: RecentArticle, onClick: () -> Unit) {
    val script = LocalScript.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(script(item.title), style = MaterialTheme.typography.titleMedium, fontFamily = ReadingFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.shelf_continue) + " · " + script(item.bookTitle), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1)
        }
        Icon(LotusIcons.ChevronRight, contentDescription = null, tint = Lotus.colors.inkFaint)
    }
}

/**
 * A book: tap to open one that is here, or to download one that is not. A
 * downloaded book can be removed again from its long-press menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BookRow(book: ShelfBook, onOpen: () -> Unit, onDownload: (RemoteBook) -> Unit, onRemove: () -> Unit) {
    val script = LocalScript.current
    val context = LocalContext.current
    val state = book.state
    var menu by remember { mutableStateOf(false) }
    val title = script(book.info.title)
    val press = rememberMenuPress()
    Box(Modifier.menuPress(press)) {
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
                    is BookState.Available -> Formatter.formatShortFileSize(context, state.book.bytes).let {
                        if (state.update) stringResource(R.string.shelf_update_size, it) else it
                    }
                    is BookState.Downloading -> stringResource(R.string.shelf_downloading, (state.fraction * 100).toInt())
                }
                // The fuller name waits on the book's own page; the title and its set say enough here.
                val sub = listOf(stringResource(R.string.shelf_articles, book.info.articleCount), status.orEmpty())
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
                    InkRing(Lotus.colors.accent, size = 22.dp, progress = state.fraction)
                }
                is BookState.Here -> Unit
            }
        }
        RemoveBook(book, title, menu, press, onDismiss = { menu = false }, onRemove = onRemove)
    }
}

/** A long-press menu with one entry: take this book off the phone. */
@Composable
private fun RemoveBook(book: ShelfBook, title: String, expanded: Boolean, press: MenuPress, onDismiss: () -> Unit, onRemove: () -> Unit) {
    var confirmOwn by remember { mutableStateOf(false) }
    LotusMenu(expanded = expanded, onDismissRequest = onDismiss, press = press) {
        LotusMenuItem(
            text = { Text(stringResource(R.string.shelf_remove)) },
            onClick = {
                onDismiss()
                if (book.info.collectionId == CorpusStore.OWN) confirmOwn = true else onRemove()
            },
        )
    }
    // A downloaded book can be had again with a tap; one of the user's own cannot.
    if (confirmOwn) {
        AlertDialog(
            onDismissRequest = { confirmOwn = false },
            title = { Text(stringResource(R.string.own_remove_title, title)) },
            text = { Text(stringResource(R.string.own_remove_text)) },
            confirmButton = {
                TextButton(onClick = { confirmOwn = false; onRemove() }) {
                    Text(stringResource(R.string.own_remove), color = Lotus.colors.fault)
                }
            },
            dismissButton = { TextButton(onClick = { confirmOwn = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
