package org.foyue.lotus.feature.journal

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Today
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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

enum class CalendarMode { Month, Week }

private val TRAY_HEIGHT = 248.dp

/** Where tapped stickers go in a cell, in turn, so a second one does not cover the first. */
private val SPOTS = listOf(0.74f to 0.3f, 0.3f to 0.72f, 0.74f to 0.72f, 0.3f to 0.34f)

/** The month's cells on screen, in root coordinates, to find the day a sticker is dropped on. */
data class GridGeometry(val bounds: Rect, val days: List<LocalDate>, val rows: Int) {
    /** The day under [p] and where in its cell (0–1, kept off the edges), or null outside the grid. */
    fun hit(p: Offset): Triple<LocalDate, Float, Float>? {
        if (!bounds.contains(p) || rows == 0) return null
        val cw = bounds.width / 7
        val ch = bounds.height / rows
        val col = ((p.x - bounds.left) / cw).toInt().coerceIn(0, 6)
        val row = ((p.y - bounds.top) / ch).toInt().coerceIn(0, rows - 1)
        val day = days.getOrNull(row * 7 + col) ?: return null
        val fx = ((p.x - bounds.left) - col * cw) / cw
        val fy = ((p.y - bounds.top) - row * ch) / ch
        return Triple(day, fx.coerceIn(0.18f, 0.82f), fy.coerceIn(0.25f, 0.82f))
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

    /** The day whose drawer is open over the month, if any. */
    private val _selected = MutableStateFlow<LocalDate?>(null)
    val selected: StateFlow<LocalDate?> = _selected.asStateFlow()

    private val shown = combine(_mode, _anchor) { m, a ->
        when (m) {
            CalendarMode.Month -> monthWeeks(YearMonth.from(a), weekStart).flatten()
            CalendarMode.Week -> weekOf(a, weekStart)
        }
    }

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
        _anchor.value = when (_mode.value) {
            CalendarMode.Month -> _anchor.value.plusMonths(by)
            CalendarMode.Week -> _anchor.value.plusWeeks(by)
        }
    }

    fun goToday() = jumpTo(today.value)

    fun jumpTo(day: LocalDate) {
        _anchor.value = day
    }

