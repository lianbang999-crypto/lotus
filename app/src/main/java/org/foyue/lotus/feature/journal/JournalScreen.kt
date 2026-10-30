package org.foyue.lotus.feature.journal

import org.foyue.lotus.ui.theme.outline
import org.foyue.lotus.ui.theme.onShade
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.ui.components.LocalShell
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.core.dates
import org.foyue.lotus.core.today
import org.foyue.lotus.data.Category
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.data.Sticker
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.StickerArt
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.LocalDarkTheme
import org.foyue.lotus.ui.theme.Lotus
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import org.foyue.lotus.core.FastDays
import org.foyue.lotus.ui.components.Choice

enum class CalendarMode { Month, Week }

/** The weekday names above the month (growing with the font), and the rule under them. */
@Composable
private fun weekdayRow(): Dp = 24.dp * LocalDensity.current.fontScale.coerceAtLeast(1f) + 0.5.dp

/** Where tapped stickers go in a cell, in turn, so a second one does not cover the first. */
private val SPOTS = listOf(0.74f to 0.3f, 0.3f to 0.72f, 0.74f to 0.72f, 0.3f to 0.34f)

/**
 * The month's cells on screen, in root coordinates, to find the day a sticker is dropped on.
 * [bounds] covers whole rows; [clip] is the part of them actually showing.
 */
data class GridGeometry(val bounds: Rect, val days: List<LocalDate>, val rows: Int, val clip: Rect = bounds) {
    /** The day under [p] and where in its cell (0–1, kept off the edges), or null outside the grid. */
    fun hit(p: Offset): Triple<LocalDate, Float, Float>? {
        if (!bounds.contains(p) || !clip.contains(p) || rows == 0) return null
        val cw = bounds.width / 7
        val ch = bounds.height / rows
        val col = ((p.x - bounds.left) / cw).toInt().coerceIn(0, 6)
        val row = ((p.y - bounds.top) / ch).toInt().coerceIn(0, rows - 1)
        val day = days.getOrNull(row * 7 + col) ?: return null
        val fx = ((p.x - bounds.left) - col * cw) / cw
        val fy = ((p.y - bounds.top) - row * ch) / ch
        return Triple(day, fx.coerceIn(0.18f, 0.82f), fy.coerceIn(0.25f, 0.82f))
    }

    /** Where on screen [x], [y] of [day]'s cell is (as [hit] gives them), or null when that is not showing. */
    fun at(day: LocalDate, x: Float, y: Float): Offset? {
        val i = days.indexOf(day)
        if (i < 0 || rows == 0) return null
        val p = Offset(bounds.left + (i % 7 + x) * bounds.width / 7, bounds.top + (i / 7 + y) * bounds.height / rows)
        return p.takeIf { clip.contains(it) }
    }
}

class JournalViewModel(private val c: AppContainer) : ViewModel() {
    val weekStart: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val today: StateFlow<LocalDate> = c.time.dates().stateIn(viewModelScope, SharingStarted.Eagerly, c.time.today())

    private val _mode = MutableStateFlow(CalendarMode.Month)
    val mode: StateFlow<CalendarMode> = _mode.asStateFlow()

    /** A day inside the month or week on screen. */
    private val _anchor = MutableStateFlow(c.time.today())
    val anchor: StateFlow<LocalDate> = _anchor.asStateFlow()

    /** A day the scrolling month should bring into view (arrows, today, a picked date), until it has. */
    private val _goto = MutableStateFlow<LocalDate?>(null)
    val goto: StateFlow<LocalDate?> = _goto.asStateFlow()

    /** The day whose drawer is open over the month, if any. */
    private val _selected = MutableStateFlow<LocalDate?>(null)
    val selected: StateFlow<LocalDate?> = _selected.asStateFlow()

    /** The first and last months with days on screen in the scrolling month. */
    private val _months = MutableStateFlow<Pair<YearMonth, YearMonth>?>(null)

