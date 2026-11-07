package org.foyue.lotus.feature.journal

import androidx.compose.foundation.layout.widthIn

import kotlin.math.roundToInt
import kotlin.coroutines.cancellation.CancellationException
import android.widget.Toast
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.key
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.animateColorAsState
import org.foyue.lotus.ui.theme.outline
import org.foyue.lotus.ui.theme.onShade
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.animation.core.animate
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.window.Dialog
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
import java.time.temporal.ChronoUnit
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.ui.nav.OnTabReselected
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
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.components.TipIconButton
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
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import org.foyue.lotus.core.FastDays
import org.foyue.lotus.core.HolyDays
import org.foyue.lotus.core.LocalInterfaceScript

/** How far back today's drawer looks for to-dos left undone. */
private const val EARLIER_DAYS = 60L

/** A change that can be taken back: what was done, said to TalkBack, and how to undo it. */
class UndoStep(
    val said: String,
    /** Words to show beside it, where nothing moved to show what happened. */
    val shown: String? = null,
    /** Opens what was just made, to change more than the line said. */
    val edit: (() -> Unit)? = null,
    val revert: () -> Unit,
)

/**
 * Lifebear's small round ↶ in the corner after a sticker is put down, moved or taken off: no bar
 * of words over the month. It goes by itself after a few seconds; TalkBack hears what was done.
 */
@Composable
private fun UndoButton(step: UndoStep, onUndo: () -> Unit, onGone: () -> Unit, modifier: Modifier) {
    val label = stringResource(R.string.sticker_undo)
    LaunchedEffect(step) {
        delay(UNDO_MS)
        onGone()
    }
    // Placed by the outer box: the tooltip's own box would not carry the alignment.
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        step.shown?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.ink,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background)
                    .border(1.dp, Lotus.colors.hairline, CircleShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        step.edit?.let { edit ->
            val editLabel = stringResource(R.string.quick_edit)
            Tip(editLabel) { CornerRound(LotusIcons.Pencil, editLabel, edit) }
        }
        Tip(label) { CornerRound(LotusIcons.Undo, "${step.said}，$label", onUndo, live = true) }
    }
}

/** One small round button in the corner over the month: 48dp to touch, 40dp to see. */
@Composable
private fun CornerRound(icon: ImageVector, said: String, onClick: () -> Unit, live: Boolean = false) {
    Box(
        Modifier
            .size(48.dp)
            .semantics {
                if (live) liveRegion = LiveRegionMode.Polite
                contentDescription = said
            }
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background).border(1.dp, Lotus.colors.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Lotus.colors.ink, modifier = Modifier.size(20.dp))
        }
    }
}

/** How long the ↶ stays. */
private const val UNDO_MS = 5_000L

/** The weekday names above the month (growing with the font), and the rule under them. */
@Composable
private fun weekdayRow(): Dp = 24.dp * LocalDensity.current.fontScale.coerceAtLeast(1f) + 0.5.dp

/** Where tapped stickers go in a cell, in turn, so a second one does not cover the first; low first, clear of the date and a holy day's name. */
private val SPOTS = listOf(0.74f to 0.72f, 0.3f to 0.72f, 0.74f to 0.5f, 0.3f to 0.5f)

/**
 * How long the panel takes to settle over [distance] px of a [range] px screen: Lifebear's sheet is
 * Android's own bottom sheet, which settles in 256 ms plus the share of the screen it travels, at
 * most 600 ms ([SettleEasing] makes most of the way in the first third).
 */
private fun settleMs(distance: Float, range: Float): Int = ((distance / range.coerceAtLeast(1f) + 1f) * 256f).toInt().coerceAtMost(600)

/** The bottom sheet's own curve (quintic ease-out): quick away, gentle into place. */
private val SettleEasing = Easing { t -> val u = t - 1f; u * u * u * u * u + 1f }

