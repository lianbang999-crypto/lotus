package org.foyue.lotus.feature.nianfo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.core.dates
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.feature.home.PRACTICE_CATEGORY
import org.foyue.lotus.feature.home.isPractice
import org.foyue.lotus.feature.journal.Agenda
import org.foyue.lotus.feature.journal.DeleteScope
import org.foyue.lotus.feature.journal.Occurrence
import org.foyue.lotus.feature.journal.clock
import org.foyue.lotus.ui.components.FloatingCircle
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.PageTitle
import org.foyue.lotus.ui.components.TabTopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.CategoryColor
import org.foyue.lotus.ui.theme.Lotus
import java.text.NumberFormat

/** Today's reflection, as the 功課 page tells it: whether there is one, and how many of the ten were looked at. */
data class ReflectionDay(val written: Boolean = false, val marked: Int = 0)

fun reflectionDay(r: Record?): ReflectionDay {
    if (r == null) return ReflectionDay()
    val marks = Agenda.marksOf(r)
    return ReflectionDay(written = marks.isNotEmpty() || r.body.isNotBlank(), marked = marks.size)
}

/** 定課 in the order the page lists them: what is still to do first, each part by time, untimed last. */
fun orderPractices(all: List<Occurrence>): List<Occurrence> =
    all.sortedWith(compareBy<Occurrence>({ it.done }, { it.item.time == null }, { it.item.time }, { it.item.title }))

class PracticeViewModel(private val c: AppContainer) : ViewModel() {
    val today: StateFlow<Int> = c.counter.today.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val lifetime: StateFlow<Long> = c.counter.lifetime.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)
    val counter: StateFlow<CounterSettings> =
        c.settings.counter.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CounterSettings())

    /** Today's 定課, following the date across midnight. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val practices: StateFlow<List<Occurrence>> = c.time.dates()
        .flatMapLatest { c.agenda.occurrences(it, it) }
        .map { all -> orderPractices(all.filter { isPractice(it.item) }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val reflection: StateFlow<ReflectionDay> = c.time.dates()
        .flatMapLatest { c.agenda.reflection(it) }
        .map(::reflectionDay)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReflectionDay())

    /** The 修行 category's colour marks the 定課 section, as it marks them in the calendar. */
    val practiceColor: StateFlow<Color?> = c.agenda.categories()
        .map { list -> list.firstOrNull { it.id == PRACTICE_CATEGORY }?.let { CategoryColor.of(it.color).color } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val todayKey: String get() = c.time.now().toLocalDate().toString()

    /** A tap on a 定課's ring; the write outlives the screen. */
    fun toggle(o: Occurrence) = c.agenda.setDone(o, !o.done)

    /** Stops a 定課 after today: it is no longer listed or reminded, and every day it was done stays in the journal. */
    fun stop(o: Occurrence) {
        viewModelScope.launch { c.agenda.delete(o.item, DeleteScope.FromDay, o.day.plusDays(1)) }
    }
}

/**
 * The 功課 tab, laid out as Muse's Goals: 追蹤 first (today's 念佛, today's reflection on the ten
 * wholesome deeds), then 定課, each with a ring to mark today done. Every row says where today
 * stands in a line or two. Nothing counts days in a row, scores or compares.
 */
