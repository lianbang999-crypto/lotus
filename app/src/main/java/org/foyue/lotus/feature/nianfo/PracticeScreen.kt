package org.foyue.lotus.feature.nianfo

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberMenuPress
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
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
import androidx.compose.foundation.lazy.rememberLazyListState
import org.foyue.lotus.ui.nav.OnTabReselected
import org.foyue.lotus.ui.nav.glideToTop
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.core.dates
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.assistant.Quota
import org.foyue.lotus.data.CounterMode
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.feature.home.PRACTICE_CATEGORY
import org.foyue.lotus.feature.home.isPractice
import org.foyue.lotus.feature.journal.DeleteScope
import org.foyue.lotus.feature.journal.Occurrence
import org.foyue.lotus.feature.journal.clock
import org.foyue.lotus.ui.components.FloatingCircle
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.PageTitle
import org.foyue.lotus.ui.components.TabTopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.StageOrigin
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.CategoryColor
import org.foyue.lotus.ui.theme.Lotus
import java.text.NumberFormat

/** 定課 in the order the page lists them: what is still to do first, each part by time, untimed last. */
fun orderPractices(all: List<Occurrence>): List<Occurrence> =
    all.sortedWith(compareBy<Occurrence>({ it.done }, { it.item.time == null }, { it.item.time }, { it.item.title }))

class PracticeViewModel(private val c: AppContainer) : ViewModel() {
    val today: StateFlow<Map<String, Int>> = c.counter.todayByPractice.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val lifetime: StateFlow<Map<String, Long>> = c.counter.lifetimeByPractice.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    init {
        viewModelScope.launch { c.settings.settleGoals() }
    }

