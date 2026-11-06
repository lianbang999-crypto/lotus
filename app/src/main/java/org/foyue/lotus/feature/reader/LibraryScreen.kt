package org.foyue.lotus.feature.reader

import org.foyue.lotus.ui.components.Spot
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.corpus.RemoteBook
import org.foyue.lotus.corpus.Shelf
import org.foyue.lotus.ui.components.Loading
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.SectionHeader
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.theme.Lotus

class LibraryViewModel(private val c: AppContainer) : ViewModel() {
    private val local = MutableStateFlow<Shelf?>(null)
    private val versions = MutableStateFlow<Map<String, String>>(emptyMap())
    private val remote = MutableStateFlow<List<RemoteBook>?>(null)

    /** True once the list could not be had: no network, or the books' server did not answer. */
    private val _offline = MutableStateFlow(false)
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    /** A download that failed, by book title, until the screen has said so. */
    private val _failed = MutableStateFlow<String?>(null)
    val failed: StateFlow<String?> = _failed.asStateFlow()

    val library: StateFlow<List<ShelfCollection>?> = combine(local, remote, versions, c.books.progress) { l, r, v, p ->
        if (l == null || r == null) null else libraryOf(l, r, v, p).map { it.withoutListing(c.script.toTraditional()::convert) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch { refresh() }
        loadIndex()
    }

    private fun loadIndex() {
        viewModelScope.launch {
            remote.value = c.books.index()
            _offline.value = remote.value == null
        }
    }

    /** Asks for the list again, once the network is back. */
    fun retry() {
        _offline.value = false
        loadIndex()
    }

    private suspend fun refresh() {
        local.value = runCatching { c.corpus.shelf() }.getOrNull() ?: Shelf(emptyList())
        versions.value = runCatching { c.corpus.packVersions() }.getOrDefault(emptyMap())
    }

    /** Runs in the app scope: leaving the page does not stop a download. */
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

/**
 * 請經: the books one may take onto the phone, by collection. Nothing here is pressed on
 * the reader; each book waits to be chosen, and one taken can be put back.
 */
@Composable
fun LibraryScreen(onOpen: (Route) -> Unit, onBack: () -> Unit) {
    val vm = lotusViewModel { LibraryViewModel(it) }
    val library by vm.library.collectAsStateWithLifecycle()
    val offline by vm.offline.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    val script = LocalScript.current

    val context = LocalContext.current
    val failedText = failed?.let { stringResource(R.string.shelf_download_failed, script(it)) }
    LaunchedEffect(failedText) {
        failedText?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            vm.failureShown()
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.library_title), onBack = onBack)
        val list = library
        when {
            offline -> Notice(stringResource(R.string.library_offline), onRetry = vm::retry)
            list == null -> Loading()
            list.isEmpty() -> Spot(R.drawable.spot_books, stringResource(R.string.library_empty))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Text(
                        stringResource(R.string.library_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Lotus.colors.inkSoft,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
                list.forEach { collection ->
                    item(key = "c-" + collection.id) {
                        SectionHeader(script(collection.title), script(collection.subtitle), Modifier.padding(top = 16.dp))
                    }
                    items(collection.books, key = { "b-" + it.info.id }) { book ->
                        BookRow(
                            book,
                            onOpen = { onOpen(Route.Book(book.info.id)) },
                            onDownload = vm::download,
                            onRemove = { vm.remove(book.info.id) },
                        )
                    }
                }
                item { Row(Modifier.navigationBarsPadding()) {} }
            }
        }
    }
}

@Composable
private fun Notice(text: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(LotusIcons.BookDownload, contentDescription = null, tint = Lotus.colors.iconFaint)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft, textAlign = TextAlign.Center)
        TipIconButton(LotusIcons.Refresh, stringResource(R.string.chat_retry), onClick = onRetry, tint = Lotus.colors.inkSoft)
    }
}