@Composable
fun PracticeScreen(onOpen: (Route) -> Unit) {
    val vm = lotusViewModel { PracticeViewModel(it) }
    val today by vm.today.collectAsStateWithLifecycle()
    val lifetime by vm.lifetime.collectAsStateWithLifecycle()
    val counter by vm.counter.collectAsStateWithLifecycle()
    val practices by vm.practices.collectAsStateWithLifecycle()
    val reflection by vm.reflection.collectAsStateWithLifecycle()
    val practiceColor by vm.practiceColor.collectAsStateWithLifecycle()
    var stopping by remember { mutableStateOf<Occurrence?>(null) }
    val number = remember { NumberFormat.getIntegerInstance() }

    val addPractice = {
        onOpen(
            Route.JournalItem(
                null,
                vm.todayKey,
                tab = Tab.Nianfo,
                preset = Preview(Preview.Action.Create, type = RecordType.Todo.id, repeat = Repeat.Daily, category = PRACTICE_CATEGORY),
            ),
        )
    }

    Column(Modifier.fillMaxSize()) {
        TabTopBar(
            action = {
                FloatingCircle(onClick = addPractice) {
                    Icon(LotusIcons.Plus, stringResource(R.string.practice_add), modifier = Modifier.size(20.dp))
                }
            },
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            item { PageTitle(stringResource(R.string.tab_practice)) }

            item { GoalSection(stringResource(R.string.practice_tracking), Lotus.colors.inkSoft) }
            item {
                GoalRow(
                    title = stringResource(R.string.tab_nianfo),
                    lines = listOf(
                        if (counter.dailyGoal > 0) stringResource(R.string.practice_nianfo_goal, number.format(today), number.format(counter.dailyGoal))
                        else stringResource(R.string.practice_nianfo, number.format(today)),
                        stringResource(R.string.nianfo_lifetime, number.format(lifetime)),
                    ),
                    progress = if (counter.dailyGoal > 0) (today.toFloat() / counter.dailyGoal).coerceAtMost(1f) else null,
                    onClick = { onOpen(Route.Counter) },
                    leading = { Icon(LotusIcons.Mala, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(22.dp)) },
                )
            }
            item {
                GoalRow(
                    title = stringResource(R.string.journal_section_reflection),
                    lines = listOf(
                        when {
                            reflection.marked > 0 -> stringResource(R.string.practice_reflection_marked, reflection.marked)
                            reflection.written -> stringResource(R.string.practice_reflection_written)
                            else -> stringResource(R.string.journal_reflection_hint)
                        },
                    ),
                    onClick = { onOpen(Route.Reflection(vm.todayKey, tab = Tab.Nianfo)) },
                    leading = { Icon(LotusIcons.Reflection, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(22.dp)) },
                )
            }

            item { Hairline(Modifier.padding(vertical = 12.dp)) }
            item {
                GoalSection(
                    stringResource(R.string.practice_routines),
                    practiceColor ?: Lotus.colors.inkSoft,
                    onAdd = addPractice,
                )
            }
            if (practices.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                        Text(stringResource(R.string.practice_empty), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
                        TextButton(onClick = addPractice, modifier = Modifier.padding(top = 4.dp)) {
                            Text(stringResource(R.string.home_practice_add), color = Lotus.colors.accent)
                        }
                    }
                }
            }
            items(practices, key = { it.item.id }) { o ->
                val every = o.item.time?.let { stringResource(R.string.practice_every_day_at, clock(it)) } ?: stringResource(R.string.practice_every_day)
                GoalRow(
                    title = o.item.title,
                    lines = listOf(every + " · " + stringResource(if (o.done) R.string.home_practice_done else R.string.home_practice_open)),
                    done = o.done,
                    onClick = { onOpen(Route.JournalItem(o.item.id, o.day.toString(), tab = Tab.Nianfo)) },
                    leading = { Ring(o, onToggle = { vm.toggle(o) }) },
                    menu = { close ->
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.practice_edit)) },
                            onClick = { close(); onOpen(Route.JournalItem(o.item.id, o.day.toString(), tab = Tab.Nianfo)) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.practice_stop)) },
                            onClick = { close(); stopping = o },
                        )
                    },
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    stopping?.let { o ->
        // The days it was done are the user's; only what lies ahead goes.
        AlertDialog(
            onDismissRequest = { stopping = null },
            title = { Text(stringResource(R.string.practice_stop_title, o.item.title)) },
            text = { Text(stringResource(R.string.practice_stop_text)) },
            confirmButton = { TextButton(onClick = { stopping = null; vm.stop(o) }) { Text(stringResource(R.string.practice_stop)) } },
            dismissButton = { TextButton(onClick = { stopping = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** A section's head, as in Muse: a dot on a pale halo, the name in the same colour, and ＋ on the right. */
@Composable
private fun GoalSection(label: String, color: Color, onAdd: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (onAdd != null) {
            IconButton(onClick = onAdd) {
                Icon(LotusIcons.Plus, stringResource(R.string.practice_add), tint = Lotus.colors.inkFaint, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * One row, as in Muse's Goals: a mark on the left, the name, a line or two on where today
 * stands, and ⋮ for what else can be done with it.
 */
@Composable
private fun GoalRow(
    title: String,
    lines: List<String>,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    done: Boolean = false,
    progress: Float? = null,
    menu: (@Composable (close: () -> Unit) -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { leading() }
        Column(Modifier.weight(1f).padding(top = 12.dp, start = 4.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (done) Lotus.colors.inkFaint else Lotus.colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            lines.forEach { line ->
                Text(line, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(2.dp).clip(RoundedCornerShape(1.dp)),
                    color = Lotus.colors.accent,
                    trackColor = Lotus.colors.hairline,
                    strokeCap = StrokeCap.Round,
                    drawStopIndicator = {},
                )
            }
        }
        if (menu != null) {
            var open by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { open = true }) {
                    Icon(LotusIcons.DotsVertical, stringResource(R.string.practice_more, title), tint = Lotus.colors.inkFaint)
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) { menu { open = false } }
            }
        } else {
            Spacer(Modifier.width(48.dp))
        }
    }
}

/** A 定課's ring, the calendar's sign for a to-do: a tap marks today done, or not. */
@Composable
private fun Ring(o: Occurrence, onToggle: () -> Unit) {
    val state = stringResource(if (o.done) R.string.home_practice_done else R.string.home_practice_open)
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .toggleable(value = o.done, role = Role.Checkbox, onValueChange = { onToggle() })
            .semantics { contentDescription = o.item.title; stateDescription = state },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .then(if (o.done) Modifier.background(Lotus.colors.accent) else Modifier.border(1.5.dp, Lotus.colors.inkSoft, CircleShape)),
            contentAlignment = Alignment.Center,
        ) {
            if (o.done) Icon(LotusIcons.Check, null, tint = Lotus.colors.paper, modifier = Modifier.size(15.dp))
        }
    }
}