/** A throw faster than this (px/s) goes on to the next stop. */
private const val FLING = 1200f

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

    /** [day]'s whole cell, or null when its middle is not showing. */
    fun cell(day: LocalDate): Rect? {
        val i = days.indexOf(day)
        if (i < 0 || rows == 0) return null
        val w = bounds.width / 7
        val h = bounds.height / rows
        val r = Rect(bounds.left + (i % 7) * w, bounds.top + (i / 7) * h, bounds.left + (i % 7 + 1) * w, bounds.top + (i / 7 + 1) * h)
        return r.takeIf { clip.contains(it.center) }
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

    /** A day inside the month on screen. */
    private val _anchor = MutableStateFlow(c.time.today())
    val anchor: StateFlow<LocalDate> = _anchor.asStateFlow()

    /** A day the scrolling month should bring into view (today, a picked month), until it has. */
    private val _goto = MutableStateFlow<LocalDate?>(null)
    val goto: StateFlow<LocalDate?> = _goto.asStateFlow()

    /** The day whose drawer is open over the month, if any. */
    private val _selected = MutableStateFlow<LocalDate?>(null)
    val selected: StateFlow<LocalDate?> = _selected.asStateFlow()

    /** The first and last months with days on screen in the scrolling month. */
    private val _months = MutableStateFlow<Pair<YearMonth, YearMonth>?>(null)

    // What is on screen, and a month either side for the next scroll; it reloads only when that changes.
    private val shown = combine(_anchor, _months) { a, months ->
        (months ?: (YearMonth.from(a) to YearMonth.from(a))).let { (first, last) ->
            listOf(weekStartOf(first.minusMonths(1).atDay(1), weekStart), last.plusMonths(1).atEndOfMonth().plusDays(6))
        }
    }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val summaries: StateFlow<Map<LocalDate, DaySummary>> = shown
        .flatMapLatest { days -> c.agenda.summaries(days.first(), days.last()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** The open day and the days either side, so that the next day is already there under a sideways drag. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val pages: StateFlow<Map<LocalDate, DayDetail>> = _selected
        .flatMapLatest { d ->
            if (d == null) flowOf(emptyMap())
            else combine(c.agenda.day(d.minusDays(1)), c.agenda.day(d), c.agenda.day(d.plusDays(1))) { before, it, after ->
                mapOf(d.minusDays(1) to before, d to it, d.plusDays(1) to after)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /**
     * One-off to-dos of the last [EARLIER_DAYS] days left undone, newest first, for today's drawer.
     * They stay on their own days: shown, never moved. Routines that repeat are left out, so a
     * missed day of practice does not pile up.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val earlier: StateFlow<List<Occurrence>> = today
        .flatMapLatest { t -> c.agenda.occurrences(t.minusDays(EARLIER_DAYS), t.minusDays(1)) }
        .map { list -> list.filter { it.item.kind == RecordType.Todo && it.item.repeat == Repeat.None && !it.done }.sortedByDescending { it.day } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categories: StateFlow<Map<String, Category>> = c.agenda.categories()
        .map { list -> list.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Today, with its drawer open: one tap from anywhere to what today holds. */
    fun toThisMonth() {
        _anchor.value = today.value
    }

    fun goToday() {
        // The open drawer scrolls its day's week into view; no separate jump is needed.
        _anchor.value = today.value
        _selected.value = today.value
    }

    fun jumpTo(day: LocalDate) {
        _anchor.value = day
        // Going elsewhere closes the open day, which would otherwise hold the screen on its week.
        _selected.value = null
        _goto.value = day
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

    /** Carries a one-off item to [to]; throws if nothing was stored. */
    suspend fun moveItem(o: Occurrence, to: LocalDate) = c.agenda.moveToDay(o.item, to, o.done)

    /** Takes back what the sheet just stored, its reminder with it. */
    fun takeBack(record: org.foyue.lotus.data.Record) {
        c.appScope.launch { c.agenda.delete(record) }
    }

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

    // Whether to show daily routines, lunar dates and fast days is set in 設定 → 顯示.
    val showDaily: StateFlow<Boolean> = c.settings.monthShowsDaily.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val lunar: StateFlow<Boolean> = c.settings.calendarLunar.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val lunarEveryDay: StateFlow<Boolean> = c.settings.lunarEveryDay.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val fastDays: StateFlow<FastDays> = c.settings.fastDays.stateIn(viewModelScope, SharingStarted.Eagerly, FastDays.Default)
}

/**
 * The journal: one scrolling month, and one way to do each thing. A tap on a day opens it in
 * the drawer (drag it up for the whole day); ＋ adds, to the open day or today. Stickers come from
 * the tray, as in Lifebear; one already on a day answers on its own, tray or not: a tap brings its
 * little menu, a press held lifts it to carry elsewhere. There is no menu: search sits in the bar, the title picks a month, and
 * 「今天」 comes up only when today has scrolled away.
 */
@Composable
fun JournalScreen(
    onOpen: (Route) -> Unit,
    onSelectTab: (Tab) -> Unit,
    /** Opens the quick-add sheet on a day (today with null), optionally starting from a title. */
    onAdd: (LocalDate?, String?) -> Unit = { _, _ -> },
    /** A day to open, e.g. one something was just added to or a reminder points at. */
    reveal: LocalDate? = null,
    onRevealed: () -> Unit = {},
    /** What the sheet just stored, to bring down onto its day. */
    landing: QuickSaved? = null,
    onLandingTaken: () -> Unit = {},
    /** Opens the sheet again on a day with its words, after what it stored was taken back. */
    onReopen: (LocalDate, String) -> Unit = { _, _ -> },
) {
    val vm = lotusViewModel { JournalViewModel(it) }
    val anchor by vm.anchor.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val summaries by vm.summaries.collectAsStateWithLifecycle()
    val showDaily by vm.showDaily.collectAsStateWithLifecycle()
    val lunar by vm.lunar.collectAsStateWithLifecycle()
    val lunarEveryDay by vm.lunarEveryDay.collectAsStateWithLifecycle()
    val fastDays by vm.fastDays.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val pages by vm.pages.collectAsStateWithLifecycle()
    // Days already read, so a day swiped to or going down keeps its page while the next read comes.
    val known = remember { HashMap<LocalDate, DayDetail>() }
    if (pages.isNotEmpty()) {
        if (known.size > 12) known.keys.retainAll(pages.keys)
        known.putAll(pages)
    }
    val earlier by vm.earlier.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var jump by remember { mutableStateOf(false) }
    var framed by remember { mutableStateOf(false) }
    var full by rememberSaveable { mutableStateOf(false) }
    // The panel's height in px, moved by the finger or settling; and how far it reaches half and fully open.
    var sheetPx by remember { mutableFloatStateOf(0f) }
    var halfPx by remember { mutableFloatStateOf(0f) }
    var fullPx by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var settling by remember { mutableStateOf<Job?>(null) }
    // The day last open, kept on the panel while it goes down.
    var shownDay by remember { mutableStateOf<LocalDate?>(null) }
    // A row lifted out of the day and carried to another; and the panel, kept down until it has landed.
    var carry by remember { mutableStateOf<RowCarried?>(null) }
    var keepDown by remember { mutableStateOf(false) }
    var carriedFromPx by remember { mutableFloatStateOf(0f) }
    // The open day's frame on the month, in days, and how far its page is dragged sideways, in px.
    val frameDay = remember { Animatable(0f) }
    val dayDrag = remember { Animatable(0f) }
    val ink = LocalJournalInk.current
    val rootView = LocalView.current
    var tray by rememberSaveable { mutableStateOf(false) }
    var drag by remember { mutableStateOf<StickerDrag?>(null) }
    var grid by remember { mutableStateOf<GridGeometry?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    // A sticker just put down or tapped, and where it is, for the small menu over it.
    var placed by remember { mutableStateOf<Pair<Sticker, Offset>?>(null) }
    // The sticker that has just landed, which settles into its place.
    var landed by remember { mutableStateOf<String?>(null) }
    val recent by vm.recentStickers.collectAsStateWithLifecycle()
    // The last sticker change, which a small ↶ can take back for a few seconds, as in Lifebear.
    var undo by remember { mutableStateOf<UndoStep?>(null) }
    val scope = rememberCoroutineScope()
    // The tab tapped again: back to this month, with no day opened.
    OnTabReselected(Tab.Journal) { vm.toThisMonth() }
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    // The lifted sticker floats this far above the finger (as in Lifebear), and lands where it is drawn.
    val lift = with(density) { 56.dp.toPx() }

    LaunchedEffect(reveal) {
        val day = reveal ?: return@LaunchedEffect
        // The day opens under its drawer, scrolled into view.
        tray = false
        vm.select(day)
        onRevealed()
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
            undo = UndoStep(context.getString(R.string.sticker_placed, context.getString(art.label))) { vm.removeSticker(s.id) }
        }
    }

    fun remove(s: Sticker) {
        vm.removeSticker(s.id)
        val name = StickerArt.of(s.key)?.let { context.getString(it.label) }.orEmpty()
        undo = UndoStep(context.getString(R.string.sticker_removed, name)) { vm.restoreSticker(s) }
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
        undo = UndoStep(context.getString(R.string.sticker_moved, context.getString(R.string.journal_date, day.monthValue, day.dayOfMonth))) {
            vm.moveSticker(from.id, LocalDate.parse(from.date), from.x, from.y)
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

    /** A row held until it lifts; a repeating one has its days set in its editor. */
    fun liftRow(o: Occurrence, color: Color, finger: Offset) {
        if (o.item.repeat != Repeat.None) {
            Toast.makeText(context, R.string.journal_move_repeating, Toast.LENGTH_SHORT).show()
            return
        }
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        carriedFromPx = sheetPx
        carry = RowCarried(o, color, finger)
    }

    /** Where a line sets out from and lands in, once it is stored. */
    fun flyTo(id: String, text: String, kind: RecordType, color: Color, day: LocalDate, from: Rect, startSp: Float, lasts: Float = FLIGHT_MS): Boolean {
        val cell = grid?.cell(day) ?: return false
        val to = with(density) {
            if (kind.scheduled) Rect(cell.left + 2.dp.toPx(), cell.top + 24.dp.toPx(), cell.right - 2.dp.toPx(), cell.top + 38.dp.toPx())
            else Rect(cell.left + 4.dp.toPx(), cell.bottom - 14.dp.toPx(), cell.left + 24.dp.toPx(), cell.bottom - 4.dp.toPx())
        }
        ink?.fly(InkFlight(id, text, kind, color, onShade(color), from, to, startSp, lasts))
        return true
    }

    /** Let go: stored first; only what was kept lands, and the ↶ carries it back. Off any day, it just goes back. */
    fun dropRow() {
        val r = carry ?: return
        val center = r.finger - Offset(0f, lift)
        val to = grid?.hit(center)?.first
        val from = r.o.day
        if (to == null || to == from) {
            carry = null
            return
        }
        scope.launch {
            val moved = try {
                vm.moveItem(r.o, to)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, R.string.quick_save_failed, Toast.LENGTH_LONG).show()
                carry = null
                return@launch
            }
            keepDown = true
            carry = null
            val half = with(density) { Offset(56.dp.toPx(), 13.dp.toPx()) }
            flyTo(moved.id, moved.title, r.o.item.kind ?: RecordType.Todo, r.color, to, Rect(center - half, center + half), 13f, 150f)
            val said = context.getString(R.string.journal_item_moved, context.getString(R.string.journal_date, to.monthValue, to.dayOfMonth))
            // Once the panel is back only its week and the next stay in sight; beyond them, it is said where it went.
            val weeks = ChronoUnit.WEEKS.between(weekStartOf(from, vm.weekStart), weekStartOf(to, vm.weekStart))
            undo = UndoStep(said, shown = said.takeIf { ink?.still == true || weeks !in 0L..1L }) {
                scope.launch { runCatching { vm.moveItem(r.o.copy(item = moved, day = to), from) } }
            }
            // The panel comes back once the line has been seen to land.
            delay(if (ink?.still == true) 0L else LANDED_MS)
            keepDown = false
        }
    }

    // What the sheet stored comes down onto its day; a day out of sight opens instead, so that it is seen.
    val writing = Lotus.colors.inkFaint
    LaunchedEffect(landing) {
        val saved = landing ?: return@LaunchedEffect
        onLandingTaken()
        val record = saved.record
        val day = LocalDate.parse(record.date)
        val kind = record.kind ?: RecordType.Todo
        val color = if (kind.scheduled) categoryColor(record, categories) else writing
        val at = IntArray(2).also(rootView::getLocationOnScreen)
        val from = saved.wordsAt?.translate(-at[0].toFloat(), -at[1].toFloat())
        val words = record.title.ifBlank { record.body }.lineSequence().first().take(24)
        val flew = from != null && flyTo(record.id, words, kind, color, day, from, if (kind == RecordType.Diary) 16f else 20f)
        if (!flew) vm.select(day)
        val said = context.getString(R.string.quick_landed, saved.dayName)
        undo = UndoStep(
            said,
            shown = said.takeIf { ink?.still == true },
            edit = {
                undo = null
                onOpen(if (kind == RecordType.Diary) Route.Diary(record.id, record.date) else Route.JournalItem(record.id, record.date))
            },
        ) {
            vm.takeBack(record)
            onReopen(day, saved.words)
        }
    }

    // The tray stands over the navigation bar the bottom bar used to hold.
    val trayHeight = TRAY_HEIGHT + (if (recent.isEmpty()) TRAY_HINT else 0.dp) +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.boundsInRoot().topLeft }) {
        Column(Modifier.fillMaxSize()) {
            // ＋ adds to the open day, as in Lifebear, or else to today.
            Box {
                JournalBar(anchor, today, buddhistYear = lunar, onToday = vm::goToday, onSearch = { onOpen(Route.JournalSearch) }, onAdd = { onAdd(selected, null) }, onJump = { jump = true })
                // As in Lifebear, the bar dims as the day is drawn up over the whole month; a tap on it lets the day back down.
                val over = if (tray || fullPx <= halfPx) 0f else ((sheetPx - halfPx) / (fullPx - halfPx)).coerceIn(0f, 1f)
                if (over > 0f) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(Color.Black.copy(alpha = 0.32f * over))
                            .clickable(interactionSource = null, indication = null) { full = false },
                    )
                }
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val total = maxHeight
                val open = selected
                // Six weeks fill the screen; rows keep their height when a drawer comes up.
                val header = weekdayRow()
                val rowHeight = (total - header) / 6
                // As in Lifebear: the chosen week and the next stay above the day; drawn up, the day covers the month.
                val totalPx = with(density) { total.toPx() }
                halfPx = with(density) { (total - header - rowHeight * 2).toPx() }
                fullPx = totalPx
                val targetPx = when {
                    tray -> with(density) { trayHeight.toPx() }
                    open == null || carry != null || keepDown -> 0f
                    full -> fullPx
                    else -> halfPx
                }
                val target = with(density) { targetPx.toDp() }

                /** Moves the panel to [to] as Lifebear's bottom sheet settles, then [then]. */
                fun settle(to: Float, then: () -> Unit = {}) {
                    settling?.cancel()
                    settling = scope.launch {
                        animate(sheetPx, to, animationSpec = tween(settleMs(abs(to - sheetPx), totalPx), easing = SettleEasing)) { v, _ -> sheetPx = v }
                        then()
                    }
                }
                LaunchedEffect(targetPx) { if (!dragging && sheetPx != targetPx) settle(targetPx) }
                if (open != null) shownDay = open
                val drawer = with(density) { sheetPx.toDp() }

                /** The finger moved the panel by [dy] px (down is positive); what it took of that. */
                fun dragSheet(dy: Float): Float {
                    if (open == null || tray || carry != null) return 0f
                    val to = (sheetPx - dy).coerceIn(0f, fullPx)
                    val used = sheetPx - to
                    if (used != 0f) {
                        settling?.cancel()
                        dragging = true
                        sheetPx = to
                    }
                    return -used
                }

                /** Let go with [velocity] px/s (down is positive): on to the next stop the way it was thrown, else the nearest. */
                fun releaseSheet(velocity: Float) {
                    if (!dragging) return
                    dragging = false
                    val stops = listOf(0f, halfPx, fullPx)
                    val dest = when {
                        velocity > FLING -> stops.lastOrNull { it < sheetPx - 1f } ?: 0f
                        velocity < -FLING -> stops.firstOrNull { it > sheetPx + 1f } ?: fullPx
                        else -> stops.minBy { abs(it - sheetPx) }
                    }
                    when (dest) {
                        0f -> settle(0f) { full = false; vm.select(null) }
                        fullPx -> if (full) settle(fullPx) else full = true
                        else -> if (full) full = false else settle(halfPx)
                    }
                }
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
                    // While a row is carried, the month the finger is going through.
                    snapshotFlow { selected.takeIf { carry == null } to list.layoutInfo.visibleItemsInfo.map { it.index } }
                        .map { (day, shown) -> day?.let(YearMonth::from) ?: monthInView(shown.map(rows::week)) }
                        .filterNotNull()
                        .distinctUntilChanged()
                        .collect(vm::showMonth)
                }
                // Today and a picked month: bring the month up from its first week, or the day's own week if the month does not fit.
                LaunchedEffect(goto) {
                    val d = goto ?: return@LaunchedEffect
                    val start = rows.indexOf(d.withDayOfMonth(1))
                    val row = rows.indexOf(d)
                    val fits = floor((total - header - target) / rowHeight).toInt().coerceAtLeast(1)
                    val to = if (row - start < fits) start else row
                    if (abs(to - list.firstVisibleItemIndex) <= 12) list.animateScrollToItem(to) else list.scrollToItem(to)
                    vm.arrived()
                }
                // As in Lifebear, the chosen day's week comes up to the top as its day opens.
                LaunchedEffect(open) {
                    val d = open
                    if (d == null) {
                        full = false
                        return@LaunchedEffect
                    }
                    if (tray) return@LaunchedEffect
                    // In step with the panel: the same time and curve, so week and day arrive together.
                    val row = rows.indexOf(d)
                    if (abs(row - list.firstVisibleItemIndex) > 12) {
                        list.scrollToItem(row)
                    } else {
                        val by = (row - list.firstVisibleItemIndex) * rowPx - list.firstVisibleItemScrollOffset
                        // The panel's own time while it moves too, whatever way each has to go; alone, the week's.
                        val panel = abs(targetPx - sheetPx)
                        list.animateScrollBy(by, tween(settleMs(if (panel > 0f) panel else abs(by), totalPx), easing = SettleEasing))
                    }
                }
                // The frame goes along a row to the next day chosen; elsewhere it is simply there.
                val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                val animateFrame = ink?.still != true
                LaunchedEffect(open) {
                    val d = open
                    if (d == null) {
                        framed = false
                        return@LaunchedEffect
                    }
                    val to = rows.dayIndex(d).toFloat()
                    if (framed && animateFrame && floor(frameDay.value / 7f) == floor(to / 7f)) frameDay.animateTo(to, tween(200, easing = SettleEasing))
                    else frameDay.snapTo(to)
                    framed = true
                }
                // The day's page dragged towards another week: the month comes along with the finger.
                LaunchedEffect(open, widthPx, rowPx) {
                    val d = open ?: return@LaunchedEffect
                    var moved = 0f
                    snapshotFlow { -dayDrag.value / widthPx }.collect { f ->
                        // The day has already changed; the new day's own scroll takes it from here.
                        if (vm.selected.value != d) return@collect
                        val rowsAway = rows.indexOf(d.plusDays(if (f >= 0f) 1L else -1L)) - rows.indexOf(d)
                        val want = rowsAway * rowPx * abs(f)
                        if (want != moved) {
                            list.dispatchRawDelta(want - moved)
                            moved = want
                        }
                    }
                }
                // Carrying a row: the whole month, from its first week; put down, back to the open day's week.
                val lowered = carry != null || keepDown
                LaunchedEffect(lowered) {
                    val d = open ?: return@LaunchedEffect
                    val row = if (lowered) rows.indexOf(d.withDayOfMonth(1)) else rows.indexOf(d)
                    val by = (row - list.firstVisibleItemIndex) * rowPx - list.firstVisibleItemScrollOffset
                    if (by != 0f) list.animateScrollBy(by, tween(settleMs(abs(by), totalPx), easing = SettleEasing))
                }
                // Carried to the top or the foot of the month, the month moves on under it, so that any day can be reached.
                val edge = with(density) { 56.dp.toPx() }
                LaunchedEffect(list, rowPx) {
                    snapshotFlow {
                        val finger = carry?.finger ?: return@snapshotFlow 0f
                        val shown = grid?.clip ?: return@snapshotFlow 0f
                        when {
                            // The row is above the finger: at the top it is the row that arrives, at the foot the finger.
                            finger.y - lift < shown.top + edge -> -((shown.top + edge - finger.y + lift) / edge).coerceIn(0f, 1f)
                            finger.y > shown.bottom - edge -> ((finger.y - shown.bottom + edge) / edge).coerceIn(0f, 1f)
                            else -> 0f
                        }
                    }.collectLatest { pace ->
                        if (pace == 0f) return@collectLatest
                        var last = withFrameNanos { it }
                        while (true) {
                            val now = withFrameNanos { it }
                            list.dispatchRawDelta(pace * rowPx * 2.5f * (now - last) / 1_000_000_000f)
                            last = now
                        }
                    }
                }
                val hovering = carry?.let { grid?.hit(it.finger - Offset(0f, lift))?.first }
                Box(Modifier.fillMaxSize().clipToBounds()) {
                    MonthView(
                        list = list,
                        rows = rows,
                        rowHeight = rowHeight,
                        fastDays = if (lunar) fastDays else null,
                        lunarEveryDay = lunarEveryDay,
                        today = today,
                        selected = open,
                        categories = categories,
                        // Daily routines fill every cell; the day drawer still shows them.
                        summaries = if (showDaily) summaries else summaries.mapValues { (_, s) -> s.copy(occurrences = s.occurrences.filter { it.item.repeat != Repeat.Daily }) },
                        onDay = { d -> vm.select(if (d == open) null else d) },
                        onGeometry = { grid = it },
                        frame = { if (selected == null) null else frameDay.value - dayDrag.value / widthPx },
                        hover = hovering,
                        // As in Lifebear, a sticker on a day answers at any time: a tap brings its menu, a long press lifts it.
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
                            modifier = Modifier.align(Alignment.BottomCenter).height(drawer),
                        )
                    } else if (shownDay != null && (sheetPx > 0f || carry != null)) {
                        val day = shownDay!!
                        // While a row is carried the panel keeps its size and only goes down, so that the finger's row stays.
                        val laid = if (carry != null) with(density) { carriedFromPx.toDp() } else drawer
                        DayDrawer(
                            day = day,
                            lunarOf = { d -> if (lunar) lunarLine(d, fastDays) else null },
                            pageOf = { known[it] },
                            today = today,
                            categories = categories,
                            full = full,
                            onFull = { full = it },
                            onDrag = ::dragSheet,
                            onRelease = ::releaseSheet,
                            slide = dayDrag,
                            width = widthPx,
                            onSwipe = { step ->
                                val next = day.plusDays(step.toLong())
                                frameDay.snapTo(rows.dayIndex(next).toFloat())
                                vm.select(next)
                            },
                            onDone = vm::setDone,
                            onOpen = onOpen,
                            onSelectTab = onSelectTab,
                            onAdd = { onAdd(it, null) },
                            onNote = { d, title -> onAdd(d, title) },
                            onStickers = { full = false; tray = true },
                            onRemoveSticker = ::remove,
                            earlier = earlier,
                            rowCarry = RowCarry(
                                lifted = carry?.o?.item?.id,
                                onLift = ::liftRow,
                                onMove = { f -> carry = carry?.copy(finger = f) },
                                onDrop = ::dropRow,
                                onCancel = { carry = null },
                            ),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .height(laid)
                                .graphicsLayer { translationY = (carriedFromPx - sheetPx).coerceAtLeast(0f).takeIf { carry != null } ?: 0f },
                        )
                    }
                }
            }
        }
        drag?.let { d ->
            val center = d.finger - Offset(0f, lift)
            DraggedSticker(d.art, center - origin, valid = grid?.hit(center) != null)
        }
        carry?.let { r ->
            val center = r.finger - Offset(0f, lift)
            CarriedRow(r, center - origin, valid = grid?.hit(center) != null)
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
        undo?.let { step ->
            UndoButton(
                step,
                onUndo = { step.revert(); undo = null },
                onGone = { if (undo === step) undo = null },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = if (tray) trayHeight + 8.dp else 12.dp),
            )
        }
    }

    if (jump) {
        // It starts on the open day's month, or the month on screen.
        MonthPicker(
            initial = YearMonth.from(selected ?: anchor),
            today = today,
            onPick = { vm.jumpTo(it.atDay(1)); jump = false },
            onToday = { vm.goToday(); jump = false },
            onDismiss = { jump = false },
        )
    }
}