    private val shown = combine(_mode, _anchor, _months) { m, a, months ->
        when (m) {
            // What is on screen, and a month either side for the next scroll; it reloads only when that changes.
            CalendarMode.Month -> (months ?: (YearMonth.from(a) to YearMonth.from(a))).let { (first, last) ->
                listOf(weekStartOf(first.minusMonths(1).atDay(1), weekStart), last.plusMonths(1).atEndOfMonth().plusDays(6))
            }
            CalendarMode.Week -> weekOf(a, weekStart)
        }
    }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val summaries: StateFlow<Map<LocalDate, DaySummary>> = shown
        .flatMapLatest { days -> c.agenda.summaries(days.first(), days.last()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    @OptIn(ExperimentalCoroutinesApi::class)
    val detail: StateFlow<DayDetail?> = _selected
        .flatMapLatest { d -> d?.let { c.agenda.day(it) } ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val categories: StateFlow<Map<String, Category>> = c.agenda.categories()
        .map { list -> list.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun setMode(m: CalendarMode) {
        _mode.value = m
    }

    fun shift(by: Long) {
        when (_mode.value) {
            CalendarMode.Month -> jumpTo(YearMonth.from(_anchor.value).plusMonths(by).atDay(1))
            CalendarMode.Week -> _anchor.value = _anchor.value.plusWeeks(by)
        }
    }

    fun goToday() = jumpTo(today.value)

    fun jumpTo(day: LocalDate) {
        _anchor.value = day
        if (_mode.value == CalendarMode.Month) {
            // Going elsewhere closes the open day, which would otherwise hold the screen on its week.
            _selected.value = null
            _goto.value = day
        }
    }

    /** The scrolling month has brought [goto] into view. */
    fun arrived() {
        _goto.value = null
    }

    /** The months with days on screen, as the user scrolls. */
    fun showing(first: YearMonth, last: YearMonth) {
        _months.value = first to last
    }

    /** The month now filling the screen, as the user scrolls. */
    fun showMonth(month: YearMonth) {
        if (YearMonth.from(_anchor.value) != month) _anchor.value = month.atDay(1)
    }

    /** Opens [day]'s drawer, or closes it with null. */
    fun select(day: LocalDate?) {
        _selected.value = day
    }

    fun setDone(o: Occurrence, done: Boolean) = c.agenda.setDone(o, done)

    val recentStickers: StateFlow<List<String>> = c.agenda.recentStickers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    suspend fun addSticker(day: LocalDate, art: StickerArt, x: Float, y: Float): Sticker = c.agenda.addSticker(day, art.key, x, y)

    fun removeSticker(id: String) {
        viewModelScope.launch { c.agenda.removeSticker(id) }
    }

    fun moveSticker(id: String, day: LocalDate, x: Float, y: Float) {
        viewModelScope.launch { c.agenda.moveSticker(id, day, x, y) }
    }

    fun restoreSticker(sticker: Sticker) {
        viewModelScope.launch { c.agenda.restoreSticker(sticker) }
    }

    val showDaily: StateFlow<Boolean> = c.settings.monthShowsDaily.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val lunar: StateFlow<Boolean> = c.settings.calendarLunar.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val fastDays: StateFlow<FastDays> = c.settings.fastDays.stateIn(viewModelScope, SharingStarted.Eagerly, FastDays.None)

    fun setLunar(on: Boolean) {
        viewModelScope.launch { c.settings.setCalendarLunar(on) }
    }

    fun setFastDays(kind: FastDays) {
        viewModelScope.launch { c.settings.setFastDays(kind) }
    }

    fun setShowDaily(on: Boolean) {
        viewModelScope.launch { c.settings.setMonthShowsDaily(on) }
    }
}

@Composable
fun JournalScreen(
    onOpen: (Route) -> Unit,
    onSelectTab: (Tab) -> Unit,
    /** Opens the quick-add sheet on a day (today with null), optionally starting from a title. */
    onAdd: (LocalDate?, String?) -> Unit = { _, _ -> },
    openStickers: Boolean = false,
    onStickersOpened: () -> Unit = {},
    /** A day something was just added to, to open so it shows. */
    reveal: LocalDate? = null,
    onRevealed: () -> Unit = {},
) {
    val vm = lotusViewModel { JournalViewModel(it) }
    val mode by vm.mode.collectAsStateWithLifecycle()
    val anchor by vm.anchor.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val summaries by vm.summaries.collectAsStateWithLifecycle()
    val showDaily by vm.showDaily.collectAsStateWithLifecycle()
    val lunar by vm.lunar.collectAsStateWithLifecycle()
    val fastDays by vm.fastDays.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val detail by vm.detail.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var jump by remember { mutableStateOf(false) }
    var full by rememberSaveable { mutableStateOf(false) }
    var tray by rememberSaveable { mutableStateOf(false) }
    var drag by remember { mutableStateOf<StickerDrag?>(null) }
    var grid by remember { mutableStateOf<GridGeometry?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    // A sticker just put down or tapped, and where it is, for the small menu over it.
    var placed by remember { mutableStateOf<Pair<Sticker, Offset>?>(null) }
    // The sticker that has just landed, which settles into its place.
    var landed by remember { mutableStateOf<String?>(null) }
    val recent by vm.recentStickers.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    // The lifted sticker floats this far above the finger (as in Lifebear), and lands where it is drawn.
    val lift = with(density) { 56.dp.toPx() }

    LaunchedEffect(reveal) {
        val day = reveal ?: return@LaunchedEffect
        // The month opens the day under its drawer (scrolling it into view); the week turns to it.
        if (mode == CalendarMode.Month) vm.select(day) else vm.jumpTo(day)
        onRevealed()
    }
    LaunchedEffect(openStickers) {
        if (openStickers) {
            vm.setMode(CalendarMode.Month)
            tray = true
            onStickersOpened()
        }
    }
    // As in Lifebear, the tray takes the bottom bar's place while it is out.
    val shell = LocalShell.current
    DisposableEffect(tray) {
        shell.hideTabBar(tray)
        onDispose { shell.hideTabBar(false) }
    }
    BackHandler(enabled = selected != null || tray) {
        when {
            tray -> tray = false
            full -> full = false
            else -> vm.select(null)
        }
    }

    fun place(day: LocalDate, art: StickerArt, x: Float, y: Float) {
        scope.launch {
            val s = vm.addSticker(day, art, x, y)
            landed = s.id
            // As in Lifebear, a small menu where it landed: make a record of it, or take it off again.
            val at = grid?.at(day, x, y)
            if (at != null) {
                placed = s to at
                return@launch
            }
            val r = snackbar.showSnackbar(
                context.getString(R.string.sticker_placed, context.getString(art.label)),
                context.getString(R.string.sticker_undo),
                duration = SnackbarDuration.Short,
            )
            if (r == SnackbarResult.ActionPerformed) vm.removeSticker(s.id)
        }
    }

    fun remove(s: Sticker) {
        vm.removeSticker(s.id)
        scope.launch {
            val name = StickerArt.of(s.key)?.let { context.getString(it.label) }.orEmpty()
            val r = snackbar.showSnackbar(context.getString(R.string.sticker_removed, name), context.getString(R.string.sticker_undo), duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) vm.restoreSticker(s)
        }
    }

    /** A sticker picked up (a light tap in the hand) or carried on. */
    fun carry(d: StickerDrag?) {
        if (drag == null && d != null) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        drag = d
    }

    /** A placed sticker carried to another spot; as Lifebear offers, the move can be taken back. */
    fun move(from: Sticker, day: LocalDate, x: Float, y: Float) {
        vm.moveSticker(from.id, day, x, y)
        landed = from.id
        scope.launch {
            val r = snackbar.showSnackbar(
                context.getString(R.string.sticker_moved, context.getString(R.string.journal_date, day.monthValue, day.dayOfMonth)),
                context.getString(R.string.sticker_undo),
                duration = SnackbarDuration.Short,
            )
            if (r == SnackbarResult.ActionPerformed) vm.moveSticker(from.id, LocalDate.parse(from.date), from.x, from.y)
        }
    }

    /** Where the lifted sticker lands: a new one is placed, a moved one goes there; outside the grid nothing changes. */
    fun drop() {
        drag?.let { d ->
            val hit = grid?.hit(d.finger - Offset(0f, lift))
            haptic.performHapticFeedback(if (hit != null) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
            hit?.let { (day, x, y) ->
                if (d.moving != null) move(d.moving, day, x, y) else place(day, d.art, x, y)
            }
        }
        drag = null
    }

    // The tray stands over the navigation bar the bottom bar used to hold.
    val trayHeight = TRAY_HEIGHT + (if (recent.isEmpty()) TRAY_HINT else 0.dp) +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.boundsInRoot().topLeft }) {
        Column(Modifier.fillMaxSize()) {
            // ＋ adds to the open day, as in Lifebear, or else to today.
            JournalBar(mode, anchor, vm.weekStart, onShift = vm::shift, onAdd = { onAdd(selected, null) }, onMenu = { menu = true }, onJump = { jump = true })

            val swipe = Modifier.pointerInput(mode) {
                val threshold = with(density) { 72.dp.toPx() }
                var dragged = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = { if (abs(dragged) > threshold) vm.shift(if (dragged < 0) 1 else -1) },
                ) { _, dx -> dragged += dx }
            }
            when (mode) {
                CalendarMode.Month -> BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val total = maxHeight
                    val open = selected
                    // Six weeks fill the screen; rows keep their height when a drawer comes up.
                    val header = weekdayRow()
                    val rowHeight = (total - header) / 6
                    val target = when {
                        tray -> trayHeight
                        open == null -> 0.dp
                        // Over the whole page but the chosen week.
                        full -> total - header - rowHeight
                        else -> total * 0.56f
                    }
                    val drawer by animateDpAsState(target, label = "drawer")
                    val rows = remember(vm.weekStart) { WeekRows(vm.weekStart) }
                    val list = rememberLazyListState(initialFirstVisibleItemIndex = rows.indexOf(YearMonth.from(anchor).atDay(1)))
                    val goto by vm.goto.collectAsStateWithLifecycle()
                    val rowPx = with(density) { rowHeight.toPx() }

                    // Load what is on screen.
                    LaunchedEffect(list, rows) {
                        snapshotFlow { list.layoutInfo.visibleItemsInfo.map { it.index } }.collect { shown ->
                            if (shown.isNotEmpty()) vm.showing(YearMonth.from(rows.week(shown.first()).first()), YearMonth.from(rows.week(shown.last()).last()))
                        }
                    }
                    // The header follows the month that fills the screen, or the open day's month.
                    LaunchedEffect(list, rows) {
                        snapshotFlow { selected to list.layoutInfo.visibleItemsInfo.map { it.index } }
                            .map { (day, shown) -> day?.let(YearMonth::from) ?: monthInView(shown.map(rows::week)) }
                            .filterNotNull()
                            .distinctUntilChanged()
                            .collect(vm::showMonth)
                    }
                    // Arrows, today and a picked date: bring the month up from its first week, or the day's own week if the month does not fit.
                    LaunchedEffect(goto) {
                        val d = goto ?: return@LaunchedEffect
                        val start = rows.indexOf(d.withDayOfMonth(1))
                        val row = rows.indexOf(d)
                        val fits = floor((total - header - target) / rowHeight).toInt().coerceAtLeast(1)
                        val to = if (row - start < fits) start else row
                        if (abs(to - list.firstVisibleItemIndex) <= 12) list.animateScrollToItem(to) else list.scrollToItem(to)
                        vm.arrived()
                    }
                    // A drawer coming up keeps the chosen day's week in sight.
                    LaunchedEffect(open, full, tray) {
                        val d = open ?: return@LaunchedEffect
                        val row = rows.indexOf(d)
                        val fits = floor((total - header - target) / rowHeight).toInt().coerceAtLeast(1)
                        val first = list.firstVisibleItemIndex + if (list.firstVisibleItemScrollOffset > rowPx / 2) 1 else 0
                        if (row < first || row >= first + fits) list.animateScrollToItem(row)
                    }
                    Column(Modifier.fillMaxSize()) {
                        MonthView(
                            list = list,
                            rows = rows,
                            rowHeight = rowHeight,
                            fastDays = if (lunar) fastDays else null,
                            today = today,
                            selected = open,
                            categories = categories,
                            // Daily routines fill every cell; the week view and the day drawer still show them.
                            summaries = if (showDaily) summaries else summaries.mapValues { (_, s) -> s.copy(occurrences = s.occurrences.filter { it.item.repeat != Repeat.Daily }) },
                            onDay = { d -> vm.select(if (d == open) null else d) },
                            // While stickers are being put down a long press does not start a record.
                            onNew = if (tray) null else { d -> onAdd(d, null) },
                            onGeometry = { grid = it },
                            // As in Lifebear, a placed sticker answers a tap with its menu and a long press by lifting.
                            stickers = StickerMoves(
                                lifted = drag?.moving?.id,
                                landed = landed,
                                onTap = { st, at -> placed = st to at },
                                onDrag = ::carry,
                                onDrop = ::drop,
                                onLanded = { landed = null },
                            ),
                            modifier = Modifier.height(total - drawer),
                        )
                        if (tray) {
                            StickerTray(
                                recent = recent,
                                hasDay = open != null,
                                onTap = { art ->
                                    val day = open ?: today
                                    val (x, y) = SPOTS[(summaries[day]?.stickers?.size ?: 0) % SPOTS.size]
                                    place(day, art, x, y)
                                },
                                onDrag = ::carry,
                                onDrop = { drop() },
                                onClose = { tray = false },
                                modifier = Modifier.height(drawer),
                            )
                        } else if (open != null && drawer > 0.dp) {
                            DayDrawer(
                                day = open,
                                lunar = if (lunar) lunarLine(open, fastDays) else null,
                                detail = detail,
                                isToday = open == today,
                                categories = categories,
                                full = full,
                                onFull = { full = it },
                                onClose = { full = false; vm.select(null) },
                                onDone = vm::setDone,
                                onOpen = onOpen,
                                onSelectTab = onSelectTab,
                                onAdd = { onAdd(open, null) },
                                onNote = { onAdd(open, it) },
                                onAddSticker = { full = false; tray = true },
                                onRemoveSticker = ::remove,
                                modifier = Modifier.height(drawer),
                            )
                        }
                    }
                }
                CalendarMode.Week -> WeekGrid(
                    days = weekOf(anchor, vm.weekStart),
                    today = today,
                    summaries = summaries,
                    categories = categories,
                    onDay = { onOpen(Route.JournalDay(it.toString())) },
                    onItem = { o -> onOpen(Route.JournalItem(o.item.id, o.day.toString())) },
                    onNew = { d, minutes ->
                        onOpen(Route.JournalItem(null, d.toString(), preset = Preview(Preview.Action.Create, type = RecordType.Event.id, date = d.toString(), time = minutes)))
                    },
                    modifier = Modifier.weight(1f).then(swipe),
                )
            }
        }
        drag?.let { d ->
            val center = d.finger - Offset(0f, lift)
            DraggedSticker(d.art, center - origin, valid = grid?.hit(center) != null)
        }
        placed?.let { (st, at) ->
            val label = StickerArt.of(st.key)?.let { stringResource(it.label) }.orEmpty()
            StickerMenu(
                anchor = at - origin,
                onNote = { placed = null; onAdd(LocalDate.parse(st.date), label) },
                onRemove = { placed = null; remove(st) },
                onDismiss = { placed = null },
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = if (tray) trayHeight + 8.dp else 16.dp))
    }

    if (menu) {
        ViewSheet(
            mode = mode,
            showDaily = showDaily,
            lunar = lunar,
            fastDays = fastDays,
            onLunar = vm::setLunar,
            onFastDays = vm::setFastDays,
            onMode = { vm.setMode(it); vm.select(null); menu = false },
            onToday = { vm.goToday(); menu = false },
            onJump = { menu = false; jump = true },
            onNotes = { menu = false; onOpen(Route.Notes) },
            onCategories = { menu = false; onOpen(Route.Categories) },
            onSearch = { menu = false; onOpen(Route.JournalSearch) },
            onStickers = { menu = false; vm.setMode(CalendarMode.Month); tray = true },
            onShowDaily = vm::setShowDaily,
            onDismiss = { menu = false },
        )
    }
    if (jump) {
        // It starts on the open day, or the month on screen.
        JumpDialog(selected ?: anchor, onPick = { vm.jumpTo(it); jump = false }, onDismiss = { jump = false })
    }
}

/**
 * The journal's one bar, as Lifebear's: the year small over the month, and on the right
 * ＋ and the calendar page that holds the views, today, search and the rest. The month
 * scrolls, so it has no arrows; the week, which turns a page at a time, keeps them.
 * It takes the place of the bar with 蓮寶 on it, to leave the month its height; ≡ stays
 * where it is on every tab.
 */
@Composable
private fun JournalBar(
    mode: CalendarMode,
    anchor: LocalDate,
    weekStart: DayOfWeek,
    onShift: (Long) -> Unit,
    onAdd: () -> Unit,
    onMenu: () -> Unit,
    onJump: () -> Unit,
) {
    val shell = LocalShell.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = shell.openSidePanel) {
            Icon(LotusIcons.Menu, stringResource(R.string.panel_side_open), modifier = Modifier.size(22.dp))
        }
        val days = weekOf(anchor, weekStart)
        // The title takes what the buttons leave, so the week's arrows sit by ＋ and a long range is not cut short.
        // A tap on it picks a date to go to.
        val jumpLabel = stringResource(R.string.journal_jump_to_date)
        Column(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = jumpLabel, onClick = onJump)
                .padding(horizontal = 4.dp)
                .semantics(mergeDescendants = true) { heading() },
        ) {
            Text(
                (if (mode == CalendarMode.Month) anchor.year else days.last().year).toString(),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
            )
            Text(
                if (mode == CalendarMode.Month) stringResource(R.string.journal_month_only, anchor.monthValue) else weekRange(days),
                style = if (mode == CalendarMode.Month) MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (mode == CalendarMode.Week) {
            IconButton(onClick = { onShift(-1) }) {
                Icon(LotusIcons.ChevronLeft, stringResource(R.string.journal_previous), tint = Lotus.colors.inkFaint)
            }
            IconButton(onClick = { onShift(1) }) {
                Icon(LotusIcons.ChevronRight, stringResource(R.string.journal_next), tint = Lotus.colors.inkFaint)
            }
        }
        IconButton(onClick = onAdd) {
            Icon(LotusIcons.Plus, stringResource(R.string.quick_add), tint = Lotus.colors.ink)
        }
        IconButton(onClick = onMenu) {
            CalendarGlyph(if (mode == CalendarMode.Month) "31" else "7", contentDescription = stringResource(R.string.journal_view_menu), size = 28.dp)
        }
    }
}

/** A desk-calendar page with the view's number on it (31 for the month, 7 for the week). */
@Composable
private fun CalendarGlyph(number: String, contentDescription: String?, size: Dp = 30.dp) {
    Box(
        Modifier.size(size).semantics { if (contentDescription != null) this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(LotusIcons.CalendarPage, null, tint = Lotus.colors.ink, modifier = Modifier.size(size))
        Text(number, fontSize = 10.sp * (size / 30.dp), lineHeight = 10.sp * (size / 30.dp), fontWeight = FontWeight.Bold, color = Lotus.colors.ink, modifier = Modifier.padding(top = size / 5))
    }
}

@Composable
private fun weekRange(days: List<LocalDate>): String {
    val (first, last) = days.first() to days.last()
    // 10月25日 – 31日, or 10月28日 – 11月3日 across a month end.
    val end = if (first.month == last.month) stringResource(R.string.journal_day_only, last.dayOfMonth) else shortDate(last)
    return shortDate(first) + " – " + end
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewSheet(
    mode: CalendarMode,
    showDaily: Boolean,
    lunar: Boolean,
    fastDays: FastDays,
    onLunar: (Boolean) -> Unit,
    onFastDays: (FastDays) -> Unit,
    onMode: (CalendarMode) -> Unit,
    onToday: () -> Unit,
    onJump: () -> Unit,
    onNotes: () -> Unit,
    onCategories: () -> Unit,
    onSearch: () -> Unit,
    onStickers: () -> Unit,
    onShowDaily: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Row(
            Modifier
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Lotus.colors.accentSoft)
                .clickable(role = Role.Button, onClick = onSearch)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(LotusIcons.Search, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.journal_search_hint), color = Lotus.colors.inkFaint, modifier = Modifier.padding(start = 10.dp))
        }
        SheetOption(stringResource(R.string.journal_mode_month), { CalendarGlyph("31", null) }, mode == CalendarMode.Month) { onMode(CalendarMode.Month) }
        SheetOption(stringResource(R.string.journal_mode_week), { CalendarGlyph("7", null) }, mode == CalendarMode.Week) { onMode(CalendarMode.Week) }
        Hairline()
        SheetOption(stringResource(R.string.journal_today), { Icon(LotusIcons.CalendarDue, null) }, onClick = onToday)
        SheetOption(stringResource(R.string.journal_jump_to_date), { Icon(LotusIcons.CalendarSearch, null) }, onClick = onJump)
        SheetOption(stringResource(R.string.stickers), { Icon(LotusIcons.MoodSmile, null) }, onClick = onStickers)
        SheetOption(stringResource(R.string.notes_title), { Icon(LotusIcons.FilePencil, null) }, onClick = onNotes)
        SheetOption(stringResource(R.string.journal_categories), { Icon(LotusIcons.Tag, null) }, onClick = onCategories)
        Hairline()
        ListItem(
            headlineContent = { Text(stringResource(R.string.journal_show_daily)) },
            trailingContent = { Switch(checked = showDaily, onCheckedChange = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable(role = Role.Switch) { onShowDaily(!showDaily) },
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.journal_lunar)) },
            supportingContent = { Text(stringResource(R.string.journal_lunar_hint)) },
            trailingContent = { Switch(checked = lunar, onCheckedChange = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable(role = Role.Switch) { onLunar(!lunar) },
        )
        if (lunar) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.fast_days), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(end = 4.dp))
                FastDays.entries.forEach { k -> Choice(stringResource(k.label()), fastDays == k) { onFastDays(k) } }
            }
        }
        Spacer(Modifier.navigationBarsPadding().height(12.dp))
    }
}

