package org.foyue.lotus.feature.reader

import android.os.CancellationSignal
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.corpus.SearchHit
import org.foyue.lotus.ui.components.SectionHeader
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

class SearchViewModel(private val c: AppContainer) : ViewModel() {
    /** [terms] are the query and its other-script spellings, all of which were searched. */
    data class Results(val terms: List<String>, val hits: List<SearchHit>)

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    private val _results = MutableStateFlow<Results?>(null)
    val results: StateFlow<Results?> = _results.asStateFlow()
    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    private var job: Job? = null
    private var signal: CancellationSignal? = null

    fun onQuery(text: String) {
        _query.value = text
        job?.cancel()
        signal?.cancel()
        if (text.isBlank()) {
            _results.value = null
            _searching.value = false
            return
        }
        val s = CancellationSignal().also { signal = it }
        job = viewModelScope.launch {
            delay(350) // wait for typing to settle
            _searching.value = true
            try {
                val terms = c.script.variants(text)
                _results.value = Results(terms, c.corpus.search(text, cancel = s, variants = terms))
            } finally {
                if (signal === s) _searching.value = false
            }
        }
    }

    override fun onCleared() {
        signal?.cancel()
    }
}

@Composable
fun SearchScreen(onOpen: (Route) -> Unit, onBack: () -> Unit) {
    val vm = lotusViewModel { SearchViewModel(it) }
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val searching by vm.searching.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var autoFocused by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!autoFocused && query.isEmpty()) focus.requestFocus()
        autoFocused = true
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(end = 12.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = query,
                    onValueChange = vm::onQuery,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Lotus.colors.ink),
                    cursorBrush = SolidColor(Lotus.colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    decorationBox = { inner ->
                        if (query.isEmpty()) {
                            Text(stringResource(R.string.search_hint), color = Lotus.colors.inkFaint, style = MaterialTheme.typography.bodyLarge)
                        }
                        inner()
                    },
                )
                if (query.isNotEmpty()) {
                    IconButton(onClick = { vm.onQuery("") }) {
                        Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.close), tint = Lotus.colors.inkFaint)
                    }
                }
            }
        }
        if (searching) {
            LinearProgressIndicator(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                color = Lotus.colors.accent,
                trackColor = Color.Transparent,
            )
        }

        val r = results
        when {
            r == null -> Text(
                stringResource(R.string.search_script_hint),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                modifier = Modifier.padding(24.dp),
            )
            r.hits.isEmpty() && !searching -> Text(
                stringResource(R.string.search_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = Lotus.colors.inkFaint,
                modifier = Modifier.padding(24.dp),
            )
            else -> {
                val titles = r.hits.filter { it.paragraph == null }
                val passages = r.hits.filter { it.paragraph != null }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (titles.isNotEmpty()) {
                        item { SectionHeader(stringResource(R.string.search_titles)) }
                        items(titles, key = { "t-" + it.articleId }) { hit ->
                            HitRow(hit, r.terms) { keyboard?.hide(); onOpen(Route.Reader(hit.articleId)) }
                        }
                    }
                    if (passages.isNotEmpty()) {
                        item { SectionHeader(stringResource(R.string.search_passages)) }
                        items(passages, key = { "p-" + it.articleId + ":" + it.paragraph }) { hit ->
                            HitRow(hit, r.terms) { keyboard?.hide(); onOpen(Route.Reader(hit.articleId, hit.paragraph)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HitRow(hit: SearchHit, terms: List<String>, onClick: () -> Unit) {
    val script = LocalScript.current
    // Results are shown in the reader's chosen lettering, so mark the terms as they appear there too.
    val marks = (terms + terms.map { script(it) }).distinct()
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            highlight(script(hit.articleTitle), marks),
            style = MaterialTheme.typography.titleMedium,
            fontFamily = ReadingFont,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (hit.snippet.isNotBlank()) {
            Text(
                highlight(script(hit.snippet), marks),
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = ReadingFont,
                color = Lotus.colors.inkSoft,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(script(hit.bookTitle), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    }
}

@Composable
private fun highlight(text: String, terms: List<String>): AnnotatedString {
    val mark = SpanStyle(color = Lotus.colors.accent, fontWeight = FontWeight.SemiBold)
    val wanted = terms.filter { it.isNotEmpty() }
    return buildAnnotatedString {
        var from = 0
        while (wanted.isNotEmpty()) {
            // The earliest match of any term; the longer term wins a tie.
            var at = -1
            var term = ""
            for (t in wanted) {
                val i = text.indexOf(t, from)
                if (i >= 0 && (at < 0 || i < at || (i == at && t.length > term.length))) {
                    at = i
                    term = t
                }
            }
            if (at < 0) break
            append(text.substring(from, at))
            withStyle(mark) { append(term) }
            from = at + term.length
        }
        append(text.substring(from))
    }
}
