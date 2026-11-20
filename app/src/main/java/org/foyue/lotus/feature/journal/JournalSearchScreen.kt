package org.foyue.lotus.feature.journal

import org.foyue.lotus.ui.components.Spot
import org.foyue.lotus.ui.components.LotusIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.data.Category
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.Lotus
import java.time.LocalDate

class JournalSearchViewModel(private val c: AppContainer) : ViewModel() {
    /**
     * [terms] are the query and its other-script spellings, all of which were searched. [more] says
     * there are older matches past the [records] shown, newest first.
     */
    data class Results(val terms: List<String>, val records: List<Record>, val more: Boolean = false)

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    private val _results = MutableStateFlow<Results?>(null)
    val results: StateFlow<Results?> = _results.asStateFlow()

    val categories: StateFlow<Map<String, Category>> = c.agenda.categories()
        .map { list -> list.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private var job: Job? = null
    private var limit = PAGE

    fun onQuery(text: String) {
        _query.value = text
        job?.cancel()
        limit = PAGE
        if (text.isBlank()) {
            _results.value = null
            return
        }
        job = viewModelScope.launch {
            delay(250) // wait for typing to settle
            load(text)
        }
    }

    /**
     * Reads the same matches again, keeping how many are shown: a row opened from here and changed
     * comes back renamed, or gone if it no longer matches, rather than standing as it was read.
     */
    fun again() {
        val text = _query.value
        if (text.isBlank() || _results.value == null) return
        job?.cancel()
        job = viewModelScope.launch { load(text) }
    }

    /** The next page of older matches. */
    fun more() {
        val text = _query.value
        if (text.isBlank()) return
        limit += PAGE
        job?.cancel()
        job = viewModelScope.launch { load(text) }
    }

    private suspend fun load(text: String) {
        val terms = c.script.variants(text)
        // One past the page tells whether there are more.
        val found = c.agenda.search(terms, limit + 1)
        _results.value = Results(terms, found.take(limit), more = found.size > limit)
    }

    private companion object {
        const val PAGE = 100
    }
}

/** Search everything written in the journal: to-dos, events, diaries, notes, reflections and their tags. */
@Composable
fun JournalSearchScreen(onOpen: (Route) -> Unit, onBack: () -> Unit) {
    val vm = lotusViewModel { JournalSearchViewModel(it) }
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    // A row opened from here may have been renamed, or deleted; coming back, the matches are read again.
    LifecycleResumeEffect(Unit) {
        vm.again()
        onPauseOrDispose {}
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(LotusIcons.ArrowLeft, stringResource(R.string.back)) }
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Lotus.colors.accentSoft)
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(LotusIcons.Search, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(20.dp))
                val hint = stringResource(R.string.journal_search_hint)
                BasicTextField(
                    value = query,
                    onValueChange = vm::onQuery,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Lotus.colors.ink),
                    cursorBrush = SolidColor(Lotus.colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                    modifier = Modifier.weight(1f).padding(start = 10.dp).focusRequester(focus),
                    decorationBox = { inner ->
                        Box {
                            if (query.isEmpty()) Text(hint, color = Lotus.colors.inkFaint, style = MaterialTheme.typography.bodyLarge)
                            inner()
                        }
                    },
                )
                if (query.isNotEmpty()) {
                    IconButton(onClick = { vm.onQuery("") }) { Icon(LotusIcons.Close, stringResource(R.string.close), tint = Lotus.colors.inkFaint) }
                }
            }
        }
        Hairline()
        val r = results
        when {
            r == null -> Unit
            r.records.isEmpty() -> Spot(stringResource(R.string.journal_search_none, query.trim()))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(r.records, key = { it.id }) { record ->
                    ResultRow(record, r.terms, categories) { onOpen(routeFor(record)) }
                }
                // Not every match fits: say so, and offer the older ones.
                if (r.more) {
                    item(key = "more") {
                        Text(
                            stringResource(R.string.journal_search_more, r.records.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Lotus.colors.inkSoft,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable(role = Role.Button, onClick = vm::more)
                                .padding(16.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Where a record opens: its editor, or the page it belongs to. */
private fun routeFor(r: Record): Route = when (r.kind) {
    RecordType.Todo, RecordType.Event -> Route.JournalItem(r.id, r.date)
    RecordType.Diary -> Route.Diary(r.id, r.date)
    RecordType.Note -> if (r.refArticle != null) Route.Reader(r.refArticle, r.refParagraph, tab = Tab.Journal) else Route.Diary(r.id, r.date, note = true)
    RecordType.Reflection, RecordType.Merit, RecordType.Fault, null -> Route.Reflection(r.date)
}

@Composable
private fun ResultRow(r: Record, terms: List<String>, categories: Map<String, Category>, onClick: () -> Unit) {
    val text = listOf(r.title, r.body).filter { it.isNotBlank() }.joinToString(" · ").replace('\n', ' ')
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(if (r.kind?.scheduled == true) categoryColor(r, categories) else Lotus.colors.inkFaint))
            }
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(highlight(excerpt(text, terms), terms), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    dayTitle(LocalDate.parse(r.date)) + " · " + stringResource(typeLabel(r.kind)),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                )
            }
        }
        Hairline(Modifier.padding(start = 48.dp))
    }
}

private fun typeLabel(kind: RecordType?): Int = when (kind) {
    RecordType.Todo -> R.string.item_kind_todo
    RecordType.Event -> R.string.item_kind_event
    RecordType.Diary -> R.string.journal_section_diary
    RecordType.Note -> R.string.notes_title
    else -> R.string.journal_section_reflection
}

/** A window of [text] around the first match, so a hit deep in a long diary still shows. */
private fun excerpt(text: String, terms: List<String>): String {
    val at = terms.mapNotNull { t -> text.indexOf(t).takeIf { it >= 0 } }.minOrNull() ?: return text
    return if (at <= 16) text else "…" + text.substring(at - 12)
}

private fun highlight(text: String, terms: List<String>): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        val hit = terms.filter { it.isNotEmpty() && text.startsWith(it, i) }.maxByOrNull { it.length }
        if (hit != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(hit) }
            i += hit.length
        } else {
            append(text[i])
            i++
        }
    }
}