    /** The 放生池 as it was left: the place it is at, and a few of the fish kept there, for its window. */
    val pond: StateFlow<Pair<org.foyue.lotus.feature.pond.Place, String>?> = c.settings.pond.map { s ->
        val place = org.foyue.lotus.feature.pond.Place.of(s.place).takeIf { it.open(s.day) } ?: org.foyue.lotus.feature.pond.Place.Pond
        // Those who live there, not the day's guests.
        val kept = org.foyue.lotus.feature.pond.residentsOf(s.fish[place.key].orEmpty(), 4)
        place to kept.ifEmpty { org.foyue.lotus.feature.pond.stillFishOf(place) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Chooses a 功課 before the counter opens on it. */
    fun choose(practice: String) {
        viewModelScope.launch { c.settings.setPractice(practice) }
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

    /** 打卡: the days practised on, and the last day whose lotus was seen opening here (null until read). */
    val checkIns: StateFlow<CheckIns?> = c.checkIns().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val checkInOpened: StateFlow<String?> = c.settings.checkInOpened.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun checkInOpened(day: java.time.LocalDate) {
        c.appScope.launch { c.settings.setCheckInOpened(day.toString()) }
    }

    /** A tap on a 定課's ring; the write outlives the screen. */
    fun toggle(o: Occurrence) = c.agenda.setDone(o, !o.done)

    /** Whether a 定課 was ever done, which decides what taking it away offers. */
    suspend fun everDone(o: Occurrence): Boolean = c.agenda.everDone(o.item.id)

    /**
     * Takes a 定課 away. Stopped, it goes from today (from tomorrow if today's is done), so that it is no longer
     * listed, shown on the days ahead or reminded, and the days before stay in the journal; [whole], it goes from
     * every day. One begun today and not done goes whole either way. The write outlives the screen.
     */
    fun stop(o: Occurrence, whole: Boolean) {
        c.appScope.launch {
            if (whole) c.agenda.delete(o.item, DeleteScope.All)
            else c.agenda.delete(o.item, DeleteScope.FromDay, if (o.done) o.day.plusDays(1) else o.day)
        }
    }

    /** The picture in the counter's window, at rest; it is never the one being counted on. */
    internal val stillCounter = CounterStage()

    /** Which the 功過格's window shows, empty. */
    val vessel: StateFlow<Vessel> = c.settings.ledgerVessel.map { Vessel.of(it) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Vessel.Bowl)

    /** The modules in sight on the page, in order; the counter always first. */
    val modules: StateFlow<List<PracticeModule>> = c.settings.practiceModules.map { keys ->
        listOf(PracticeModule.Counter) + keys.mapNotNull(PracticeModule::of).filter { !it.fixed }.distinct()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), listOf(PracticeModule.Counter))

    /** Whether the 功過格 holds anything, which may be let go of for good once it is put away. */
    val anyLedger: StateFlow<Boolean> = c.agenda.anyLedger().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun show(m: PracticeModule, on: Boolean) {
        if (m.fixed) return
        c.appScope.launch { c.settings.setPracticeModule(m.key, on) }
    }

    fun deleteLedger() {
        c.appScope.launch { c.agenda.deleteLedger() }
    }

}

/**
 * The 功課 tab: a window onto what is being counted and, once it is turned on in 設定, onto the 功過格;
 * under them any other 功課 in use, then 定課, each with a ring to mark today done; above them 打卡, the last
 * seven days. Nothing counts days in a row, scores or compares, and nothing sets the user to examine
 * themselves: the ten wholesome deeds are 蓮寶's own rules.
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
    val vessel by vm.vessel.collectAsStateWithLifecycle()
    val pondWindow by vm.pond.collectAsStateWithLifecycle()
    val modules by vm.modules.collectAsStateWithLifecycle()
    val anyLedger by vm.anyLedger.collectAsStateWithLifecycle()
    val checkIns by vm.checkIns.collectAsStateWithLifecycle()
    val checkInOpened by vm.checkInOpened.collectAsStateWithLifecycle()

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
            val list = rememberLazyListState()
            OnTabReselected(Tab.Nianfo) { list.glideToTop() }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list) {
                item { PageTitle(stringResource(R.string.tab_practice)) }

                // 打卡: the last seven days, a lotus on each practised, marked by what was done with nothing more to tap.
                item(key = "check-in") {
                    CheckInStrip(checkIns, checkInOpened, onOpened = vm::checkInOpened, onOpen = { onOpen(Route.PracticeRecords) })
                }

                // One painted area for the practices that are touched (the user, 11-13), each its own and never mixed:
                // the 念佛 counter as it was left, the 放生池, the 功過格, and any game that joins later; which are in
                // sight is chosen here, from the painted ＋. Nothing counts here.
                item(key = "practice-area") {
                    PracticeArea(
                        shown = modules,
                        state = AreaState(
                            name = counter.name,
                            unit = counter.unit,
                            unitWord = counter.unitWordOf(counter.practice),
                            mode = counter.shownMode,
                            today = today[counter.practice] ?: 0,
                            goal = counter.goal,
                            still = vm.stillCounter,
                            pond = pondWindow,
                            vessel = vessel,
                        ),
                        anyLedger = anyLedger,
                        onOpen = { m ->
                            when (m) {
                                PracticeModule.Counter -> onOpen(Route.Counter())
                                PracticeModule.Pond -> onOpen(Route.Pond(Tab.Nianfo))
                                PracticeModule.Ledger -> onOpen(Route.Reflection(vm.todayKey, tab = Tab.Nianfo))
                            }
                        },
                        onShow = vm::show,
                        onDeleteLedger = vm::deleteLedger,
                    )
                }
                // Each other 功課 in use, in its own unit and against its own goal. The rest wait in the counter's picker.
                val others = counter.choices.filter { it != counter.practice && (counter.goalChosen(it) || (lifetime[it] ?: 0L) > 0L) }
                items(others, key = { "t-$it" }) { p ->
                    val n = today[p] ?: 0
                    val goal = counter.goalOf(p)
                    val unit = counter.unitLabel(p)
                    GoalRow(
                        title = LocalInterfaceScript.current(counter.nameOf(p)),
                        lines = listOfNotNull(
                            if (goal > 0) stringResource(R.string.practice_nianfo_goal, number.format(n), number.format(goal), unit)
                            else stringResource(R.string.practice_nianfo, number.format(n), unit),
                            // The whole count only once there is more of it than today's.
                            (lifetime[p] ?: 0L).takeIf { it > n }?.let { stringResource(R.string.nianfo_lifetime, number.format(it), unit) },
                        ),
                        progress = if (goal > 0) (n.toFloat() / goal).coerceAtMost(1f) else null,
                        onClick = {
                            StageOrigin.value = androidx.compose.ui.graphics.TransformOrigin.Center
                            vm.choose(p)
                            onOpen(Route.Counter())
                        },
                        leading = { Icon(LotusIcons.Mala, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(22.dp)) },
                    )
                }
                item {
                    // The bar's ＋ is the one way to add a 定課; the record of what has been done opens from 打卡 at the top.
                    GoalSection(stringResource(R.string.practice_routines), practiceColor ?: Lotus.colors.inkSoft)
                }
                if (practices.isEmpty()) {
                    item {
                        // The bar's ＋ adds one; the empty 蒲團 and the line only say there is none yet.
                        EmptyRoutine(stringResource(R.string.practice_empty))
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
                        onStop = { stopping = o },
                    )
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    stopping?.let { o ->
        // Never done, nothing of the user's lies in the journal, and it simply goes. Done on some day, those days are
        // the user's: stopping keeps them, and taking it from every day is offered beside it, in words.
        val done by produceState<Boolean?>(null, o.item.id) { value = vm.everDone(o) }
        done?.let { kept ->
            AlertDialog(
                onDismissRequest = { stopping = null },
                title = { Text(stringResource(if (kept) R.string.practice_stop_title else R.string.practice_delete_title, o.item.title)) },
                text = {
                    Text(
                        stringResource(
                            when {
                                !kept -> R.string.practice_delete_text
                                o.done -> R.string.practice_stop_text
                                else -> R.string.practice_stop_today_text
                            },
                        ),
                    )
                },
                confirmButton = {
                    Column(horizontalAlignment = Alignment.End) {
                        if (kept) {
                            TextButton(onClick = { stopping = null; vm.stop(o, whole = false) }) { Text(stringResource(R.string.practice_stop)) }
                        }
                        TextButton(onClick = { stopping = null; vm.stop(o, whole = true) }) {
                            Text(stringResource(if (kept) R.string.practice_delete_whole else R.string.item_delete), color = Lotus.colors.fault)
                        }
                        TextButton(onClick = { stopping = null }) { Text(stringResource(R.string.cancel)) }
                    }
                },
            )
        }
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
 * One row, as in Muse's Goals: a mark on the left, the name, and a line or two on where today
 * stands. A long press offers [onStop]; the editor a tap opens holds everything else.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GoalRow(
    title: String,
    lines: List<String>,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    done: Boolean = false,
    progress: Float? = null,
    onStop: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    val stop = stringResource(R.string.practice_remove)
    val press = rememberMenuPress()
    Box(Modifier.menuPress(press)) {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onStop?.let { { open = true } })
                .then(if (onStop != null) Modifier.semantics { customActions = listOf(CustomAccessibilityAction(stop) { onStop(); true }) } else Modifier)
                .padding(start = 4.dp, end = 20.dp, top = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { leading() }
            Column(Modifier.weight(1f).padding(top = 12.dp, start = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
        }
        if (onStop != null) {
            LotusMenu(expanded = open, onDismissRequest = { open = false }, press = press) {
                LotusMenuItem(text = { Text(stop) }, onClick = { open = false; onStop() })
            }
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