    /** Opens [day]'s drawer, or closes it with null. A day of another month brings that month up. */
    fun select(day: LocalDate?) {
        _selected.value = day
        if (day != null && _mode.value == CalendarMode.Month && YearMonth.from(day) != YearMonth.from(_anchor.value)) _anchor.value = day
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

    fun setShowDaily(on: Boolean) {
        viewModelScope.launch { c.settings.setMonthShowsDaily(on) }
    }
}

@Composable
fun JournalScreen(onOpen: (Route) -> Unit, onSelectTab: (Tab) -> Unit, openStickers: Boolean = false, onStickersOpened: () -> Unit = {}) {
    val vm = lotusViewModel { JournalViewModel(it) }
    val mode by vm.mode.collectAsStateWithLifecycle()
    val anchor by vm.anchor.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val summaries by vm.summaries.collectAsStateWithLifecycle()
    val showDaily by vm.showDaily.collectAsStateWithLifecycle()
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
    val recent by vm.recentStickers.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current
    // The lifted sticker floats this far above the finger (as in Lifebear), and lands where it is drawn.
    val lift = with(density) { 56.dp.toPx() }

    LaunchedEffect(openStickers) {
        if (openStickers) {
            vm.setMode(CalendarMode.Month)
            tray = true
            onStickersOpened()
        }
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

    /** Where the lifted sticker lands: a new one is placed, a moved one goes there; outside the grid nothing changes. */
    fun drop() {
        drag?.let { d ->
            grid?.hit(d.finger - Offset(0f, lift))?.let { (day, x, y) ->
                if (d.moving != null) vm.moveSticker(d.moving.id, day, x, y) else place(day, d.art, x, y)
            }
        }
        drag = null
    }

    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.boundsInRoot().topLeft }) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Header(mode, anchor, vm.weekStart, onShift = vm::shift, onMenu = { menu = true })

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
                    val drawer by animateDpAsState(
                        when {
                            tray -> TRAY_HEIGHT
                            open == null -> 0.dp
                            full -> total - 132.dp
                            else -> total * 0.56f
                        },
                        label = "drawer",
                    )
                    Column(Modifier.fillMaxSize()) {
                        MonthView(
                            month = YearMonth.from(anchor),
                            weekStart = vm.weekStart,
                            today = today,
                            selected = open,
                            onlySelectedWeek = open != null && full,
                            categories = categories,
                            // Daily routines fill every cell; the week view and the day drawer still show them.
                            summaries = if (showDaily) summaries else summaries.mapValues { (_, s) -> s.copy(occurrences = s.occurrences.filter { it.item.repeat != Repeat.Daily }) },
                            onDay = { d -> vm.select(if (d == open) null else d) },
                            onNew = { d -> onOpen(Route.JournalItem(null, d.toString())) },
                            onGeometry = { grid = it },
                            // In sticker mode a placed sticker can be held and dragged elsewhere.
                            stickers = if (tray) StickerMoves(lifted = drag?.moving?.id, onDrag = { drag = it }, onDrop = ::drop) else null,
                            modifier = Modifier.height(total - drawer).then(swipe),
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
                                onDrag = { drag = it },
                                onDrop = { drop() },
                                onClose = { tray = false },
                                modifier = Modifier.height(drawer),
                            )
                        } else if (open != null && drawer > 0.dp) {
                            DayDrawer(
                                day = open,
                                detail = detail,
                                isToday = open == today,
                                categories = categories,
                                full = full,
                                onFull = { full = it },
                                onClose = { full = false; vm.select(null) },
                                onDone = vm::setDone,
                                onOpen = onOpen,
                                onSelectTab = onSelectTab,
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
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = if (tray) TRAY_HEIGHT + 8.dp else 16.dp))
    }

    if (menu) {
        ViewSheet(
            mode = mode,
            showDaily = showDaily,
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
        JumpDialog(anchor, onPick = { vm.jumpTo(it); jump = false }, onDismiss = { jump = false })
    }
}

@Composable
private fun Header(mode: CalendarMode, anchor: LocalDate, weekStart: DayOfWeek, onShift: (Long) -> Unit, onMenu: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
        val days = weekOf(anchor, weekStart)
        Column(Modifier.widthIn(max = 240.dp)) {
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
        IconButton(onClick = { onShift(-1) }) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.journal_previous), tint = Lotus.colors.inkFaint)
        }
        IconButton(onClick = { onShift(1) }) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.journal_next), tint = Lotus.colors.inkFaint)
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onMenu, modifier = Modifier.size(52.dp)) {
            CalendarGlyph(if (mode == CalendarMode.Month) "31" else "7", contentDescription = stringResource(R.string.journal_view_menu))
        }
    }
}