/**
 * The journal's one bar: ≡, the year small over the month (a tap picks another month), and three
 * icons: today (a calendar page with today's date, as Lifebear's), search and ＋. It takes the
 * place of the bar with 蓮寶 on it, to leave the month its height.
 */
@Composable
private fun JournalBar(anchor: LocalDate, today: LocalDate, buddhistYear: Boolean, onToday: () -> Unit, onSearch: () -> Unit, onAdd: () -> Unit, onJump: () -> Unit) {
    val shell = LocalShell.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = shell.openSidePanel) {
            Icon(LotusIcons.Menu, stringResource(R.string.panel_side_open), modifier = Modifier.size(22.dp))
        }
        val jumpLabel = stringResource(R.string.journal_jump_to_date)
        Column(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = jumpLabel, onClick = onJump)
                .padding(horizontal = 4.dp)
                .semantics(mergeDescendants = true) { heading() },
        ) {
            // With the Buddhist calendar on, the 佛曆 year stands beside the common one.
            Text(
                if (buddhistYear) stringResource(R.string.journal_year_with_buddhist, anchor.year, HolyDays.buddhistYear(anchor.year)) else anchor.year.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.journal_month_only, anchor.monthValue),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                // The one sign that the title picks a month.
                Icon(LotusIcons.ChevronDown, null, tint = Lotus.colors.inkFaint, modifier = Modifier.padding(start = 2.dp).size(18.dp))
            }
        }
        TodayButton(today, onToday)
        TipIconButton(LotusIcons.Search, stringResource(R.string.journal_search_hint), onSearch)
        TipIconButton(LotusIcons.Plus, stringResource(R.string.quick_add), onAdd)
    }
}

