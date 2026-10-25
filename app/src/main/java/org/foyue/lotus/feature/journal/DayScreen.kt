package org.foyue.lotus.feature.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.core.today
import org.foyue.lotus.feature.chat.nameRes
import org.foyue.lotus.ui.components.Loading
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.Lotus
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class DayViewModel(private val c: AppContainer, val day: LocalDate) : ViewModel() {
    val detail: StateFlow<DayDetail?> = c.agenda.day(day).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val isToday: Boolean get() = day == c.time.today()

    fun setDone(o: Occurrence, done: Boolean) = c.agenda.setDone(o, done)
}

@Composable
fun DayScreen(
    date: String,
    onBack: () -> Unit,
    onOpen: (Route) -> Unit,
    onGoToDay: (LocalDate) -> Unit,
    onSelectTab: (Tab) -> Unit,
) {
    val day = LocalDate.parse(date)
    val vm = lotusViewModel(key = "day-$date") { DayViewModel(it, day) }
    val detail by vm.detail.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        TopBar(dayTitle(day), onBack = onBack) {
            IconButton(onClick = { onGoToDay(day.minusDays(1)) }) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.journal_previous_day))
            }
            IconButton(onClick = { onGoToDay(day.plusDays(1)) }) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.journal_next_day))
            }
        }
        val d = detail
        if (d == null) {
            Loading()
        } else {
            DayContent(day, d, vm.isToday, vm::setDone, onOpen, onSelectTab)
        }
    }
}

@Composable
private fun DayContent(
    day: LocalDate,
    d: DayDetail,
    isToday: Boolean,
    onDone: (Occurrence, Boolean) -> Unit,
    onOpen: (Route) -> Unit,
    onSelectTab: (Tab) -> Unit,
) {
    val number = NumberFormat.getIntegerInstance()
    val script = LocalScript.current
    val zone = ZoneId.systemDefault()
    fun at(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalTime().let { clock(it.hour * 60 + it.minute) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "items") {
            DaySection(
                stringResource(R.string.journal_section_items),
                action = {
                    TextButton(onClick = { onOpen(Route.JournalItem(null, day.toString())) }) {
                        Icon(Icons.Outlined.Add, null, tint = Lotus.colors.lotus)
                        Text(stringResource(R.string.journal_add), color = Lotus.colors.lotus)
                    }
                },
            ) {
                if (d.occurrences.isEmpty()) Faint(stringResource(R.string.journal_no_items))
                d.occurrences.forEach { o ->
                    OccurrenceLine(o, onDone, onClick = { onOpen(Route.JournalItem(o.item.id, day.toString())) })
                }
            }
        }

        item(key = "nianfo") {
            val total = d.sessions.sumOf { it.count }
            DaySection(stringResource(R.string.journal_section_nianfo)) {
                if (total == 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Faint(stringResource(R.string.journal_no_recitation), Modifier.weight(1f))
                        if (isToday) {
                            TextButton(onClick = { onSelectTab(Tab.Nianfo) }) {
                                Text(stringResource(R.string.journal_go_nianfo), color = Lotus.colors.lotus)
                            }
                        }
                    }
                } else {
                    Text(
                        stringResource(R.string.journal_recited_total, number.format(total)),
                        style = MaterialTheme.typography.headlineSmall,
                        color = Lotus.colors.lotus,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    d.sessions.forEach { s ->
                        Text(
                            stringResource(R.string.journal_session_line, at(s.startedAt), s.phrase, number.format(s.count)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Lotus.colors.inkSoft,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }

        item(key = "diary") {
            DaySection(
                stringResource(R.string.journal_section_diary),
                action = {
                    TextButton(onClick = { onOpen(Route.Diary(null, day.toString())) }) {
                        Icon(Icons.Outlined.Add, null, tint = Lotus.colors.lotus)
                        Text(stringResource(R.string.journal_write_diary), color = Lotus.colors.lotus)
                    }
                },
            ) {
                if (d.diaries.isEmpty()) Faint(stringResource(R.string.journal_no_diary))
                d.diaries.forEach { r ->
                    SectionRow(r.title.ifBlank { r.body.lineSequence().first() }, r.body.takeIf { r.title.isNotBlank() }) {
                        onOpen(Route.Diary(r.id, day.toString()))
                    }
                }
            }
        }

        item(key = "reflection") {
            DaySection(
                stringResource(R.string.journal_section_reflection),
                action = {
                    TextButton(onClick = { onOpen(Route.Reflection(day.toString())) }) {
                        Text(
                            stringResource(if (d.reflected) R.string.journal_reflection_open else R.string.journal_reflection_start),
                            color = Lotus.colors.lotus,
                        )
                    }
                },
            ) {
                val words = d.reflection?.body
                when {
                    !words.isNullOrBlank() -> SectionRow(words, onClick = { onOpen(Route.Reflection(day.toString())) })
                    d.reflected -> Faint(stringResource(R.string.journal_reflected))
                    else -> Faint(stringResource(R.string.journal_reflection_hint))
                }
            }
        }

        item(key = "reading") {
            DaySection(stringResource(R.string.journal_section_reading)) {
                if (d.read.isEmpty() && d.notes.isEmpty()) Faint(stringResource(R.string.journal_no_reading))
                d.read.forEach { r ->
                    SectionRow(script(r.title), script(r.bookTitle)) { onOpen(Route.Reader(r.articleId, tab = Tab.Journal)) }
                }
                d.notes.forEach { n ->
                    SectionRow(
                        stringResource(R.string.journal_note_line, n.body),
                        script(n.refTitle.orEmpty()) + " · " + script(n.refQuote.orEmpty()),
                    ) { n.refArticle?.let { onOpen(Route.Reader(it, n.refParagraph, tab = Tab.Journal)) } }
                }
            }
        }

        if (d.chats.isNotEmpty()) {
            item(key = "chats") {
                DaySection(stringResource(R.string.journal_section_chats)) {
                    d.chats.forEach { t ->
                        val agent = Agent.of(t.agent)
                        SectionRow(t.title, stringResource(agent.nameRes()) + " · " + at(t.createdAt)) {
                            onOpen(Route.Chat(t.id, agent, tab = Tab.Journal))
                        }
                    }
                }
            }
        }
    }
}