/** A desk-calendar page with the view's number on it (31 for the month, 7 for the week). */
@Composable
private fun CalendarGlyph(number: String, contentDescription: String?) {
    Box(
        Modifier.size(30.dp).semantics { if (contentDescription != null) this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(LotusIcons.CalendarPage, null, tint = Lotus.colors.ink, modifier = Modifier.size(30.dp))
        Text(number, fontSize = 10.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold, color = Lotus.colors.ink, modifier = Modifier.padding(top = 6.dp))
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
            Icon(Icons.Outlined.Search, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.journal_search_hint), color = Lotus.colors.inkFaint, modifier = Modifier.padding(start = 10.dp))
        }
        SheetOption(stringResource(R.string.journal_mode_month), { CalendarGlyph("31", null) }, mode == CalendarMode.Month) { onMode(CalendarMode.Month) }
        SheetOption(stringResource(R.string.journal_mode_week), { CalendarGlyph("7", null) }, mode == CalendarMode.Week) { onMode(CalendarMode.Week) }
        Hairline()
        SheetOption(stringResource(R.string.journal_today), { Icon(Icons.Outlined.Today, null) }, onClick = onToday)
        SheetOption(stringResource(R.string.journal_jump_to_date), { Icon(Icons.Outlined.Event, null) }, onClick = onJump)
        SheetOption(stringResource(R.string.stickers), { Icon(Icons.Outlined.EmojiEmotions, null) }, onClick = onStickers)
        SheetOption(stringResource(R.string.notes_title), { Icon(Icons.Outlined.EditNote, null) }, onClick = onNotes)
        SheetOption(stringResource(R.string.journal_categories), { Icon(Icons.AutoMirrored.Outlined.Label, null) }, onClick = onCategories)
        Hairline()
        ListItem(
            headlineContent = { Text(stringResource(R.string.journal_show_daily)) },
            trailingContent = { Switch(checked = showDaily, onCheckedChange = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable(role = Role.Switch) { onShowDaily(!showDaily) },
        )
        Spacer(Modifier.navigationBarsPadding().height(12.dp))
    }
}

@Composable
private fun SheetOption(text: String, icon: @Composable () -> Unit, selected: Boolean = false, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(text, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
        leadingContent = icon,
        trailingContent = if (selected) ({ Icon(Icons.Outlined.Check, null) }) else null,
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
 * The month as a full-width grid with hairline rules. Events are solid bars in
 * their category colour, to-dos a ring and a title; what does not fit shows as +N.
 * Tapping a day opens its drawer; a long press adds an item on that day.
 */
@Composable
private fun MonthView(
    month: YearMonth,
    weekStart: DayOfWeek,
    today: LocalDate,
    selected: LocalDate?,
    onlySelectedWeek: Boolean,
    categories: Map<String, Category>,
    summaries: Map<LocalDate, DaySummary>,
    onDay: (LocalDate) -> Unit,
    onNew: (LocalDate) -> Unit,
    onGeometry: (GridGeometry) -> Unit,
    stickers: StickerMoves?,
    modifier: Modifier,
) {
    val all = monthWeeks(month, weekStart)
    val weeks = if (onlySelectedWeek && selected != null) all.filter { selected in it }.ifEmpty { all } else all
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
            all.first().forEach { d ->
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
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { onGeometry(GridGeometry(it.boundsInRoot(), weeks.flatten(), weeks.size)) }) {
            val fontScale = LocalDensity.current.fontScale
            val line = 17.dp * fontScale.coerceAtLeast(1f)
            val rowHeight = maxHeight / weeks.size
            // Room for the date and the footer; the rest holds bars.
            val capacity = floor((rowHeight - 22.dp * fontScale - 16.dp * fontScale - 6.dp) / (line + 2.dp)).toInt().coerceAtLeast(0)
            Column(Modifier.fillMaxSize()) {
                weeks.forEach { week ->
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        week.forEachIndexed { i, d ->
                            DayCell(
                                day = d,
                                inMonth = YearMonth.from(d) == month,
                                isToday = d == today,
                                isSelected = d == selected,
                                lastColumn = i == week.lastIndex,
                                summary = summaries[d],
                                categories = categories,
                                capacity = capacity,
                                line = line,
                                onClick = { onDay(d) },
                                onLongClick = if (stickers == null) ({ onNew(d) }) else null,
                                stickers = stickers,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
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
    inMonth: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    lastColumn: Boolean,
    summary: DaySummary?,
    categories: Map<String, Category>,
    capacity: Int,
    line: Dp,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    stickers: StickerMoves?,
    modifier: Modifier,
) {
    val describe = cellDescription(day, summary)
    val rule = Lotus.colors.hairline
    val occ = summary?.occurrences.orEmpty()
    // A cell too short for any line (the drawer is open) shows a dot per item instead.
    val dots = capacity == 0
    // When some must be left out, the last line gives way to "+N".
    val shown = if (dots) emptyList() else if (occ.size > capacity) occ.take((capacity - 1).coerceAtLeast(0)) else occ
    val hidden = if (dots) 0 else occ.size - shown.size
    Box(
        modifier
            .background(if (inMonth) Color.Transparent else Lotus.colors.quiet)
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
                        !inMonth -> Lotus.colors.inkFaint
                        day.dayOfWeek == DayOfWeek.SUNDAY -> Lotus.colors.sunday
                        day.dayOfWeek == DayOfWeek.SATURDAY -> Lotus.colors.saturday
                        else -> Lotus.colors.ink
                    },
                )
            }
            shown.forEach { o -> CellLine(o, categoryColor(o.item, categories), line) }
            if (dots && occ.isNotEmpty()) {
                Row(Modifier.padding(start = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    occ.take(5).forEach { o ->
                        val color = categoryColor(o.item, categories)
                        Box(Modifier.size(6.dp).clip(CircleShape).background(if (o.done) Color.Transparent else color).border(1.dp, color, CircleShape))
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

/** What a month cell needs to let its stickers be lifted and moved (sticker mode only). */
class StickerMoves(val lifted: String?, val onDrag: (StickerDrag?) -> Unit, val onDrop: () -> Unit)

/** A sticker on a day. In sticker mode, press and hold to lift it; it hides while it is carried. */
@Composable
private fun PlacedSticker(st: Sticker, art: StickerArt, size: Dp, moves: StickerMoves?, modifier: Modifier) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val drag by rememberUpdatedState(moves?.onDrag)
    val drop by rememberUpdatedState(moves?.onDrop)
    Image(
        painterResource(art.image),
        null,
        modifier
            // A 48dp touch area around the small picture while it can be moved.
            .then(if (moves != null) Modifier.size(48.dp).padding((48.dp - size) / 2) else Modifier.size(size))
            .alpha(if (moves?.lifted == st.id) 0f else 1f)
            .onGloballyPositioned { origin = it.boundsInRoot().topLeft }
            .then(
                if (moves == null) Modifier else Modifier.pointerInput(st.id) {
                    var finger = Offset.Zero
                    detectDragGesturesAfterLongPress(
                        onDragStart = { at -> finger = origin + at; drag?.invoke(StickerDrag(art, finger, moving = st)) },
                        onDrag = { change, delta -> change.consume(); finger += delta; drag?.invoke(StickerDrag(art, finger, moving = st)) },
                        onDragEnd = { drop?.invoke() },
                        onDragCancel = { drag?.invoke(null) },
                    )
                },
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
            color = Color.White,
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
                    .border(1.4.dp, color, CircleShape),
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
    detail: DayDetail?,
    isToday: Boolean,
    categories: Map<String, Category>,
    full: Boolean,
    onFull: (Boolean) -> Unit,
    onClose: () -> Unit,
    onDone: (Occurrence, Boolean) -> Unit,
    onOpen: (Route) -> Unit,
    onSelectTab: (Tab) -> Unit,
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
        Box(
            Modifier
                .fillMaxWidth()
                .height(24.dp)
                .draggable(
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
                )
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
            IconButton(onClick = { onOpen(Route.JournalItem(null, day.toString())) }) {
                Icon(LotusIcons.Plus, stringResource(R.string.journal_add_on_day))
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.Close, stringResource(R.string.journal_close_day), tint = Lotus.colors.inkFaint)
            }
        }
        Hairline()
        if (detail != null) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                dayEntries(day, detail, isToday, categories, onDone, onOpen, onSelectTab, onAddSticker = onAddSticker, onRemoveSticker = onRemoveSticker)
            }
        }
    }
}

@Composable
private fun cellDescription(day: LocalDate, summary: DaySummary?): String {
    val parts = mutableListOf(dayTitle(day))
    if (summary != null) {
        if (summary.occurrences.isNotEmpty()) parts += summary.occurrences.joinToString("、") { it.item.title }
        if (summary.recited > 0) parts += stringResource(R.string.journal_cell_recited, summary.recited)
        if (summary.hasWriting) parts += stringResource(R.string.journal_has_records)
        summary.stickers.mapNotNull { StickerArt.of(it.key) }.forEach { parts += stringResource(it.label) }
    }
    return parts.joinToString("，")
}