/** Today, as a small calendar page with today's date on it. */
@Composable
private fun TodayButton(today: LocalDate, onClick: () -> Unit) {
    val label = stringResource(R.string.journal_today)
    Tip(label) {
        IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = label }) {
            Box(contentAlignment = Alignment.Center) {
                Icon(LotusIcons.CalendarPage, null, tint = Lotus.colors.ink, modifier = Modifier.size(26.dp))
                // Part of the picture, so it keeps the icon's size whatever the font size; the name says the rest.
                val digits = with(LocalDensity.current) { 10.dp.toSp() }
                Text(
                    today.dayOfMonth.toString(),
                    fontSize = digits,
                    lineHeight = digits,
                    fontWeight = FontWeight.Bold,
                    color = Lotus.colors.ink,
                    modifier = Modifier.padding(top = 5.dp),
                )
            }
        }
    }
}

/**
 * Another month, in two taps: the year turns with its arrows, the twelve months sit in a grid.
 * The month on show is filled in ink; this month has an ink ring. The today icon goes back to today.
 */
@Composable
private fun MonthPicker(initial: YearMonth, today: LocalDate, onPick: (YearMonth) -> Unit, onToday: () -> Unit, onDismiss: () -> Unit) {
    val current = YearMonth.from(today)
    var year by remember { mutableIntStateOf(initial.year) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TipIconButton(LotusIcons.ChevronLeft, stringResource(R.string.journal_previous_year), { year-- }, tint = Lotus.colors.inkSoft)
                Text(
                    stringResource(R.string.journal_year, year),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                TipIconButton(LotusIcons.ChevronRight, stringResource(R.string.journal_next_year), { year++ }, tint = Lotus.colors.inkSoft)
                TodayButton(today, onToday)
            }
            Spacer(Modifier.height(8.dp))
            (1..12).chunked(3).forEach { months ->
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    months.forEach { m ->
                        val ym = YearMonth.of(year, m)
                        val on = ym == initial
                        Text(
                            stringResource(R.string.journal_month_only, m),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Normal),
                            color = if (on) Lotus.colors.paper else Lotus.colors.ink,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 4.dp)
                                .clip(CircleShape)
                                .background(if (on) Lotus.colors.accent else Color.Transparent)
                                .then(if (ym == current && !on) Modifier.border(1.5.dp, Lotus.colors.accent, CircleShape) else Modifier)
                                .selectable(selected = on, role = Role.RadioButton) { onPick(ym) }
                                .padding(vertical = 12.dp),
                        )
                    }
                }
            }
        }
    }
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
 * does not fit shows as +N. Tapping a day opens its drawer; that is all a day does.
 */
