package org.foyue.lotus.feature.journal

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.foyue.lotus.AppContainer
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.core.today
import java.time.LocalDate
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import org.foyue.lotus.R
import org.foyue.lotus.data.Category
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.Spot
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.theme.Lotus

class TodosViewModel(private val c: AppContainer) : ViewModel() {
    val todos: StateFlow<List<Occurrence>?> = c.agenda.undoneTodos()
        .map<List<Occurrence>, List<Occurrence>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val done: StateFlow<List<Occurrence>?> = c.agenda.doneTodos()
        .map<List<Occurrence>, List<Occurrence>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val categories: StateFlow<Map<String, Category>> = c.agenda.categories()
        .map { list -> list.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun setDone(o: Occurrence, done: Boolean) = c.agenda.setDone(o, done)
}

/**
 * Every to-do not yet done, whatever its day: what is coming, then what has passed. A plain list with no
 * count and no word for lateness. Ticked, a to-do leaves the list, and the ↶ brings it back. One that repeats
 * stands here as its next day still to do, and only that one; ticked, the day after it takes its place.
 */
@Composable
fun TodosScreen(onOpen: (Route) -> Unit, onBack: () -> Unit, onAdd: () -> Unit = {}) {
    val vm = lotusViewModel { TodosViewModel(it) }
    // As Lifebear's ToDo keeps 完了タスク: one icon turns the list to what is done, where a tick is taken back.
    var showDone by rememberSaveable { mutableStateOf(false) }
    val undone by vm.todos.collectAsStateWithLifecycle()
    val doneList by vm.done.collectAsStateWithLifecycle()
    val todos = if (showDone) doneList else undone
    BackHandler(enabled = showDone) { showDone = false }
    val categories by vm.categories.collectAsStateWithLifecycle()
    var undo by remember { mutableStateOf<UndoStep?>(null) }
    // A to-do just ticked stays a moment where it was, ticked, so that the tick is seen; then it leaves the list.
    // It is stored at once: only its row waits.
    var held by remember { mutableStateOf<Map<String, Pair<Int, Occurrence>>>(emptyMap()) }
    // Read through LocalResources, so what is said follows a change of locale or script.
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // ＋ here adds a to-do for no day, which is what this list holds that the calendar does not.
            TopBar(stringResource(if (showDone) R.string.journal_todos_done else R.string.journal_todos), onBack = { if (showDone) showDone = false else onBack() }) {
                if (!showDone) {
                    TipIconButton(LotusIcons.CircleCheck, stringResource(R.string.journal_todos_done), { held = emptyMap(); undo = null; showDone = true })
                    TipIconButton(LotusIcons.Plus, stringResource(R.string.quick_add), onAdd)
                }
            }
            val list = todos
            if (list != null && list.isEmpty()) {
                // As every empty page: 蓮寶 at rest over the one line.
                Spot(stringResource(if (showDone) R.string.journal_todos_done_none else R.string.journal_todos_none), Modifier.padding(top = 48.dp))
            } else if (list != null) {
                val rows = remember(list, held) {
                    val live = list.filterNot { it.item.id in held }.toMutableList()
                    held.values.sortedBy { it.first }.forEach { (at, o) -> live.add(at.coerceAtMost(live.size), o) }
                    live
                }
                val today = LocalAppContainer.current.time.today()
                LazyColumn(Modifier.fillMaxSize()) {
                    // What is coming, what is for no day and what is earlier stand apart, so that a row with no date
                    // between dated ones never reads as one whose date is missing. Only the middle group is named.
                    val opened = HashSet<Int>()
                    rows.forEachIndexed { i, o ->
                        val group = if (showDone) TodoGroup.Coming else todoGroup(o, today)
                        val previous = if (i == 0 || showDone) null else todoGroup(rows[i - 1], today)
                        if (previous != null && previous != group && opened.add(group.ordinal)) {
                            item(key = "group-" + group.name) { GroupHead(group) }
                        }
                        item(key = o.item.id) {
                        ItemRow(
                            o,
                            categoryColor(o.item, categories),
                            timed = true,
                            onDone = { row, done ->
                                vm.setDone(row, done)
                                // Either list: what is changed stays a moment as it now is, then goes to the other, with ↶.
                                if (done != showDone) {
                                    val id = row.item.id
                                    held = held + (id to (rows.indexOf(row) to row.copy(done = done)))
                                    scope.launch {
                                        delay(TICK_SEEN_MS)
                                        held = held - id
                                    }
                                    undo = UndoStep(resources.getString(if (done) R.string.journal_done else R.string.journal_not_done)) {
                                        held = held - id
                                        vm.setDone(row, !done)
                                    }
                                } else {
                                    // Changed back in its moment: it simply stays.
                                    held = held - row.item.id
                                }
                            },
                            modifier = Modifier.animateItem(),
                            label = if (o.item.undated) "" else "${o.day.monthValue}/${o.day.dayOfMonth}",
                        ) { onOpen(Route.JournalItem(o.item.id, o.day.toString())) }
                        }
                    }
                }
            }
        }
        undo?.let { step ->
            UndoButton(
                step,
                onUndo = { step.revert(); undo = null },
                onGone = { if (undo === step) undo = null },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 12.dp),
            )
        }
    }
}

/** How long a ticked to-do stays in the list, ticked, before it goes. */
private const val TICK_SEEN_MS = 600L

/** Where a not-done to-do stands in the list: still to come (today on), for no day, or earlier. */
internal enum class TodoGroup { Coming, NoDay, Earlier }

internal fun todoGroup(o: Occurrence, today: LocalDate): TodoGroup = when {
    o.item.undated -> TodoGroup.NoDay
    o.day >= today -> TodoGroup.Coming
    else -> TodoGroup.Earlier
}

/** The space before a group: 不定日子 named, as its rows have no date; the earlier ones only set apart, their dates saying it. */
@Composable
private fun GroupHead(group: TodoGroup) {
    if (group == TodoGroup.NoDay) {
        Text(
            stringResource(R.string.item_no_date),
            style = MaterialTheme.typography.labelLarge,
            color = Lotus.colors.inkFaint,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 20.dp, bottom = 4.dp).semantics { heading() },
        )
    } else {
        Spacer(Modifier.height(20.dp))
    }
}
