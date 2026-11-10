package org.foyue.lotus.feature.journal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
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
import org.foyue.lotus.R
import org.foyue.lotus.data.Category
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.theme.Lotus

class TodosViewModel(private val c: AppContainer) : ViewModel() {
    val todos: StateFlow<List<Occurrence>?> = c.agenda.undoneTodos()
        .map<List<Occurrence>, List<Occurrence>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val categories: StateFlow<Map<String, Category>> = c.agenda.categories()
        .map { list -> list.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun setDone(o: Occurrence, done: Boolean) = c.agenda.setDone(o, done)
}

/**
 * Every one-off to-do not yet done, whatever its day: what is coming, then what has passed. A plain list with
 * no count and no word for lateness. Ticked, a to-do leaves the list, and the ↶ brings it back. What repeats
 * has no one day to be left undone, so it is not here.
 */
@Composable
fun TodosScreen(onOpen: (Route) -> Unit, onBack: () -> Unit, onAdd: () -> Unit = {}) {
    val vm = lotusViewModel { TodosViewModel(it) }
    val todos by vm.todos.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var undo by remember { mutableStateOf<UndoStep?>(null) }
    // A to-do just ticked stays a moment where it was, ticked, so that the tick is seen; then it leaves the list.
    // It is stored at once: only its row waits.
    var held by remember { mutableStateOf<Map<String, Pair<Int, Occurrence>>>(emptyMap()) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // ＋ here adds a to-do for no day, which is what this list holds that the calendar does not.
            TopBar(stringResource(R.string.journal_todos), onBack = onBack) {
                TipIconButton(LotusIcons.Plus, stringResource(R.string.quick_add), onAdd)
            }
            val list = todos
            if (list != null && list.isEmpty()) {
                Text(
                    stringResource(R.string.journal_todos_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Lotus.colors.inkFaint,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
            } else if (list != null) {
                val rows = remember(list, held) {
                    val live = list.filterNot { it.item.id in held }.toMutableList()
                    held.values.sortedBy { it.first }.forEach { (at, o) -> live.add(at.coerceAtMost(live.size), o) }
                    live
                }
                LazyColumn(Modifier.fillMaxSize()) {
                    items(rows, key = { it.item.id }) { o ->
                        ItemRow(
                            o,
                            categoryColor(o.item, categories),
                            timed = true,
                            onDone = { row, done ->
                                vm.setDone(row, done)
                                if (done) {
                                    val id = row.item.id
                                    held = held + (id to (rows.indexOf(row) to row.copy(done = true)))
                                    scope.launch {
                                        delay(TICK_SEEN_MS)
                                        held = held - id
                                    }
                                    undo = UndoStep(context.getString(R.string.journal_done)) {
                                        held = held - id
                                        vm.setDone(row, false)
                                    }
                                } else {
                                    // Unticked in its moment: it simply stays.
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