@Composable
private fun MonthView(
    list: LazyListState,
    rows: WeekRows,
    rowHeight: Dp,
    /** The fast days to mark, or null when lunar dates are off. */
    fastDays: FastDays?,
    /** Every day's lunar date, or only 初一, 十五, fast days and holy days. */
    lunarEveryDay: Boolean,
    today: LocalDate,
    selected: LocalDate?,
    categories: Map<String, Category>,
    summaries: Map<LocalDate, DaySummary>,
    onDay: (LocalDate) -> Unit,
    onGeometry: (GridGeometry) -> Unit,
    /** Where the open day's frame is, in days from the first row, between two days while it moves; read only in drawing. */
    frame: () -> Float?,
    /** The day a carried row would land on. */
    hover: LocalDate?,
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
    // Lifebear's cell: a 14dp bar every 16dp under the date, as many as the cell holds (five in a
    // 100dp row); nothing else takes a line, so a busy day shows all it can.
    val line = 14.dp * fontScale.coerceAtLeast(1f)
    val capacity = floor((rowHeight - 20.dp * fontScale.coerceAtLeast(1f) - 8.dp) / (line + 2.dp)).toInt().coerceAtLeast(0)
    val measurer = rememberTextMeasurer()
    val letter = LocalInterfaceScript.current
    val frameFill = Lotus.colors.ink.copy(alpha = 0.11f)
    val frameLine = Lotus.colors.accent
    val whereFrame by rememberUpdatedState(frame)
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
                    // The open day, filled grey inside its ink frame, as in Lifebear. Drawn apart from the
                    // cells so that it can go from one to the next; at a week's end it leaves and comes in.
                    val w = size.width / 7f
                    val line = 2.dp.toPx()
                    fun box(x: Float, y: Float) {
                        drawRect(frameFill, Offset(x, y), Size(w, rowPx))
                        drawRect(frameLine, Offset(x + line / 2, y + line / 2), Size(w - line, rowPx - line), style = Stroke(line))
                    }
                    fun at(index: Float) {
                        val row = floor(index / 7f)
                        val col = index - row * 7f
                        val y = first.offset + (row - first.index) * rowPx
                        box(col * w, y)
                        if (col > 6f) box((col - 7f) * w, y + rowPx)
                    }
                    whereFrame()?.let(::at)
                    hover?.let { at(rows.dayIndex(it).toFloat()) }
                },
        ) {
            items(rows.count, key = { it }) { i ->
                val week = rows.week(i)
                val labels = remember(i, fastDays, lunarEveryDay, letter) {
                    week.map { d -> fastDays?.let { lunarLabel(d, it, lunarEveryDay)?.let { l -> l.copy(text = l.text?.let(letter::invoke)) } } }
                }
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
                            stickers = stickers,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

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
    stickers: StickerMoves,
    modifier: Modifier,
) {
    val describe = cellDescription(day, summary, lunar)
    val rule = Lotus.colors.hairline
    // Appointments first (all-day, then by the hour), then to-dos, so what is fixed is never the one left out.
    val occ = summary?.occurrences.orEmpty().sortedWith(compareBy({ it.item.kind != RecordType.Event }, { it.item.time ?: -1 }))
    // A cell too short for any line (the drawer is open) shows a dot per item instead.
    val dots = capacity == 0
    // A holy day takes a line of its own under the date.
    val holyLine = lunar?.holy == true && !dots
    val room = if (holyLine) capacity - 1 else capacity
    // As in Lifebear, every line holds an item; the rest are counted in the corner over the last one.
    val shown = if (dots) emptyList() else occ.take(room.coerceAtLeast(0))
    val hidden = if (dots) 0 else occ.size - shown.size
    // The recited count and the mark for writing have the lines left over, if any.
    val spare = !dots && shown.size < room
    Box(
        modifier
            .background(if (shaded) Lotus.colors.quiet else Color.Transparent)
            .drawBehind {
                val w = 0.5.dp.toPx()
                drawLine(rule, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), w)
                if (!lastColumn) drawLine(rule, Offset(size.width - w / 2, 0f), Offset(size.width - w / 2, size.height), w)
            }
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = describe; this.selected = isSelected },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 2.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
            // A fast day is a lotus dot by the date; the lunar day or 節氣 beside it stays grey.
            if (lunar?.fast == true) Box(Modifier.padding(start = 1.dp).size(4.dp).background(Lotus.colors.lotus, CircleShape))
            if (lunar?.text != null && !holyLine) {
                Text(
                    lunar.text,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    color = if (lunar.holy) Lotus.colors.lotus else Lotus.colors.inkFaint,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.padding(start = 2.dp),
                )
            }
            }
            if (holyLine && lunar?.text != null) {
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
            if (summary != null && spare && (summary.recited > 0 || summary.hasWriting)) {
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
                }
            }
        }
        if (hidden > 0) MoreCorner(hidden, Modifier.align(Alignment.BottomEnd))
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