@Composable
private fun SheetOption(text: String, icon: @Composable () -> Unit, selected: Boolean = false, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(text, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
        leadingContent = icon,
        trailingContent = if (selected) ({ Icon(LotusIcons.Check, null) }) else null,
        colors = ListItemDefaults.colors(containerColor = if (selected) Lotus.colors.accentSoft else Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick).semantics { this.selected = selected },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JumpDialog(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } ?: onDismiss()
            }) { Text(stringResource(R.string.journal_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.journal_cancel)) } },
    ) { DatePicker(state) }
}

@Composable
private fun weekdayColor(day: DayOfWeek): Color = when (day) {
    DayOfWeek.SUNDAY -> Lotus.colors.sunday
    DayOfWeek.SATURDAY -> Lotus.colors.saturday
    else -> Lotus.colors.inkFaint
}

/**
 * The month as Lifebear shows it: week after week in one scrolling list that settles on a
 * row, months taking turns on white and grey with their number large and faint behind
 * them. Events are solid bars in their category colour, to-dos a ring and a title; what
 * does not fit shows as +N. Tapping a day opens its drawer; a long press adds an item.
 */
@Composable
private fun MonthView(
    list: LazyListState,
    rows: WeekRows,
    rowHeight: Dp,
    /** The fast days to mark, or null when lunar dates are off. */
    fastDays: FastDays?,
    today: LocalDate,
    selected: LocalDate?,
    categories: Map<String, Category>,
    summaries: Map<LocalDate, DaySummary>,
    onDay: (LocalDate) -> Unit,
    /** A long press on a day, or null while it means nothing. */
    onNew: ((LocalDate) -> Unit)?,
    onGeometry: (GridGeometry) -> Unit,
    stickers: StickerMoves,
    modifier: Modifier,
) {
    var viewport by remember { mutableStateOf(Rect.Zero) }
    // Where the rows on screen are, for stickers dropped on them; it changes as the list scrolls.
    LaunchedEffect(list, viewport) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.map { Triple(it.index, it.offset, it.size) } }.collect { shown ->
            if (shown.isEmpty() || viewport == Rect.Zero) return@collect
            val (first, top, _) = shown.first()
            val (last, bottom, size) = shown.last()
            onGeometry(
                GridGeometry(
                    Rect(viewport.left, viewport.top + top, viewport.right, viewport.top + bottom + size),
                    (first..last).flatMap(rows::week),
                    last - first + 1,
                    clip = viewport,
                ),
            )
        }
    }
    val fontScale = LocalDensity.current.fontScale
    val line = 17.dp * fontScale.coerceAtLeast(1f)
    // Room for the date and the footer; the rest holds bars.
    val capacity = floor((rowHeight - 22.dp * fontScale - 16.dp * fontScale - 6.dp) / (line + 2.dp)).toInt().coerceAtLeast(0)
    val measurer = rememberTextMeasurer()
    val watermark = TextStyle(
        fontSize = with(LocalDensity.current) { (rowHeight * 0.9f).toSp() },
        fontWeight = FontWeight.Bold,
        color = Lotus.colors.ink.copy(alpha = 0.07f),
    )
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(weekdayRow() - 0.5.dp), verticalAlignment = Alignment.CenterVertically) {
            rows.week(0).forEach { d ->
                Text(
                    weekdayNarrow(d.dayOfWeek),
                    style = MaterialTheme.typography.labelSmall,
                    color = weekdayColor(d.dayOfWeek),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Hairline()
        LazyColumn(
            state = list,
            flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Start),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onGloballyPositioned { viewport = it.boundsInRoot() }
                // The faint numbers belong to the rows; none spills over the header.
                .clipToBounds()
                .drawWithContent {
                    drawContent()
                    // Each month's number, large and faint, in the middle of its weeks.
                    val shown = list.layoutInfo.visibleItemsInfo
                    if (shown.isEmpty()) return@drawWithContent
                    val first = shown.first()
                    val rowPx = rowHeight.toPx()
                    shown.flatMap { rows.week(it.index) }.map { YearMonth.from(it) }.distinct().forEach { m ->
                        val a = rows.indexOf(m.atDay(1))
                        val b = rows.indexOf(m.atEndOfMonth())
                        val mid = first.offset + ((a + b + 1) / 2f - first.index) * rowPx
                        val text = measurer.measure(m.monthValue.toString(), watermark)
                        drawText(text, topLeft = Offset((size.width - text.size.width) / 2, mid - text.size.height / 2))
                    }
                },
        ) {
            items(rows.count, key = { it }) { i ->
                val week = rows.week(i)
                val labels = remember(i, fastDays) { week.map { d -> fastDays?.let { lunarLabel(d, it) } } }
                Row(Modifier.fillMaxWidth().height(rowHeight)) {
                    week.forEachIndexed { col, d ->
                        DayCell(
                            day = d,
                            lunar = labels[col],
                            shaded = shadedMonth(d),
                            isToday = d == today,
                            isSelected = d == selected,
                            lastColumn = col == week.lastIndex,
                            summary = summaries[d],
                            categories = categories,
                            capacity = capacity,
                            line = line,
                            onClick = { onDay(d) },
                            onLongClick = onNew?.let { n -> { n(d) } },
                            stickers = stickers,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DayCell(
    day: LocalDate,
    lunar: LunarLabel?,
    shaded: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    lastColumn: Boolean,
    summary: DaySummary?,
    categories: Map<String, Category>,
    capacity: Int,
    line: Dp,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    stickers: StickerMoves,
    modifier: Modifier,
) {
    val describe = cellDescription(day, summary, lunar)
    val rule = Lotus.colors.hairline
    val occ = summary?.occurrences.orEmpty()
    // A cell too short for any line (the drawer is open) shows a dot per item instead.
    val dots = capacity == 0
    // A holy day takes a line of its own under the date.
    val holyLine = lunar?.holy == true && !dots
    val room = if (holyLine) capacity - 1 else capacity
    // When some must be left out, the last line gives way to "+N".
    val shown = if (dots) emptyList() else if (occ.size > room) occ.take((room - 1).coerceAtLeast(0)) else occ
    val hidden = if (dots) 0 else occ.size - shown.size
    Box(
        modifier
            // The open day is filled grey inside its ink frame, as in Lifebear.
            .background(if (isSelected) Lotus.colors.hairline else if (shaded) Lotus.colors.quiet else Color.Transparent)
            .drawBehind {
                val w = 0.5.dp.toPx()
                drawLine(rule, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), w)
                if (!lastColumn) drawLine(rule, Offset(size.width - w / 2, 0f), Offset(size.width - w / 2, size.height), w)
            }
            .then(if (isSelected) Modifier.border(2.dp, Lotus.colors.accent) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics(mergeDescendants = true) { contentDescription = describe; this.selected = isSelected },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 2.dp, vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .padding(start = 1.dp)
                    .heightIn(min = 20.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isToday) Lotus.colors.accent else Color.Transparent)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    day.dayOfMonth.toString(),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                    color = when {
                        isToday -> Lotus.colors.paper
                        day.dayOfWeek == DayOfWeek.SUNDAY -> Lotus.colors.sunday
                        day.dayOfWeek == DayOfWeek.SATURDAY -> Lotus.colors.saturday
                        else -> Lotus.colors.ink
                    },
                )
            }
            // The lunar day beside the date; a fast day or a holy day in the lotus colour.
            if (lunar != null && !holyLine) {
                Text(
                    lunar.text,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    color = if (lunar.holy || lunar.fast) Lotus.colors.lotus else Lotus.colors.inkFaint,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.padding(start = 2.dp),
                )
            }
            }
            if (holyLine && lunar != null) {
                Text(
                    lunar.text,
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Lotus.colors.lotus,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.padding(start = 3.dp),
                )
            }
            shown.forEach { o -> CellLine(o, categoryColor(o.item, categories), line) }
            if (dots && occ.isNotEmpty()) {
                Row(Modifier.padding(start = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    occ.take(5).forEach { o ->
                        val color = categoryColor(o.item, categories)
                        Box(Modifier.size(6.dp).clip(CircleShape).background(if (o.done) Color.Transparent else color).border(1.dp, outline(color), CircleShape))
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (summary != null && (summary.recited > 0 || hidden > 0 || summary.hasWriting)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (summary.recited > 0) {
                        Text(
                            compactCount(summary.recited, stringResource(R.string.ten_thousand)),
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            color = Lotus.colors.inkFaint,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (summary.hasWriting) {
                        Box(Modifier.padding(start = 3.dp).size(5.dp).clip(CircleShape).background(Lotus.colors.inkFaint))
                    }
                    Spacer(Modifier.weight(1f))
                    if (hidden > 0) {
                        Text(
                            "+$hidden",
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Lotus.colors.paper,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.clip(RoundedCornerShape(3.dp)).background(Lotus.colors.inkFaint).padding(horizontal = 3.dp),
                        )
                    }
                }
            }
        }
        // Stickers sit where they were put, over the cell like on paper.
        summary?.stickers.orEmpty().take(3).forEach { st ->
            StickerArt.of(st.key)?.let { art ->
                PlacedSticker(
                    st,
                    art,
                    size = if (dots) 16.dp else 24.dp,
                    moves = stickers,
                    modifier = Modifier.align(BiasAlignment(st.x * 2 - 1, st.y * 2 - 1)),
                )
            }
        }
    }
}

/** What a month cell needs for its stickers: a tap opens a sticker's menu, a long press lifts it, and one just put down settles. */
class StickerMoves(
    val lifted: String?,
    val landed: String?,
    val onTap: (Sticker, Offset) -> Unit,
    val onDrag: (StickerDrag?) -> Unit,
    val onDrop: () -> Unit,
    val onLanded: () -> Unit,
)

/**
 * A sticker on a day. As in Lifebear, a tap brings its little menu and a press held lifts it to
 * carry to another day; it hides while it is carried. One that has just landed is set down like
 * a stamp: a touch larger, then into its place.
 */
@Composable
private fun PlacedSticker(st: Sticker, art: StickerArt, size: Dp, moves: StickerMoves, modifier: Modifier) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val m by rememberUpdatedState(moves)
    val scale = remember { Animatable(1f) }
    val fresh = moves.landed == st.id
    LaunchedEffect(fresh, st.date, st.x, st.y) {
        if (!fresh) return@LaunchedEffect
        scale.snapTo(1.3f)
        scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
        m.onLanded()
    }
    Image(
        painterResource(art.image),
        null,
        modifier
            .size(size)
            .onGloballyPositioned { bounds = it.boundsInRoot() }
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                alpha = if (moves.lifted == st.id) 0f else 1f
            }
            .stickerGestures(
                key = st.id,
                origin = { bounds.topLeft },
                onTap = { m.onTap(st, bounds.center) },
                onLift = { m.onDrag(StickerDrag(art, it, moving = st)) },
                onMove = { m.onDrag(StickerDrag(art, it, moving = st)) },
                onDrop = { m.onDrop() },
                onCancel = { m.onDrag(null) },
            ),
    )
}

private val DaySummary.hasWriting: Boolean get() = read + notes + diaries > 0 || reflected

/** One item in a month cell: an event as a solid bar, a to-do as a ring and its title. */
@Composable
private fun CellLine(o: Occurrence, color: Color, line: Dp) {
    if (o.item.kind == RecordType.Event) {
        Text(
            o.item.title,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Bold,
            color = onShade(color),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier
                .fillMaxWidth()
                .height(line)
                .clip(RoundedCornerShape(2.dp))
                .background(color)
                .padding(horizontal = 3.dp, vertical = 1.dp),
        )
    } else {
        Row(Modifier.fillMaxWidth().height(line).padding(horizontal = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (o.done) color else Color.Transparent)
                    .border(1.4.dp, outline(color), CircleShape),
            )
            Text(
                o.item.title,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (o.done) Lotus.colors.inkFaint else Lotus.colors.ink,
                textDecoration = if (o.done) TextDecoration.LineThrough else null,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.padding(start = 2.dp),
            )
        }
    }
}

/**
 * The selected day, rising from the bottom while the month stays in view. Drag
 * the handle up for the whole day (the month keeps its selected week), down to close.
 */
@Composable
private fun DayDrawer(
    day: LocalDate,
    /** 農曆… under the date, or null when lunar dates are off. */
    lunar: String?,
    detail: DayDetail?,
    isToday: Boolean,
    categories: Map<String, Category>,
    full: Boolean,
    onFull: (Boolean) -> Unit,
    onClose: () -> Unit,
    onDone: (Occurrence, Boolean) -> Unit,
    onOpen: (Route) -> Unit,
    onSelectTab: (Tab) -> Unit,
    onAdd: () -> Unit,
    /** 記一筆 under a sticker: a new record named after it. */
    onNote: (String) -> Unit,
    onAddSticker: () -> Unit,
    onRemoveSticker: (Sticker) -> Unit,
    modifier: Modifier,
) {
    var dragged by remember { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 48.dp.toPx() }
    val expand = stringResource(R.string.journal_expand_day)
    val collapse = stringResource(R.string.journal_close_day)
    val shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
    Column(
        modifier
            .fillMaxWidth()
            .shadow(12.dp, shape, clip = false)
            .clip(shape)
            // A shadow does not show on a dark ground; a lighter surface does.
            .background(if (LocalDarkTheme.current) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.background),
    ) {
        // The whole head drags, not only the handle: up for the whole day, down to go back or close.
        Column(
            Modifier.draggable(
                rememberDraggableState { dragged += it },
                Orientation.Vertical,
                onDragStarted = { dragged = 0f },
                onDragStopped = {
                    when {
                        dragged < -threshold -> onFull(true)
                        dragged > threshold && full -> onFull(false)
                        dragged > threshold -> onClose()
                    }
                },
            ),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .clickable { onFull(!full) }
                    .semantics { onClick(if (full) collapse else expand) { onFull(!full); true } },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(Lotus.colors.hairline))
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(dayTitle(day), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                if (isToday) {
                    Text(stringResource(R.string.journal_today), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, modifier = Modifier.padding(start = 8.dp))
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onAdd) {
                    Icon(LotusIcons.Plus, stringResource(R.string.journal_add_on_day))
                }
                IconButton(onClick = onClose) {
                    Icon(LotusIcons.Close, stringResource(R.string.journal_close_day), tint = Lotus.colors.inkFaint)
                }
            }
            if (lunar != null) {
                Text(
                    lunar,
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkSoft,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                )
            }
        }
        Hairline()
        if (detail != null) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                dayEntries(day, detail, isToday, categories, onDone, onOpen, onSelectTab, onAddSticker = onAddSticker, onRemoveSticker = onRemoveSticker, onAdd = onAdd, onNote = onNote)
            }
        }
    }
}

@Composable
private fun cellDescription(day: LocalDate, summary: DaySummary?, lunar: LunarLabel?): String {
    val parts = mutableListOf(dayTitle(day))
    if (lunar != null) lunarLine(day, lunar.fast)?.let { parts += it }
    if (summary != null) {
        if (summary.occurrences.isNotEmpty()) parts += summary.occurrences.joinToString("、") { it.item.title }
        if (summary.recited > 0) parts += stringResource(R.string.journal_cell_recited, summary.recited)
        if (summary.hasWriting) parts += stringResource(R.string.journal_has_records)
        summary.stickers.mapNotNull { StickerArt.of(it.key) }.forEach { parts += stringResource(it.label) }
    }
    return parts.joinToString("，")
}
