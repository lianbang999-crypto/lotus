package org.foyue.lotus.feature.journal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.data.Record
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.Message
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont
import java.time.LocalDate

class NotesViewModel(c: AppContainer) : ViewModel() {
    val notes: StateFlow<List<Record>?> = c.agenda.allNotes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Every reading note, newest first, grouped by the day it was written. Tapping one opens the passage. */
@Composable
fun NotesScreen(onOpen: (Route) -> Unit, onBack: () -> Unit) {
    val vm = lotusViewModel { NotesViewModel(it) }
    val notes by vm.notes.collectAsStateWithLifecycle()
    val script = LocalScript.current

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.notes_title), onBack = onBack)
        val list = notes
        when {
            list == null -> Unit
            list.isEmpty() -> Message(stringResource(R.string.notes_empty))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                list.groupBy { it.date }.forEach { (day, onDay) ->
                    item(key = "d-$day") {
                        Text(
                            dayTitle(LocalDate.parse(day)),
                            style = MaterialTheme.typography.titleSmall,
                            color = Lotus.colors.accent,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
                        )
                    }
                    items(onDay, key = { it.id }) { n ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable { n.refArticle?.let { onOpen(Route.Reader(it, n.refParagraph, tab = Tab.Journal)) } }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            // A 劃線 has no words of its own: the marked passage is what it shows.
                            if (n.body.isNotBlank()) Text(n.body, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                script(n.refQuote.orEmpty()),
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = ReadingFont,
                                color = if (n.body.isBlank()) Lotus.colors.ink else Lotus.colors.inkSoft,
                                maxLines = if (n.body.isBlank()) 4 else 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(script(n.refTitle.orEmpty()), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                        }
                        Hairline(Modifier.padding(horizontal = 20.dp))
                    }
                }
            }
        }
    }
}