/**
 * What a month cell needs for its stickers: a tap opens a sticker's menu, a long press lifts it,
 * and one just put down settles into place. A press that starts a scroll is the month's.
 */
class StickerMoves(
    val lifted: String?,
    val landed: String?,
    val onTap: (Sticker, Offset) -> Unit,
    val onDrag: (StickerDrag?) -> Unit,
    val onDrop: () -> Unit,
    val onLanded: () -> Unit,
)

/**
 * A sticker on a day. A tap brings its little menu and a press held lifts it to carry to another
 * day (it hides while it is carried). One that has just landed is set down like a stamp: pressed
 * in a little and let go, with no bounce.
 */
@Composable
private fun PlacedSticker(st: Sticker, art: StickerArt, size: Dp, moves: StickerMoves, modifier: Modifier) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val m by rememberUpdatedState(moves)
    val scale = remember { Animatable(1f) }
    val fresh = moves.landed == st.id
    LaunchedEffect(fresh, st.date, st.x, st.y) {
        if (!fresh) return@LaunchedEffect
        scale.snapTo(1.08f)
        scale.animateTo(0.95f, tween(90))
        scale.animateTo(1f, tween(100, easing = SettleEasing))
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

/**
 * Lifebear's "+3": a small grey triangle in the cell's lower right corner, over the last line, with
 * the number of items that did not fit. The whole day is a tap away in its panel.
 */
@Composable
private fun MoreCorner(hidden: Int, modifier: Modifier) {
    val shade = Lotus.colors.inkSoft
    Box(
        modifier
            .size(20.dp)
            .drawBehind {
                drawPath(Path().apply { moveTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() }, shade)
            },
        contentAlignment = Alignment.BottomEnd,
    ) {
        // Part of the mark, so it keeps its size whatever the font size.
        val digits = with(LocalDensity.current) { 9.dp.toSp() }
        Text("+$hidden", fontSize = digits, lineHeight = digits, fontWeight = FontWeight.Bold, color = Lotus.colors.paper, modifier = Modifier.padding(end = 1.dp, bottom = 1.dp))
    }
}

/**
 * One item in a month cell: an event as a solid bar, a to-do as a ring and its title. A line on its way
 * here waits unseen and is uncovered as ink spreads when it lands; a to-do done fills as the day's does.
 */
@Composable
private fun CellLine(o: Occurrence, color: Color, line: Dp) {
    val ink = LocalJournalInk.current
    val coming = ink != null && ink.pendingId == o.item.id
    val landingLine = if (coming) {
        Modifier
            .onGloballyPositioned { ink.retarget(o.item.id, it.boundsInRoot()) }
            .drawWithContent {
                val k = ink.uncovered
                if (k >= 1f) {
                    drawContent()
                } else if (k > 0f) {
                    val circle = Path().apply { addOval(Rect(Offset(size.width * 0.16f, size.height / 2), size.width * 1.2f * k)) }
                    clipPath(circle) { this@drawWithContent.drawContent() }
                }
            }
    } else Modifier
    if (o.item.kind == RecordType.Event) {
        Text(
            o.item.title,
            fontSize = 11.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold,
            color = onShade(color),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier
                .fillMaxWidth()
                .height(line)
                .then(landingLine)
                .clip(RoundedCornerShape(2.dp))
                .background(color)
                .padding(horizontal = 3.dp)
                .wrapContentHeight(Alignment.CenterVertically),
        )
    } else {
        val filled by animateFloatAsState(if (o.done) 1f else 0f, tween(INK_FILL_MS, easing = SettleEasing))
        val struck by animateFloatAsState(if (o.done) 1f else 0f, tween(INK_STRIKE_MS, easing = SettleEasing))
        val words by animateColorAsState(if (o.done) Lotus.colors.inkFaint else Lotus.colors.ink, tween(INK_FILL_MS))
        var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
        var ringAt by remember { mutableStateOf(Offset.Zero) }
        val reach = with(LocalDensity.current) { 10.dp.toPx() }
        var was by remember { mutableStateOf(o.done) }
        LaunchedEffect(o.done) {
            if (o.done && !was) ink?.halo(ringAt, color, reach, 380f)
            was = o.done
        }
        Row(Modifier.fillMaxWidth().height(line).then(landingLine).padding(horizontal = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(8.dp)
                    .onGloballyPositioned { ringAt = it.boundsInRoot().center }
                    .clip(CircleShape)
                    .drawBehind { drawCircle(color, radius = size.minDimension / 2f * filled) }
                    .border(1.4.dp, outline(color), CircleShape),
            )
            Text(
                o.item.title,
                fontSize = 11.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Medium,
                color = words,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                onTextLayout = { layout = it },
                modifier = Modifier
                    .padding(start = 2.dp)
                    .drawWithContent {
                        drawContent()
                        inkStrike(layout, struck, words, 1.dp.toPx())
                    },
            )
        }
    }
}

/**
 * The selected day, rising from the bottom while the month stays in view. Drag its head up
 * for the whole day (the month keeps its selected week), down to close; a tap on the same day
 * or Back closes it too, so it has no ✕. Dragged sideways the day follows the finger with the next
 * day beside it, and the month's frame goes along. Its head holds the day's two actions: stickers and ＋.
 */
@Composable
private fun DayDrawer(
    day: LocalDate,
    /** 農曆… under the date, or null when lunar dates are off. */
    lunarOf: @Composable (LocalDate) -> String?,
    pageOf: (LocalDate) -> DayDetail?,
    today: LocalDate,
    categories: Map<String, Category>,
    full: Boolean,
    onFull: (Boolean) -> Unit,
    /** The finger moved the panel by this many px (down is positive); returns what the panel took. */
    onDrag: (Float) -> Float,
    /** The finger let go, at this speed in px/s (down is positive). */
    onRelease: (Float) -> Unit,
    /** How far the page is dragged sideways, in px. */
    slide: Animatable<Float, AnimationVector1D>,
    width: Float,
    /** Swiped sideways: the day after (1) or before (-1). */
    onSwipe: suspend (Int) -> Unit,
    onDone: (Occurrence, Boolean) -> Unit,
    onOpen: (Route) -> Unit,
    onSelectTab: (Tab) -> Unit,
    onAdd: (LocalDate) -> Unit,
    /** 記一筆 under a sticker: a new record on that day named after it. */
    onNote: (LocalDate, String) -> Unit,
    onStickers: () -> Unit,
    onRemoveSticker: (Sticker) -> Unit,
    /** Earlier to-dos left undone, under today only. */
    earlier: List<Occurrence>,
    rowCarry: RowCarry,
    modifier: Modifier,
) {
    var earlierOpen by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val swipe by rememberUpdatedState(onSwipe)
    val dayBefore = stringResource(R.string.journal_day_before)
    val dayAfter = stringResource(R.string.journal_day_after)
    val drag by rememberUpdatedState(onDrag)
    val release by rememberUpdatedState(onRelease)
    // As in a bottom sheet, the list hands the finger to the panel: up grows the panel before the
    // list scrolls; down, once the list is at its top, lowers it.
    val handOver = remember {
        object : NestedScrollConnection {
            var moved = false
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
                val used = drag(available.y)
                if (used != 0f) moved = true
                return Offset(0f, used)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                val used = drag(available.y)
                if (used != 0f) moved = true
                return Offset(0f, used)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!moved) return Velocity.Zero
                moved = false
                release(available.y)
                return available
            }
        }
    }
    // Lifebear's: small corners and a light edge, so it reads as a sheet laid on the month.
    val shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
    val sheetColor = if (LocalDarkTheme.current) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.background
    val dragged by remember(slide) { derivedStateOf { slide.value != 0f } }
    Box(
        modifier
            .fillMaxWidth()
            .shadow(4.dp, shape, clip = false)
            .clip(shape)
            // A shadow does not show on a dark ground; a lighter surface does.
            .background(sheetColor)
            .draggable(
                rememberDraggableState { dx -> scope.launch { slide.snapTo(slide.value + dx) } },
                Orientation.Horizontal,
                onDragStopped = { v ->
                    val go = when {
                        slide.value < -width / 4 || v < -FLING -> 1
                        slide.value > width / 4 || v > FLING -> -1
                        else -> 0
                    }
                    val to = -go * width
                    slide.animateTo(to, tween(settleMs(abs(to - slide.value), width), easing = SettleEasing))
                    if (go != 0) swipe(go)
                    slide.snapTo(0f)
                },
            )
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(dayBefore) { scope.launch { swipe(-1) }; true },
                    CustomAccessibilityAction(dayAfter) { scope.launch { swipe(1) }; true },
                )
            },
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = slide.value }) {
            // Only while it is dragged are the days either side laid out, one screen off to each side.
            if (dragged) {
                listOf(-1, 1).forEach { step ->
                    val other = day.plusDays(step.toLong())
                    key(other) {
                        Box(Modifier.fillMaxSize().offset { IntOffset(step * width.roundToInt(), 0) }.background(sheetColor)) {
                            DayPage(other, lunarOf(other), pageOf(other), other == today, categories, full, {}, {}, onDone, onOpen, onSelectTab, {}, {}, {}, emptyList(), false, {}, null, null, null, null)
                        }
                    }
                }
            }
            key(day) {
                DayPage(
                    day, lunarOf(day), pageOf(day), day == today, categories, full, onFull,
                    { onAdd(day) }, onDone, onOpen, onSelectTab,
                    { onNote(day, it) }, onStickers, onRemoveSticker,
                    if (day == today) earlier else emptyList(), earlierOpen, { earlierOpen = !earlierOpen },
                    handOver, drag, release, rowCarry,
                )
            }
        }
    }
}

