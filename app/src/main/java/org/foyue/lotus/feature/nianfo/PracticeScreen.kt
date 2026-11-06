package org.foyue.lotus.feature.nianfo

import org.foyue.lotus.ui.components.Spot
import org.foyue.lotus.ui.components.TipIconButton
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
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
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.core.dates
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.feature.home.PRACTICE_CATEGORY
import org.foyue.lotus.feature.home.isPractice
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

/** 定課 in the order the page lists them: what is still to do first, each part by time, untimed last. */
fun orderPractices(all: List<Occurrence>): List<Occurrence> =
    all.sortedWith(compareBy<Occurrence>({ it.done }, { it.item.time == null }, { it.item.time }, { it.item.title }))

class PracticeViewModel(private val c: AppContainer) : ViewModel() {
    val today: StateFlow<Map<String, Int>> = c.counter.todayByPhrase.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val lifetime: StateFlow<Map<String, Long>> = c.counter.lifetimeByPhrase.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    init {
        viewModelScope.launch { c.settings.settleGoals() }
    }

    /** Chooses a 功課 before the counter opens on it. */
    fun choose(phrase: String) {
        viewModelScope.launch { c.settings.setPhrase(phrase) }
    }
    val counter: StateFlow<CounterSettings> =
        c.settings.counter.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CounterSettings())

    /** Today's 定課, following the date across midnight. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val practices: StateFlow<List<Occurrence>> = c.time.dates()
        .flatMapLatest { c.agenda.occurrences(it, it) }
        .map { all -> orderPractices(all.filter { isPractice(it.item) }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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

    /** Whether the user keeps a 功過格 here (turned on in 設定). */
    val ledger: StateFlow<Boolean> = c.settings.ledger.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Today's beans in the order they were put down, following the date across midnight. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val beans: StateFlow<List<Record>> = c.time.dates()
        .flatMapLatest { c.agenda.deeds(it) }
        .map { list -> list.sortedBy { it.createdAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Puts a bean down for today; returns once it is kept, even if the page has gone. */
    suspend fun putBean(white: Boolean, words: String) {
        c.appScope.launch {
            c.agenda.addDeed(c.time.now().toLocalDate(), if (white) RecordType.Merit else RecordType.Fault, words)
        }.join()
    }

    /** Puts the 功過格 away; every bean stays in the journal, and 設定 brings the row back. */
    fun hideLedger() {
        c.appScope.launch { c.settings.setLedger(false) }
    }
}

/**
 * The 功課 tab, laid out as Muse's Goals: 追蹤 first (today's 念佛), then 定課, each with a ring
 * to mark today done. Every row says where today stands in a line or two. Nothing counts days
 * in a row, scores or compares, and nothing sets the user to examine themselves: the ten
 * wholesome deeds are 蓮寶's own rules. A 功過格 shows among the 定課 only once the user has
 * turned it on in 設定 ([LedgerRow]).
 */
@Composable
fun PracticeScreen(onOpen: (Route) -> Unit) {
    val vm = lotusViewModel { PracticeViewModel(it) }
    val today by vm.today.collectAsStateWithLifecycle()
    val lifetime by vm.lifetime.collectAsStateWithLifecycle()
    val counter by vm.counter.collectAsStateWithLifecycle()
    val practices by vm.practices.collectAsStateWithLifecycle()
    val practiceColor by vm.practiceColor.collectAsStateWithLifecycle()
    var stopping by remember { mutableStateOf<Occurrence?>(null) }
    val number = remember { NumberFormat.getIntegerInstance() }
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    val beans by vm.beans.collectAsStateWithLifecycle()
    var putting by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var dedicating by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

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

    Box(Modifier.fillMaxSize()) {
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

                item {
                    GoalSection(stringResource(R.string.practice_tracking), Lotus.colors.inkSoft) {
                        TipIconButton(LotusIcons.History, stringResource(R.string.practice_records), onClick = { onOpen(Route.PracticeRecords) }, tint = Lotus.colors.inkFaint)
                    }
                }
                // Each 功課 in use, in its own unit and against its own goal: the one being counted,
                // and any with a goal or ever counted. The rest wait in the counter's picker.
                val tracked = counter.choices.filter { it == counter.phrase || counter.goalOf(it) > 0 || (lifetime[it] ?: 0L) > 0L }
                items(tracked, key = { "t-$it" }) { p ->
                    val n = today[p] ?: 0
                    val goal = counter.goalOf(p)
                    val unit = stringResource(counter.unitOf(p).label())
                    GoalRow(
                        title = LocalInterfaceScript.current(p),
                        lines = listOfNotNull(
                            if (goal > 0) stringResource(R.string.practice_nianfo_goal, number.format(n), number.format(goal), unit)
                            else stringResource(R.string.practice_nianfo, number.format(n), unit),
                            // The whole count only once there is more of it than today's.
                            (lifetime[p] ?: 0L).takeIf { it > n }?.let { stringResource(R.string.nianfo_lifetime, number.format(it), unit) },
                        ),
                        progress = if (goal > 0) (n.toFloat() / goal).coerceAtMost(1f) else null,
                        onClick = { vm.choose(p); onOpen(Route.Counter()) },
                        leading = { Icon(LotusIcons.Mala, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(22.dp)) },
                    )
                }
                item { Hairline(Modifier.padding(vertical = 12.dp)) }
                item {
                    // The bar's ＋ is the one way to add a 定課.
                    GoalSection(stringResource(R.string.practice_routines), practiceColor ?: Lotus.colors.inkSoft)
                }
                if (practices.isEmpty()) {
                    item {
                        // The bar's ＋ adds one; the picture and line only say there is none yet.
                        Spot(R.drawable.spot_practice, stringResource(R.string.practice_empty))
                    }
                }
                items(practices, key = { it.item.id }) { o ->
                    val every = o.item.time?.let { stringResource(R.string.practice_every_day_at, clock(it)) } ?: stringResource(R.string.practice_every_day)
                    GoalRow(
                        title = o.item.title,
                        // Done or not is the ring's to show.
                        lines = listOf(every),
                        done = o.done,
                        onClick = { onOpen(Route.JournalItem(o.item.id, o.day.toString(), tab = Tab.Nianfo)) },
                        leading = { Ring(o, onToggle = { vm.toggle(o) }) },
                        menu = { close ->
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.practice_stop)) },
                                onClick = { close(); stopping = o },
                            )
                        },
                    )
                }
                if (ledger) {
                    item(key = "ledger") {
                        LedgerRow(
                            beans = beans,
                            onBean = { putting = it },
                            onOpen = { onOpen(Route.Reflection(vm.todayKey, tab = Tab.Nianfo)) },
                            onHide = vm::hideLedger,
                        )
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
    }

    putting?.let { white ->
        BeanDialog(
            white = white,
            onPut = { words ->
                putting = null
                scope.launch {
                    vm.putBean(white, words)
                    // A good deed may be dedicated to the West, as both teachers ask; only if the user would.
                    if (white) {
                        val result = snackbar.showSnackbar(
                            context.getString(R.string.ledger_put_white),
                            context.getString(R.string.ledger_dedicate),
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) dedicating = true
                    }
                }
            },
            onDismiss = { putting = null },
        )
    }
    if (dedicating) {
        VowSheet(onOpenArticle = { dedicating = false; onOpen(Route.Reader(it, tab = Tab.Nianfo)) }, onDismiss = { dedicating = false })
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

/** A section's head, as in Muse: a dot on a pale halo, the name in the same colour, and an action if it has one. */
@Composable
private fun GoalSection(label: String, color: Color, action: (@Composable () -> Unit)? = null) {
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
        action?.invoke()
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
                DropdownMenu(shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp, tonalElevation = 0.dp, expanded = open, onDismissRequest = { open = false }) { menu { open = false } }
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