/** One day's page in the drawer: its head, which drags, and what it holds. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayPage(
    day: LocalDate,
    lunar: String?,
    detail: DayDetail?,
    isToday: Boolean,
    categories: Map<String, Category>,
    full: Boolean,
    onFull: (Boolean) -> Unit,
    onAdd: () -> Unit,
    onDone: (Occurrence, Boolean) -> Unit,
    onOpen: (Route) -> Unit,
    onSelectTab: (Tab) -> Unit,
    onNote: (String) -> Unit,
    onStickers: () -> Unit,
    onRemoveSticker: (Sticker) -> Unit,
    earlier: List<Occurrence>,
    earlierOpen: Boolean,
    onEarlier: () -> Unit,
    /** Null on a day shown only beside the one being dragged. */
    handOver: NestedScrollConnection?,
    drag: ((Float) -> Float)?,
    release: ((Float) -> Unit)?,
    rowCarry: RowCarry?,
) {
    val expand = stringResource(R.string.journal_expand_day)
    val collapse = stringResource(R.string.journal_close_day)
    Column(Modifier.fillMaxSize()) {
        // The whole head drags, not only the handle: up for the whole day, down to go back or close.
        Column(
            if (drag != null) Modifier.draggable(
                rememberDraggableState { drag(it) },
                Orientation.Vertical,
                onDragStopped = { release?.invoke(it) },
            ) else Modifier,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .clickable { onFull(!full) }
                    .semantics { onClick(if (full) collapse else expand) { onFull(!full); true } },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(Lotus.colors.hairline))
            }
            // One line, as Lifebear's: the date, then 今天 and the lunar day in grey, then the two icons.
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                // The grey part goes under the date when the line is too short for both (a large font,
                // a long holy day); nothing is cut off.
                FlowRow(Modifier.weight(1f), verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(dayTitle(day), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(end = 8.dp))
                    val aside = listOfNotNull(stringResource(R.string.journal_today).takeIf { isToday }, lunar).joinToString(" · ")
                    if (aside.isNotEmpty()) Text(aside, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                }
                TipIconButton(LotusIcons.MoodSmile, stringResource(R.string.stickers), onStickers)
                TipIconButton(LotusIcons.Plus, stringResource(R.string.journal_add_on_day), onAdd)
            }
        }
        Hairline()
        if (detail != null) {
            LazyColumn(
                Modifier.fillMaxSize().then(if (handOver != null) Modifier.nestedScroll(handOver) else Modifier),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                dayEntries(
                    day, detail, isToday, categories, onDone, onOpen, onSelectTab,
                    onRemoveSticker = onRemoveSticker,
                    onNote = onNote,
                    earlier = earlier,
                    earlierOpen = earlierOpen,
                    onEarlier = onEarlier,
                    carry = rowCarry,
                )
            }
        }
    }
}

/** How long the panel stays down after a carried row is let go, so that it is seen to land. */
private const val LANDED_MS = 460L

/** A row of the day, carried: as it looks on the month, a little raised, above the finger. */
@Composable
private fun CarriedRow(row: RowCarried, center: Offset, valid: Boolean) {
    val event = row.o.item.kind == RecordType.Event
    Row(
        Modifier
            .offset { IntOffset(center.x.roundToInt(), center.y.roundToInt()) }
            .graphicsLayer {
                translationX = -size.width / 2
                translationY = -size.height / 2
                alpha = if (valid) 1f else 0.55f
            }
            .shadow(6.dp, RoundedCornerShape(4.dp))
            .background(if (event) row.color else MaterialTheme.colorScheme.background, RoundedCornerShape(4.dp))
            .heightIn(min = 26.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Its shape stays the shape it has on the day: a ring (filled once done), or a dot.
        if (!event) {
            val solid = row.o.item.kind != RecordType.Todo || row.o.done
            Box(
                Modifier
                    .padding(end = 6.dp)
                    .size(10.dp)
                    .background(if (solid) row.color else Color.Transparent, CircleShape)
                    .border(1.6.dp, outline(row.color), CircleShape),
            )
        }
        Text(
            row.o.item.title,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Bold,
            color = if (event) onShade(row.color) else Lotus.colors.ink,
            textDecoration = if (row.o.done) TextDecoration.LineThrough else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 160.dp),
        )
    }
}

@Composable
private fun cellDescription(day: LocalDate, summary: DaySummary?, lunar: LunarLabel?): String {
    val parts = mutableListOf(dayTitle(day))
    if (lunar != null) lunarLine(day, lunar.fast, year = false)?.let { parts += it }
    if (summary != null) {
        if (summary.occurrences.isNotEmpty()) parts += summary.occurrences.joinToString("、") { it.item.title }
        if (summary.recited > 0) parts += stringResource(R.string.journal_cell_recited, summary.recited)
        if (summary.hasWriting) parts += stringResource(R.string.journal_has_records)
        summary.stickers.mapNotNull { StickerArt.of(it.key) }.forEach { parts += stringResource(it.label) }
    }
    return parts.joinToString("，")
}
