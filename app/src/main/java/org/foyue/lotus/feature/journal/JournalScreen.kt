package org.foyue.lotus.feature.journal


import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import android.content.res.Resources
import android.content.Context
import androidx.compose.animation.core.snap
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import org.foyue.lotus.core.Lunar
import org.foyue.lotus.core.SolarTerms
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.key
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.animateFloatAsState
import org.foyue.lotus.ui.theme.outline
import org.foyue.lotus.ui.theme.onShade
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Easing
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.integerResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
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
import java.time.LocalDate
import java.time.YearMonth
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.ui.nav.OnTabReselected
import org.foyue.lotus.ui.components.LocalShell
import org.foyue.lotus.AppContainer
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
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
import org.foyue.lotus.ui.components.rememberWholeCut
import org.foyue.lotus.ui.components.wholeCut
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusSheet
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberMenuPress
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.Lotus
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.buildAnnotatedString
import org.foyue.lotus.core.FastDays
import org.foyue.lotus.core.HolyDays
import org.foyue.lotus.core.LocalInterfaceScript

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
internal fun UndoButton(step: UndoStep, onUndo: () -> Unit, onGone: () -> Unit, modifier: Modifier) {
    val label = stringResource(R.string.sticker_undo)
    // It comes and goes as a menu does, growing out of its corner in 150 ms and folding back in 120; a tap takes it at once.
    val still = rememberAnimationsOff()
    val shown = remember(step) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(step) {
        if (!still) shown.animateTo(1f, tween(150, easing = SettleEasing))
        delay(UNDO_MS)
        if (!still) shown.animateTo(0f, tween(120))
        onGone()
    }
    // Placed by the outer box: the tooltip's own box would not carry the alignment.
    Row(
        modifier.graphicsLayer {
            alpha = shown.value
            val k = 0.9f + 0.1f * shown.value
            scaleX = k
            scaleY = k
            transformOrigin = TransformOrigin(1f, 1f)
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
 * How long the drawer takes to settle over [distance] px of a [range] px screen: Lifebear's is
 * Android's own bottom sheet, which settles in 256 ms plus the share of the screen it travels, at
 * most 600 ms ([SettleEasing] makes most of the way in the first third).
 */
private fun settleMs(distance: Float, range: Float): Int = ((distance / range.coerceAtLeast(1f) + 1f) * 256f).toInt().coerceAtMost(600)

/** The bottom sheet's own curve (quintic ease-out): quick away, gentle into place. */
internal val SettleEasing = Easing { t -> val u = t - 1f; u * u * u * u * u + 1f }

/** A throw faster than this (px/s) goes on to the next stop. */
private const val FLING = 1200f

/** Lifebear's bottom sheets. */
private const val TRAY_MS = 150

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

    /** The day whose drawer is open, if any. */
    private val _selected = MutableStateFlow<LocalDate?>(null)
    val selected: StateFlow<LocalDate?> = _selected.asStateFlow()

    /** The month, the week or the day; kept for next time. */
    private val _view = MutableStateFlow(JournalView.Month)
    val view: StateFlow<JournalView> = _view.asStateFlow()

    /** The day the week or day view is on. */
    private val _weekDay = MutableStateFlow(c.time.today())
    val weekDay: StateFlow<LocalDate> = _weekDay.asStateFlow()

    /** The first and last months with days on screen in the scrolling month. */
    private val _months = MutableStateFlow<Pair<YearMonth, YearMonth>?>(null)

    // What is on screen and the open day's week, and a month either side for the next scroll; it reloads only when that changes.
    private val shown = combine(_anchor, _months, _selected) { a, months, open ->
        (months ?: (YearMonth.from(a) to YearMonth.from(a))).let { (first, last) ->
            val day = open?.let(YearMonth::from)
            listOf(
                weekStartOf(minOf(first, day ?: first).minusMonths(1).atDay(1), weekStart),
                maxOf(last, day ?: last).plusMonths(1).atEndOfMonth().plusDays(6),
            )
        }
    }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val summaries: StateFlow<Map<LocalDate, DaySummary>> = shown
        .flatMapLatest { days -> c.agenda.summaries(days.first(), days.last()) }
        // Every repeat laid out over three months or more, after every write: not on the main thread, where it
        // was worked out once for each table that changed while the sheet that wrote it was still going down.
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /**
     * The open day's page and the pages either side of it, read ahead so that a turn of the day finds them there.
     * It stays as it is while the next days are read, and after the day closes, so that the sheet goes
     * down with its rows on it.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val pages: StateFlow<Map<LocalDate, DayDetail>> = _selected
        .filterNotNull()
        .flatMapLatest { d ->
            val days = listOf(d.minusDays(1), d, d.plusDays(1))
            combine(days.map { day -> c.agenda.day(day).map { day to it } }) { it.toMap() }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val categories: StateFlow<Map<String, Category>> = c.agenda.categories()
        .map { list -> list.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Today, in the view the user is in, with no day opened. */
    fun goToday() {
        _selected.value = null
        if (_view.value == JournalView.Month) jumpTo(today.value) else _weekDay.value = today.value
    }

    private fun jumpTo(day: LocalDate) {
        _anchor.value = day
        _goto.value = day
    }

    /** Another month, in the view the user is in, with no day opened. */
    fun pickMonth(month: YearMonth) {
        _selected.value = null
        val day = if (YearMonth.from(today.value) == month) today.value else month.atDay(1)
        if (_view.value == JournalView.Month) jumpTo(day) else _weekDay.value = day
    }

    /** Another view, going on from the open day or the days on screen. */
    fun showView(view: JournalView) {
        val was = _view.value
        val open = _selected.value
        _selected.value = null
        if (was == view) return
        when {
            view == JournalView.Month -> jumpTo(open ?: _weekDay.value)
            open != null -> _weekDay.value = open
            was == JournalView.Month -> {
                val month = YearMonth.from(_anchor.value)
                _weekDay.value = if (YearMonth.from(today.value) == month) today.value else month.atDay(1)
            }
        }
        keepView(view)
    }

    /** To the month with the open day still open, for the sticker tray. */
    fun showMonthKeepingDay() {
        if (_view.value == JournalView.Month) return
        jumpTo(_selected.value ?: _weekDay.value)
        keepView(JournalView.Month)
    }

    private fun keepView(view: JournalView) {
        _view.value = view
        c.appScope.launch { c.settings.setJournalView(view.key) }
    }

    /** The week or day view turned to [day]; an open drawer goes with it. */
    fun turnTo(day: LocalDate) {
        _weekDay.value = day
        if (_selected.value != null) _selected.value = day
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
        if (day != null) _weekDay.value = day
    }

    init {
        viewModelScope.launch {
            _view.value = JournalView.of(c.settings.journalView.first())
        }
    }

    fun setDone(o: Occurrence, done: Boolean) = c.agenda.setDone(o, done)

    /** What the sheet just stored, taken away again by the ↶. */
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
 * The journal as Lifebear keeps it. The month: week after week, scrolling up and down. A tap on a day
 * brings its week to the top with the next one under it, and that day's drawer rises below them; drawn up
 * it covers the month, drawn down or tapped again it goes. The week: seven columns of hours, turning
 * sideways, or one day's column, turning day by day, from the menu at the top right (月, 週, 日, 待辦, 搜尋),
 * which shows the view it is on. A row of the day opens to be changed or deleted; the drawer turns day by day
 * sideways. ＋ adds, to the open day or today, and a tap on an empty hour adds there. Anything more, 蓮寶 does.
 *
 * Motion is Lifebear's and no more: pages at their 200 ms, the drawer as a bottom sheet settles, the rest at
 * once. The drawer has one height and moves as a layer, the month goes up as one, and only those layers read
 * where they are, so nothing is laid out or composed on the way.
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
    /** What the sheet just stored; it is simply there on its day. */
    landing: QuickSaved? = null,
    onLandingTaken: () -> Unit = {},
    /** A tap on an empty place in the hours: the sheet on that day and at that time. */
    onAddAt: (LocalDate, Int) -> Unit = { _, _ -> },
    /** From the sticker tray's head: the sheet on a day, starting as an event or a to-do. */
    onAddKind: (LocalDate, RecordType) -> Unit = { d, _ -> onAdd(d, null) },
    /** Opens the sheet again on a day with its words, after what it stored was taken back. */
    onReopen: (LocalDate, String) -> Unit = { _, _ -> },
    /** Where an empty hour's sheet is adding, while it is up. */
    adding: Pair<LocalDate, Int>? = null,
    /** An editor's ↶ (a deletion's way back) is up over the page. */
    undoUp: Boolean = false,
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
    val view by vm.view.collectAsStateWithLifecycle()
    val weekDay by vm.weekDay.collectAsStateWithLifecycle()
    val pages by vm.pages.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var jump by remember { mutableStateOf(false) }
    var full by rememberSaveable { mutableStateOf(false) }
    // How much of the drawer shows, in px, moved by the finger or settling; only layers read it. And its two stops.
    var sheet by remember { mutableFloatStateOf(0f) }
    var halfPx by remember { mutableFloatStateOf(0f) }
    var fullPx by remember { mutableFloatStateOf(0f) }
    var settlingTo by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    var dragging by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf(false) }
    // How far up the month stands, in px, with the drawer at its first stop: the open day's week at the top.
    val shift = remember { Animatable(0f) }
    var rowPx by remember { mutableFloatStateOf(0f) }
    // The page's own height as the drawer last stood on it: the tabs go as an editor rises over the
    // journal and come back as it sinks, which moves the stops, and the drawer keeps its stop rather than
    // travelling to the new one, as two things moving at once read as a shudder.
    var pageHeight by remember { mutableFloatStateOf(0f) }
    var viewport by remember { mutableStateOf(Rect.Zero) }
    // The day last open, kept on the drawer while it goes down.
    var shownDay by remember { mutableStateOf(vm.selected.value) }
    val still = rememberAnimationsOff()
    var tray by rememberSaveable { mutableStateOf(false) }
    var drag by remember { mutableStateOf<StickerDrag?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    // A sticker just put down or tapped, and where it is, for the small menu over it.
    var placed by remember { mutableStateOf<Pair<Sticker, Offset>?>(null) }
    val recent by vm.recentStickers.collectAsStateWithLifecycle()
    // The last change, which a small ↶ can take back for a few seconds, as in Lifebear.
    var undo by remember { mutableStateOf<UndoStep?>(null) }
    val scope = rememberCoroutineScope()
    // Where the hours stand, kept across the week and the day.
    val hours = rememberTimelineScroll()
    val clock = LocalAppContainer.current.time
    // Read through LocalResources, so what is said follows a change of locale or script.
    val resources = LocalResources.current
    val density = LocalDensity.current
    // The tab tapped again: back to today, in the view the user is in, and the hours back to now.
    val backToday = {
        vm.goToday()
        val to = hoursOpenAt(clock.now().hour, density)
        scope.launch { if (still) hours.scrollTo(to) else hours.animateScrollTo(to) }
        Unit
    }
    OnTabReselected(Tab.Journal) { backToday() }
    val haptic = LocalHapticFeedback.current
    // The lifted sticker floats this far above the finger (as in Lifebear), and lands where it is drawn.
    val lift = with(density) { 56.dp.toPx() }

    val rows = remember(vm.weekStart) { WeekRows(vm.weekStart) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = rows.indexOf(YearMonth.from(anchor).atDay(1)))

    // The tray stands over the navigation bar the bottom bar used to hold.
    val trayHeight = TRAY_HEIGHT +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val trayPx by rememberUpdatedState(with(density) { trayHeight.toPx() })

    val rulerPx = with(density) { RULER.toPx() }
    // The cells in sight, worked out only when something asks: a carried row or sticker, a line just stored.
    val grid by remember(rows, list) {
        derivedStateOf {
            val port = viewport
            if (port == Rect.Zero) {
                null
            } else {
                val floor = port.bottom - maxOf(sheet, if (tray) trayPx else 0f)
                val shown = list.layoutInfo.visibleItemsInfo
                if (view == JournalView.Day) {
                    // Only one day is in sight, and stickers belong to the month.
                    null
                } else if (view == JournalView.Week) {
                    // The seven columns stand to the right of the hours' ruler; anywhere down a column is that day.
                    val columns = Rect(port.left + rulerPx, port.top, port.right, port.bottom)
                    GridGeometry(columns, rows.week(rows.indexOf(weekDay)), 1, clip = Rect(columns.left, port.top, port.right, floor))
                } else if (shown.isEmpty()) {
                    null
                } else {
                    val up = shift.value * (if (halfPx > 0f) (sheet / halfPx).coerceAtMost(1f) else 0f)
                    GridGeometry(
                        Rect(port.left, port.top + shown.first().offset - up, port.right, port.top + shown.last().offset + shown.last().size - up),
                        (shown.first().index..shown.last().index).flatMap(rows::week),
                        shown.size,
                        clip = Rect(port.left, port.top, port.right, floor),
                    )
                }
            }
        }
    }

    LaunchedEffect(reveal) {
        val day = reveal ?: return@LaunchedEffect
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
            // As in Lifebear, a small menu where it landed: make a record of it, or take it off again.
            val at = grid?.at(day, x, y)
            if (at != null) {
                placed = s to at
                return@launch
            }
            undo = UndoStep(resources.getString(R.string.sticker_placed, resources.getString(art.label))) { vm.removeSticker(s.id) }
        }
    }

    fun remove(s: Sticker) {
        vm.removeSticker(s.id)
        val name = StickerArt.of(s.key)?.let { resources.getString(it.label) }.orEmpty()
        undo = UndoStep(resources.getString(R.string.sticker_removed, name)) { vm.restoreSticker(s) }
    }

    /** A sticker picked up (a light tap in the hand) or carried on. */
    fun carry(d: StickerDrag?) {
        if (drag == null && d != null) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        drag = d
    }

    /** A placed sticker carried to another spot; as Lifebear offers, the move can be taken back. */
    fun move(from: Sticker, day: LocalDate, x: Float, y: Float) {
        vm.moveSticker(from.id, day, x, y)
        undo = UndoStep(resources.getString(R.string.sticker_moved, resources.getString(R.string.journal_date, day.monthValue, day.dayOfMonth))) {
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

    // What the sheet stored is simply there; a day out of sight opens, so that it is seen.
    LaunchedEffect(landing) {
        val saved = landing ?: return@LaunchedEffect
        onLandingTaken()
        val record = saved.record
        val day = LocalDate.parse(record.date)
        val kind = record.kind ?: RecordType.Todo
        // In a day's column it is that day that shows; anywhere else the day opens only if its cell is out of sight.
        // What has no day is on none: the ↶ and the words say where it went.
        if (record.undated) Unit else if (vm.view.value == JournalView.Day) vm.turnTo(day) else if (grid?.cell(day) == null) vm.select(day)
        val said = resources.getString(R.string.quick_landed, saved.dayName)
        undo = UndoStep(
            said,
            shown = said.takeIf { still || record.undated },
            edit = {
                undo = null
                onOpen(if (kind == RecordType.Diary) Route.Diary(record.id, record.date) else Route.JournalItem(record.id, record.date))
            },
        ) {
            vm.takeBack(record)
            onReopen(day, saved.words)
        }
    }

    val stickers = remember {
        // As in Lifebear, a sticker on a day answers at any time: a tap brings its menu, a long press lifts it.
        StickerMoves(
            lifted = { drag?.moving?.id },
            onTap = { st, at -> placed = st to at },
            onDrag = ::carry,
            onDrop = ::drop,
        )
    }
    val overMonth by remember { derivedStateOf { !tray && fullPx > halfPx && sheet > halfPx } }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.boundsInRoot().topLeft }) {
        Column(Modifier.fillMaxSize()) {
            Box {
                JournalBar(
                    anchor, buddhistYear = lunar,
                    view = view,
                    onView = vm::showView,
                    onTodos = { onOpen(Route.JournalTodos) },
                    onSearch = { onOpen(Route.JournalSearch) },
                    // The day opened, or in the week and the day the day in view: what is added goes where one is looking.
                    onAdd = { onAdd(selected ?: weekDay.takeIf { view != JournalView.Month }, null) },
                    onJump = { jump = true },
                )
                // As in Lifebear, the bar dims as the day is drawn up over the whole month; a tap on it lets the day back down.
                if (overMonth) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .graphicsLayer { alpha = ((sheet - halfPx) / (fullPx - halfPx)).coerceIn(0f, 1f) }
                            .background(Color.Black.copy(alpha = 0.32f))
                            .clickable(interactionSource = null, indication = null) { full = false },
                    )
                }
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val total = maxHeight
                val open = selected
                val header = weekdayRow()
                // Rows keep the height they have over the bottom bar when the tray takes its place, as Lifebear's
                // keep theirs: the month does not jump as the tray comes up (Lifebear's ad goes with its bar there too).
                val kept = remember(maxWidth) { KeptRow() }
                val rowHeight = if (tray && kept.height > 0.dp) kept.height else ((total - header) / MONTH_ROWS).also { kept.height = it }
                val totalPx = with(density) { total.toPx() }
                rowPx = with(density) { rowHeight.toPx() }
                // As in Lifebear: the chosen week and the next stay above the day; drawn up, the day covers the month.
                halfPx = with(density) { (total - header - rowHeight * 2).toPx() }
                fullPx = totalPx
                // The month shows whenever the tray needs its days.
                val target = when {
                    open == null || tray -> 0f
                    full -> fullPx
                    else -> halfPx
                }

                /** Moves the drawer to [to] as Lifebear's bottom sheet settles. */
                fun settle(to: Float) {
                    settlingTo = to
                    settling?.cancel()
                    settling = scope.launch {
                        if (still) sheet = to
                        else animate(sheet, to, animationSpec = tween(settleMs(abs(to - sheet), totalPx), easing = SettleEasing)) { v, _ -> sheet = v }
                        if (to == 0f && vm.selected.value == null) shownDay = null
                    }
                }
                LaunchedEffect(open, target, rowPx, view) {
                    // Where the drawer stood, and whether this tab has been here before, read before it is moved.
                    val seen = sheet > 0f
                    val wasHere = entered
                    val resized = entered && pageHeight != 0f && pageHeight != totalPx
                    if (!entered) {
                        // Coming back to the tab, the day is simply as it was left.
                        entered = true
                        sheet = target
                        settlingTo = target
                    } else if (settlingTo != target) {
                        // The drawer is told where to go before the month is scrolled, as the scroll waits on
                        // whatever the finger is doing to the month and the drawer must not wait with it.
                        // A drag that never got to let go (its page taken away under the finger) is over here:
                        // the day, the handle, the bar or Back asked for this, so the hand is elsewhere, and a
                        // drag left standing would hold the drawer where it is for good, over a month it covers.
                        dragging = false
                        // The stops moved because the page did, not because anything was asked of the drawer.
                        if (resized) {
                            settling?.cancel()
                            sheet = target
                            settlingTo = target
                        } else settle(target)
                    }
                    if (open != null && target > 0f && view == JournalView.Month) {
                        // The day's week comes up to the top, in step with the drawer. The month rests as the user left it
                        // if the week is among its rows, and only stands higher, so that it comes back to the same place.
                        val first = list.firstVisibleItemIndex
                        val within = list.firstVisibleItemScrollOffset
                        val rest = rows.restingRow(open, first)
                        if (rest != first || within != 0) {
                            list.scrollToItem(rest)
                            if (seen) shift.snapTo(shift.value + (first - rest) * rowPx + within)
                        }
                        val to = (rows.indexOf(open) - rest) * rowPx
                        if (!wasHere || !seen || still || resized) shift.snapTo(to)
                        else launch { shift.animateTo(to, tween(settleMs(abs(to - shift.value), totalPx), easing = SettleEasing)) }
                    }
                }
                // After the effect above, so it reads the height the drawer last stood on.
                LaunchedEffect(totalPx) { pageHeight = totalPx }
                LaunchedEffect(open) { if (open == null) full = false }
                if (open != null) shownDay = open

                /** The finger moved the drawer by [dy] px (down is positive); what it took of that. */
                fun dragSheet(dy: Float): Float {
                    if (open == null || tray) return 0f
                    val to = (sheet - dy).coerceIn(0f, fullPx)
                    val used = sheet - to
                    if (used != 0f) {
                        settling?.cancel()
                        dragging = true
                        sheet = to
                    }
                    return used
                }

                /** Let go with [velocity] px/s (down is positive): on to the next stop the way it was thrown, else the nearest. */
                fun releaseSheet(velocity: Float) {
                    if (!dragging) return
                    dragging = false
                    val stops = listOf(0f, halfPx, fullPx)
                    val dest = when {
                        velocity > FLING -> stops.lastOrNull { it < sheet - 1f } ?: 0f
                        velocity < -FLING -> stops.firstOrNull { it > sheet + 1f } ?: fullPx
                        else -> stops.minBy { abs(it - sheet) }
                    }
                    settle(dest)
                    when (dest) {
                        0f -> vm.select(null)
                        fullPx -> full = true
                        else -> full = false
                    }
                }
                val goto by vm.goto.collectAsStateWithLifecycle()

                // What the view holds, to load, and the month it goes by in the bar.
                LaunchedEffect(list, rows, view) {
                    if (view != JournalView.Month) return@LaunchedEffect
                    snapshotFlow { list.layoutInfo.visibleItemsInfo.map { it.index } }.collect { shown ->
                        if (shown.isNotEmpty()) vm.showing(YearMonth.from(rows.first(shown.first())), YearMonth.from(rows.first(shown.last()).plusDays(6)))
                    }
                }
                LaunchedEffect(list, rows, view) {
                    if (view != JournalView.Month) return@LaunchedEffect
                    // The row kept ready under the sixth is not in sight.
                    snapshotFlow { selected to list.layoutInfo.visibleItemsInfo.take(MONTH_ROWS).map { it.index } }
                        .map { (day, shown) -> day?.let(YearMonth::from) ?: monthInView(shown.map(rows::week)) }
                        .filterNotNull()
                        .distinctUntilChanged()
                        .collect(vm::showMonth)
                }
                LaunchedEffect(view, weekDay, open) {
                    if (view == JournalView.Month) return@LaunchedEffect
                    val days = rows.week(rows.indexOf(weekDay))
                    vm.showing(YearMonth.from(days.first()), YearMonth.from(days.last()))
                    // A week is named by its first day's month, as Lifebear's is (29 November to 5 December is
                    // 11月, 31 January to 6 February 1月), not by the month holding more of its days.
                    val first = days.first().takeIf { view == JournalView.Week }
                    vm.showMonth(YearMonth.from(open ?: first ?: weekDay))
                }
                // Today and a picked month: brought up from their first week.
                LaunchedEffect(goto) {
                    val d = goto ?: return@LaunchedEffect
                    val to = rows.indexOf(d.withDayOfMonth(1))
                    if (!still && abs(to - list.firstVisibleItemIndex) <= 12) list.animateScrollToItem(to) else list.scrollToItem(to)
                    vm.arrived()
                }
                // Daily routines would fill every cell of the month, so they show only in today's (enough to see they are there);
                // the week and the day show them in their hours, as the day's drawer does.
                val daySummaries = remember(summaries, showDaily, view, today) {
                    if (showDaily || view != JournalView.Month) summaries
                    else summaries.mapValues { (d, s) -> if (d == today) s else s.copy(occurrences = s.occurrences.filter { it.item.repeat != Repeat.Daily }) }
                }
                // An item earlier than where the hours open (an early 早課) brings them up to it, for each week or day shown;
                // they never move down by themselves.
                val earliest = remember(daySummaries, view, weekDay) {
                    if (view == JournalView.Month) null
                    else (if (view == JournalView.Day) listOf(weekDay) else rows.week(rows.indexOf(weekDay)))
                        .flatMap { daySummaries[it]?.occurrences.orEmpty() }.mapNotNull { it.item.time }.minOrNull()
                }
                LaunchedEffect(view, weekDay, earliest) {
                    val first = earliest ?: return@LaunchedEffect
                    val to = hoursBefore(first, density)
                    if (to < hours.value) hours.scrollTo(to)
                }
                val look = rememberCellLook(rowHeight, if (lunar) fastDays else null, lunarEveryDay, today, categories, daySummaries, stickers, addOn = remember(onAdd) { { d: LocalDate -> onAdd(d, null) } })
                val tapDay: (LocalDate) -> Unit = remember(vm) { { d -> vm.select(if (d == vm.selected.value) null else d) } }
                val atFull by remember { derivedStateOf { sheet >= fullPx - 1f } }
                Box(Modifier.fillMaxSize().clipToBounds()) {
                    if (view != JournalView.Month) {
                        Timeline(
                            rows = rows,
                            single = view == JournalView.Day,
                            scroll = hours,
                            weekDay = weekDay,
                            selected = open,
                            look = look,
                            onTurn = vm::turnTo,
                            onDay = tapDay,
                            onItem = { o -> onOpen(Route.JournalItem(o.item.id, o.day.toString())) },
                            onDone = vm::setDone,
                            onHour = onAddAt,
                            adding = adding,
                            animate = !still,
                            modifier = Modifier.fillMaxSize().onGloballyPositioned { viewport = it.boundsInRoot() },
                        )
                    } else {
                        MonthView(
                            list = list,
                            rows = rows,
                            rowHeight = rowHeight,
                            look = look,
                            selected = open,
                            up = { shift.value * (if (halfPx > 0f) (sheet / halfPx).coerceAtMost(1f) else 0f) },
                            onDay = tapDay,
                            onViewport = { viewport = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    shownDay?.let { day ->
                        DaySheet(
                            day = day,
                            rows = rows,
                            fastDays = if (lunar) fastDays else null,
                            pages = pages,
                            today = today,
                            categories = categories,
                            full = full,
                            // Only the part in sight scrolls to its foot; the rest of its height is below the screen.
                            below = if (atFull) 0.dp else total - with(density) { halfPx.toDp() },
                            onFull = { full = it },
                            onDrag = ::dragSheet,
                            onRelease = ::releaseSheet,
                            onTurn = vm::select,
                            onDone = vm::setDone,
                            onOpen = onOpen,
                            onSelectTab = onSelectTab,
                            onAdd = { onAdd(it, null) },
                            onNote = { d, title -> onAdd(d, title) },
                            onStickers = {
                                // Stickers belong to the month's cells.
                                full = false
                                vm.showMonthKeepingDay()
                                tray = true
                            },
                            onRemoveSticker = ::remove,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .height(total)
                                .graphicsLayer { translationY = fullPx - sheet },
                        )
                    }
                    val trayRise by animateFloatAsState(if (tray) 1f else 0f, if (still) snap() else tween(TRAY_MS, easing = SettleEasing))
                    val trayOut by remember { derivedStateOf { trayRise > 0f } }
                    if (tray || trayOut) {
                        StickerTray(
                            recent = recent,
                            onTap = { art ->
                                val day = open ?: today
                                val (x, y) = SPOTS[(summaries[day]?.stickers?.size ?: 0) % SPOTS.size]
                                place(day, art, x, y)
                            },
                            onDrag = ::carry,
                            onDrop = { drop() },
                            onKind = { kind -> tray = false; onAddKind(open ?: today, kind) },
                            onClose = { tray = false },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .height(trayHeight)
                                .graphicsLayer { translationY = (1f - trayRise) * size.height },
                        )
                    }
                }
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
        // Low on the right of the calendar, above the day's drawer while it is up (as Lifebear's, over the calendar
        // only); gone while the drawer covers the month or the stickers are out.
        val away = awayFromToday(view, anchor, weekDay, selected, today, vm.weekStart)
        // Not beside a ↶, which wears the same mark: the way back to today waits until it has gone.
        BackToToday(
            shown = away && !tray && !full && undo == null && !undoUp,
            onClick = backToday,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .graphicsLayer { translationY = -sheet.coerceAtMost(halfPx.coerceAtLeast(0f)) }
                .padding(end = 4.dp, bottom = 4.dp),
        )
        undo?.let { step ->
            UndoButton(
                step,
                onUndo = { step.revert(); undo = null },
                onGone = { if (undo === step) undo = null },
                // Beside the way back to today when that is there, so neither covers the other.
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = if (tray) trayHeight + 8.dp else 12.dp),
            )
        }
    }

    if (jump) {
        // It starts on the open day's month, or the month on screen.
        MonthPicker(
            initial = YearMonth.from(selected ?: anchor),
            today = today,
            onPick = { vm.pickMonth(it); jump = false },
            onToday = { vm.goToday(); jump = false },
            onDismiss = { jump = false },
        )
    }
}

/**
 * The journal's one bar, as Lifebear's: on the left only ≡ and the year small over the month (a tap there picks another
 * month, its 日付移動); on the right the view icon, showing the view one is in, which opens the one menu (月, 週, 日,
 * 待辦, 搜尋, another month), then ＋. The way back to today is not here but at the foot of the calendar ([BackToToday]).
 */
@Composable
private fun JournalBar(
    anchor: LocalDate,
    buddhistYear: Boolean,
    view: JournalView,
    onView: (JournalView) -> Unit,
    onTodos: () -> Unit,
    onSearch: () -> Unit,
    onAdd: () -> Unit,
    onJump: () -> Unit,
) {
    val shell = LocalShell.current
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = shell.openSidePanel) {
            Icon(LotusIcons.Menu, stringResource(R.string.panel_side_open), modifier = Modifier.size(22.dp))
        }
        // TalkBack hears the month and what a tap does.
        val year = if (buddhistYear) stringResource(R.string.journal_year_with_buddhist, anchor.year, HolyDays.buddhistYear(anchor.year)) else anchor.year.toString()
        val month = stringArrayResource(R.array.month_names)[anchor.monthValue - 1]
        val jumpLabel = stringResource(R.string.journal_jump_to_date)
        Column(
            Modifier
                .weight(1f)
                .wrapContentWidth(Alignment.Start)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = jumpLabel, onClick = onJump)
                .padding(horizontal = 4.dp)
                .semantics(mergeDescendants = true) {
                    heading()
                    contentDescription = "$year $month"
                },
        ) {
            // With the Buddhist calendar on, the 佛曆 year stands beside the common one.
            Text(year, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            Text(month, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1)
        }
        // The view icon, as Lifebear's: one calendar page, and on it how many days are in sight (31, 7, 1).
        // A tap brings up Lifebear's sheet from the foot: search first, the three views, then the rest.
        val label = stringResource(R.string.journal_view)
        val viewWord = stringResource(when (view) { JournalView.Month -> R.string.journal_view_month; JournalView.Week -> R.string.journal_view_week; JournalView.Day -> R.string.journal_view_day })
        Tip(label) {
            IconButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = "$label，$viewWord" }) {
                PageWithNumber(viewDays(view))
            }
        }
        if (open) {
            ViewSheet(
                view = view,
                onDismiss = { open = false },
                onView = { open = false; onView(it) },
                onSearch = { open = false; onSearch() },
                onTodos = { open = false; onTodos() },
                onJump = { open = false; onJump() },
            )
        }
        TipIconButton(LotusIcons.Plus, stringResource(R.string.quick_add), onAdd)
    }
}

/**
 * Back to today, as Lifebear's: a small ink square low on the right of the calendar with one white return mark in it,
 * there only while the page is away from today. 32dp to the eye, 48dp to the finger; it comes and goes as a menu does.
 */
@Composable
private fun BackToToday(shown: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val still = rememberAnimationsOff()
    val seen by animateFloatAsState(if (shown) 1f else 0f, if (still) snap() else tween(if (shown) 150 else 120), label = "today")
    if (seen == 0f && !shown) return
    val label = stringResource(R.string.journal_back_today)
    // Placed by the caller from outside the tip, so that where it stands reaches the page it stands on.
    Box(modifier) { Tip(label) {
        Box(
            Modifier
                .size(48.dp)
                .graphicsLayer { alpha = seen; scaleX = 0.8f + 0.2f * seen; scaleY = 0.8f + 0.2f * seen }
                .clickable(enabled = shown, role = Role.Button, interactionSource = null, indication = null, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                // As Lifebear's: a white square with a fine edge and a soft shadow, its mark in grey ink.
                Modifier.size(32.dp).shadow(1.dp, RoundedCornerShape(4.dp)).clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.background).border(0.5.dp, Lotus.colors.hairline, RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(LotusIcons.Undo, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(18.dp))
            }
        }
    } }
}

/**
 * Whether the page has gone from today: another month on show, another week or day, or another day opened.
 * Then the bar offers the way back.
 */
internal fun awayFromToday(view: JournalView, anchor: LocalDate, weekDay: LocalDate, selected: LocalDate?, today: LocalDate, weekStart: DayOfWeek): Boolean {
    if (selected != null && selected != today) return true
    return when (view) {
        JournalView.Month -> YearMonth.from(anchor) != YearMonth.from(today)
        JournalView.Week -> weekStartOf(weekDay, weekStart) != weekStartOf(today, weekStart)
        JournalView.Day -> weekDay != today
    }
}

/** How many days a view shows, as its icon says: 31, 7, 1. */
internal fun viewDays(view: JournalView): Int = when (view) {
    JournalView.Month -> 31
    JournalView.Week -> 7
    JournalView.Day -> 1
}

/**
 * The view sheet, as Lifebear's: one search box at its head (a tap opens the journal's search), the month, the week and
 * the day each beside its own page (31, 7, 1), the one in sight on a pale ground with no tick, then under a line what
 * goes elsewhere: 待辦 and another month.
 */
@Composable
private fun ViewSheet(
    view: JournalView,
    onDismiss: () -> Unit,
    onView: (JournalView) -> Unit,
    onSearch: () -> Unit,
    onTodos: () -> Unit,
    onJump: () -> Unit,
) {
    LotusSheet(onDismiss) {
        Column(Modifier.padding(top = 12.dp, bottom = 8.dp)) {
            val hint = stringResource(R.string.journal_search_hint)
            Row(
                Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Lotus.colors.quiet)
                    .clickable(role = Role.Button, onClickLabel = hint, onClick = onSearch)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(LotusIcons.Search, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(14.dp))
                Text(hint, style = MaterialTheme.typography.bodyLarge, color = Lotus.colors.inkFaint)
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.selectableGroup()) {
                listOf(
                    JournalView.Month to R.string.journal_view_month,
                    JournalView.Week to R.string.journal_view_week,
                    JournalView.Day to R.string.journal_view_day,
                ).forEach { (v, word) ->
                    val on = v == view
                    ViewSheetRow(
                        stringResource(word),
                        Modifier
                            .background(if (on) Lotus.colors.accentSoft else Color.Transparent)
                            .selectable(selected = on, role = Role.RadioButton) { onView(v) },
                    ) { PageWithNumber(viewDays(v), if (on) Lotus.colors.ink else Lotus.colors.inkSoft) }
                }
            }
            Hairline(Modifier.padding(vertical = 4.dp))
            ViewSheetRow(stringResource(R.string.journal_todos), Modifier.clickable(role = Role.Button, onClick = onTodos)) {
                Icon(LotusIcons.CircleCheck, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(24.dp))
            }
            ViewSheetRow(stringResource(R.string.journal_jump_to_date), Modifier.clickable(role = Role.Button, onClick = onJump)) {
                Icon(LotusIcons.CalendarMonth, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun ViewSheetRow(word: String, modifier: Modifier, icon: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(26.dp))
        Text(word, style = MaterialTheme.typography.bodyLarge)
    }
}

/** A calendar page with a number on it, the number part of the picture so it keeps the icon's size at any font size. */
@Composable
private fun PageWithNumber(number: Int, tint: Color = Lotus.colors.ink) {
    Box(contentAlignment = Alignment.Center) {
        Icon(LotusIcons.CalendarPage, null, tint = tint, modifier = Modifier.size(26.dp))
        val digits = with(LocalDensity.current) { 10.dp.toSp() }
        Text(number.toString(), fontSize = digits, lineHeight = digits, fontWeight = FontWeight.Bold, color = tint, modifier = Modifier.padding(top = 5.dp))
    }
}

/** Today, as a small calendar page with today's date on it, in the month picker. */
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
                            stringArrayResource(R.array.month_names)[m - 1],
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

/** What every cell needs; made again only when one of these changes. */
internal class CellLook(
    /** The fast days to mark, or null when lunar dates are off. */
    val fastDays: FastDays?,
    /** Every day's lunar date, or only 初一, 十五, fast days and holy days. */
    val lunarEveryDay: Boolean,
    val today: LocalDate,
    val categories: Map<String, Category>,
    val summaries: Map<LocalDate, DaySummary>,
    val capacity: Int,
    val line: Dp,
    val stickers: StickerMoves,
    /** Which line each event of several days stands on. */
    val lanes: Map<String, Int>,
    /** A day held down: the sheet, to add on it. */
    val addOn: (LocalDate) -> Unit = {},
)

@Composable
private fun rememberCellLook(
    rowHeight: Dp,
    fastDays: FastDays?,
    lunarEveryDay: Boolean,
    today: LocalDate,
    categories: Map<String, Category>,
    summaries: Map<LocalDate, DaySummary>,
    stickers: StickerMoves,
    addOn: (LocalDate) -> Unit,
): CellLook {
    val fontScale = LocalDensity.current.fontScale
    // Lifebear's cell: a 14dp bar every 16dp under the date, as many as the cell holds (five in a
    // 100dp row); nothing else takes a line, so a busy day shows all it can.
    val line = 14.dp * fontScale.coerceAtLeast(1f)
    val capacity = floor((rowHeight - 20.dp * fontScale.coerceAtLeast(1f) - 8.dp) / (line + 2.dp)).toInt().coerceAtLeast(0)
    // The lines of the stretches, kept as the same map while they come out the same, so that a write elsewhere
    // does not draw every cell again for them.
    val held = remember { arrayOfNulls<Map<String, Int>>(1) }
    val lanes = remember(summaries) { spanLanes(summaries.values.flatMap { d -> d.occurrences.map { it.item } }) }
        .let { now -> held[0]?.takeIf { it == now } ?: now.also { held[0] = it } }
    return remember(fastDays, lunarEveryDay, today, categories, summaries, capacity, line, stickers, lanes) {
        CellLook(fastDays, lunarEveryDay, today, categories, summaries, capacity, line, stickers, lanes, addOn)
    }
}

/**
 * The month as Lifebear shows it: week after week in one scrolling list that settles on a
 * row, months taking turns on white and grey with their number large and faint behind
 * them. Events are solid bars in their category colour, to-dos a ring and a title; what
 * does not fit shows as +N. Tapping a day opens its drawer; that is all a day does.
 * The list keeps its height whatever is over it, and stands higher as one layer ([up]). It holds one row more
 * than shows, so that the week after a day in its last row is there when that day comes to the top.
 */
@Composable
private fun MonthView(
    list: LazyListState,
    rows: WeekRows,
    rowHeight: Dp,
    look: CellLook,
    selected: LocalDate?,
    /** How far up the whole month stands, in px; read only by its layer. */
    up: () -> Float,
    onDay: (LocalDate) -> Unit,
    onViewport: (Rect) -> Unit,
    modifier: Modifier,
) {
    val measurer = rememberTextMeasurer()
    val frameFill = Lotus.colors.ink.copy(alpha = 0.11f)
    val frameLine = Lotus.colors.accent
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
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .onGloballyPositioned { onViewport(it.boundsInRoot()) }
                // The month goes up behind the weekday names, not over them.
                .clipToBounds(),
        ) {
            LazyColumn(
                state = list,
                flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Start),
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(Alignment.Top, unbounded = true)
                    .height(rowHeight * (MONTH_ROWS + 1))
                    .graphicsLayer { translationY = -up() }
                    .drawWithContent {
                        drawContent()
                        val shown = list.layoutInfo.visibleItemsInfo
                        if (shown.isEmpty()) return@drawWithContent
                        val first = shown.first()
                        val rowPx = rowHeight.toPx()
                        // Each month's number, large and faint, in the middle of its weeks.
                        var m = YearMonth.from(rows.first(first.index))
                        val lastMonth = YearMonth.from(rows.first(shown.last().index).plusDays(6))
                        while (m <= lastMonth) {
                            val a = rows.indexOf(m.atDay(1))
                            val b = rows.indexOf(m.atEndOfMonth())
                            val mid = first.offset + ((a + b + 1) / 2f - first.index) * rowPx
                            val text = measurer.measure(m.monthValue.toString(), watermark)
                            drawText(text, topLeft = Offset((size.width - text.size.width) / 2, mid - text.size.height / 2))
                            m = m.plusMonths(1)
                        }
                        // As in Lifebear: today's cell a shade of grey, the open day an ink frame round what it holds.
                        val w = size.width / 7f
                        val line = 2.dp.toPx()
                        fun cell(day: LocalDate): Offset {
                            val index = rows.dayIndex(day)
                            return Offset((index % 7) * w, first.offset + (index / 7 - first.index) * rowPx)
                        }
                        cell(look.today).let { drawRect(frameFill, it, Size(w, rowPx)) }
                        selected?.let { day ->
                            val at = cell(day)
                            drawRect(frameLine, Offset(at.x + line / 2, at.y + line / 2), Size(w - line, rowPx - line), style = Stroke(line))
                        }
                    },
            ) {
                items(rows.count, key = { it }) { i ->
                    WeekRow(i, rows, rowHeight, look, selected, onDay)
                }
            }
        }
    }
}

/** One week's seven cells. */
@Composable
private fun WeekRow(row: Int, rows: WeekRows, rowHeight: Dp, look: CellLook, selected: LocalDate?, onDay: (LocalDate) -> Unit) {
    val letter = LocalInterfaceScript.current
    val week = remember(rows, row) { rows.week(row) }
    val labels = remember(week, look.fastDays, look.lunarEveryDay, letter) {
        week.map { d -> look.fastDays?.let { lunarLabel(d, it, look.lunarEveryDay)?.let { l -> l.copy(text = l.text?.let(letter::invoke)) } } }
    }
    // Taken out of the look, so that a cell's lambdas stay the same while its day does.
    val addOn = look.addOn
    Row(Modifier.fillMaxWidth().height(rowHeight)) {
        week.forEachIndexed { col, d ->
            DayCell(
                day = d,
                lunar = labels[col],
                shaded = shadedMonth(d),
                isToday = d == look.today,
                isSelected = d == selected,
                firstColumn = col == 0,
                lastColumn = col == week.lastIndex,
                summary = look.summaries[d],
                categories = look.categories,
                capacity = look.capacity,
                line = look.line,
                onClick = { onDay(d) },
                stickers = look.stickers,
                lanes = look.lanes,
                onLongClick = { addOn(d) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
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
    firstColumn: Boolean,
    lastColumn: Boolean,
    summary: DaySummary?,
    categories: Map<String, Category>,
    capacity: Int,
    line: Dp,
    onClick: () -> Unit,
    stickers: StickerMoves,
    lanes: Map<String, Int>,
    /** Held down: add on this day. */
    onLongClick: () -> Unit,
    modifier: Modifier,
) {
    // Read through LocalResources, so what is said follows a change of locale or script.
    val resources = LocalResources.current
    val haptic = LocalHapticFeedback.current
    val letter = LocalInterfaceScript.current
    // Fainter than the app's hairline, as Lifebear's month (#EFEFEF across, #F4F4F4 down, measured 11-28): the days, not the grid.
    val rule = lerp(Lotus.colors.hairline, MaterialTheme.colorScheme.background, 0.4f)
    // Appointments first (all-day, then by the hour), then to-dos, so what is fixed is never the one left out.
    val occ = remember(summary) { summary?.occurrences.orEmpty().sortedWith(compareBy({ it.item.kind != RecordType.Event }, { it.item.time ?: -1 })) }
    // A cell too short for any line (the drawer is open) shows a dot per item instead.
    val dots = capacity == 0
    // A holy day takes a line of its own under the date. A fast day's mark (六齋 or 十齋) stands beside the date,
    // in the lunar day's place; a 節氣 or 初一's month that it moves takes the line under the date instead.
    val holyLine = lunar?.holy == true && !dots
    val fastMark = lunar?.fast?.let { stringResource(it.short()) }
    val moved = lunar?.text?.takeIf { fastMark != null && !lunar.plain && !lunar.holy && !dots }
    val aside = lunar?.text?.takeIf { holyLine || moved != null }
    val room = if (aside != null) capacity - 1 else capacity
    // As in Lifebear, every line holds an item; the rest are counted in the corner over the last one.
    val lines = remember(occ, lanes) { cellLines(occ, lanes) }
    val shown = if (dots) emptyList() else lines.take(room.coerceAtLeast(0))
    val hidden = if (dots) 0 else occ.size - shown.count { it != null }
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
            .combinedClickable(
                onLongClickLabel = stringResource(R.string.journal_add_on_day),
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
                onClick = onClick,
            )
            // Worked out only when TalkBack or a test asks, not for every cell as the month scrolls.
            .semantics(mergeDescendants = true) { contentDescription = cellDescription(resources, letter, day, summary, lunar); this.selected = isSelected },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 2.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
            // The date 5dp in from the cell's edge, as Lifebear's, today's square close round it.
            Box(
                Modifier
                    .heightIn(min = 20.dp)
                    .background(if (isToday) Lotus.colors.accent else Color.Transparent)
                    .padding(horizontal = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    day.dayOfMonth.toString(),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    // A plain weight in a softened ink, as Lifebear's (#424242): the days read light and the month airy.
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        isToday -> Lotus.colors.paper
                        day.dayOfWeek == DayOfWeek.SUNDAY -> Lotus.colors.sunday
                        day.dayOfWeek == DayOfWeek.SATURDAY -> Lotus.colors.saturday
                        else -> lerp(Lotus.colors.ink, Lotus.colors.inkSoft, 0.5f)
                    },
                )
            }
            val beside = fastMark ?: lunar?.text?.takeIf { aside == null }
            if (beside != null) {
                val cut = rememberWholeCut()
                Text(
                    beside,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = if (fastMark != null) FontWeight.Medium else null,
                    color = if (fastMark != null || lunar?.holy == true) Lotus.colors.holiday else Lotus.colors.inkFaint,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    onTextLayout = cut::measure,
                    modifier = Modifier.padding(start = 2.dp).wholeCut(cut),
                )
            }
            }
            // Stretches of days first, each on its own line, so that nothing under the date breaks their bars.
            val stretches = shown.indexOfLast { it?.item?.endDate != null } + 1
            shown.take(stretches).forEach { o ->
                if (o == null) Spacer(Modifier.height(line)) else CellLine(o, categoryColor(o.item, categories), line, gap = 2.dp, firstColumn = firstColumn)
            }
            if (aside != null && holyLine) {
                HolyBar(aside)
            } else if (aside != null) {
                val cut = rememberWholeCut()
                Text(
                    aside,
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    color = Lotus.colors.inkFaint,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    onTextLayout = cut::measure,
                    modifier = Modifier.padding(start = 3.dp).wholeCut(cut),
                )
            }
            shown.drop(stretches).forEach { o ->
                if (o != null) CellLine(o, categoryColor(o.item, categories), line)
            }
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
                            compactCount(summary.recited, stringResource(R.string.ten_thousand), integerResource(R.integer.compact_step)),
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
    val lifted: () -> String?,
    val onTap: (Sticker, Offset) -> Unit,
    val onDrag: (StickerDrag?) -> Unit,
    val onDrop: () -> Unit,
)

/** A sticker on a day. A tap brings its little menu and a press held lifts it to carry to another day (it hides while it is carried). */
@Composable
private fun PlacedSticker(st: Sticker, art: StickerArt, size: Dp, moves: StickerMoves, modifier: Modifier) {
    val here = remember { PlaceHolder() }
    val m by rememberUpdatedState(moves)
    Image(
        painterResource(art.image),
        null,
        modifier
            .size(size)
            .onPlaced { here.at = it }
            .graphicsLayer { alpha = if (moves.lifted() == st.id) 0f else 1f }
            .stickerGestures(
                key = st.id,
                origin = { here.at?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero },
                onTap = { here.at?.takeIf { it.isAttached }?.let { m.onTap(st, it.boundsInRoot().center) } },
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
internal fun MoreCorner(hidden: Int, modifier: Modifier) {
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
 * One item in a month cell: an event as a solid bar, a to-do as a ring and its title, filled and struck
 * through once done. A bar of several days runs on through the [gap] to the next day's, its title on its
 * first day and at the start of each week ([firstColumn]). A title too long stops at its last whole character.
 * What comes back every day ([routine]) is the same bar in a wash of its colour with its edge drawn, so that a
 * day's practice that is always there keeps quiet beside what happens once.
 */
@Composable
internal fun CellLine(o: Occurrence, color: Color, line: Dp, gap: Dp = 0.dp, firstColumn: Boolean = false) {
    val cut = rememberWholeCut()
    if (o.item.kind == RecordType.Event) {
        val opens = o.item.endDate == null || o.item.date == o.day.toString()
        val closes = o.item.endDate == null || o.item.endDate == o.day.toString()
        val routine = o.item.routine
        Text(
            if (opens || firstColumn) o.item.title else "",
            fontSize = 11.sp,
            lineHeight = 12.sp,
            fontWeight = if (routine) FontWeight.Medium else FontWeight.Bold,
            color = if (routine) Lotus.colors.ink else onShade(color),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            onTextLayout = cut::measure,
            modifier = Modifier
                .layout { m, c ->
                    val left = if (opens) 0 else gap.roundToPx()
                    val wide = c.maxWidth + left + if (closes) 0 else gap.roundToPx()
                    val p = m.measure(c.copy(minWidth = wide, maxWidth = wide))
                    layout(c.maxWidth, p.height) { p.place(-left, 0) }
                }
                .height(line)
                .clip(RoundedCornerShape(topStart = if (opens) 2.dp else 0.dp, bottomStart = if (opens) 2.dp else 0.dp, topEnd = if (closes) 2.dp else 0.dp, bottomEnd = if (closes) 2.dp else 0.dp))
                .then(if (routine) Modifier.routineWash(color) else Modifier.background(color))
                .padding(horizontal = 3.dp)
                .wrapContentHeight(Alignment.CenterVertically)
                .wholeCut(cut),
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
                lineHeight = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (o.done) Lotus.colors.inkFaint else Lotus.colors.ink,
                textDecoration = if (o.done) TextDecoration.LineThrough else null,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                onTextLayout = cut::measure,
                modifier = Modifier.padding(start = 2.dp).wholeCut(cut),
            )
        }
    }
}

/** An event that comes back every day: the practice that is always there, not something that happens. */
internal val org.foyue.lotus.data.Record.routine: Boolean get() = kind == RecordType.Event && repeat == Repeat.Daily

/** A routine's ground: a wash of its colour, and its colour as a thin edge at its start. */
internal fun Modifier.routineWash(color: Color): Modifier = drawBehind {
    drawRect(color.copy(alpha = ROUTINE_WASH))
    drawRect(color, size = Size(2.5.dp.toPx(), size.height))
}

/** How much of its colour a routine's ground holds. */
private const val ROUTINE_WASH = 0.2f

/**
 * The selected day's drawer, rising from the bottom. Drawn up by its head or its list it covers the
 * month, drawn down it goes back or closes; a tap on the same day or Back closes it too, so it has no ✕.
 * Sideways it turns to the day before or after. It has one height, the whole of the place it rises in,
 * and only ever moves as a layer.
 */
@Composable
private fun DaySheet(
    day: LocalDate,
    rows: WeekRows,
    /** The fast days, or null when lunar dates are off. */
    fastDays: FastDays?,
    /** The pages read so far: this day's and those either side as soon as they have come. */
    pages: Map<LocalDate, DayDetail>,
    today: LocalDate,
    categories: Map<String, Category>,
    full: Boolean,
    /** How much of its height is below the screen just now, which its list leaves room for. */
    below: Dp,
    onFull: (Boolean) -> Unit,
    /** The finger moved the drawer by this many px (down is positive); returns what it took. */
    onDrag: (Float) -> Float,
    /** The finger let go, at this speed in px/s (down is positive). */
    onRelease: (Float) -> Unit,
    /** Turned to another day. */
    onTurn: (LocalDate) -> Unit,
    onDone: (Occurrence, Boolean) -> Unit,
    onOpen: (Route) -> Unit,
    onSelectTab: (Tab) -> Unit,
    onAdd: (LocalDate) -> Unit,
    /** 記一筆 under a sticker: a new record on that day named after it. */
    onNote: (LocalDate, String) -> Unit,
    onStickers: () -> Unit,
    onRemoveSticker: (Sticker) -> Unit,
    modifier: Modifier,
) {
    val dayBefore = stringResource(R.string.journal_day_before)
    val dayAfter = stringResource(R.string.journal_day_after)
    val expand = stringResource(R.string.journal_expand_day)
    val collapse = stringResource(R.string.journal_close_day)
    val drag by rememberUpdatedState(onDrag)
    val release by rememberUpdatedState(onRelease)
    val turned by rememberUpdatedState(onTurn)
    val current by rememberUpdatedState(day)
    val pager = rememberPagerState(initialPage = rows.dayIndex(day)) { rows.days }
    LaunchedEffect(pager, rows) {
        snapshotFlow { pager.settledPage }.collect { page ->
            val to = rows.dayAt(page)
            if (to != current) turned(to)
        }
    }
    // A day chosen from elsewhere (a tap in the month, the week or day turning) brings its page here.
    LaunchedEffect(day) {
        val to = rows.dayIndex(day)
        if (pager.settledPage != to) pager.scrollToPage(to)
    }
    // As in a bottom sheet, the list hands the finger to the drawer: up grows it before the list scrolls;
    // down, once the list is at its top, lowers it.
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

            /**
             * The list that was moving the drawer has gone (its day turned, the drawer closed) with the
             * finger still on it, so no fling ever comes: the drawer lets go where it stands rather than
             * staying there, held by a drag that can no longer end.
             */
            fun letGo() {
                if (!moved) return
                moved = false
                release(0f)
            }
        }
    }
    // Lifebear's: small corners and a light edge, so it reads as a sheet laid on the month.
    val shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
    Box(
        modifier
            .fillMaxWidth()
            .shadow(4.dp, shape, clip = false)
            .clip(shape)
            .background(daySheetColor())
            // Nothing beneath the drawer answers a finger on it, wherever the rows are not.
            .pointerInput(Unit) {}
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(dayBefore) { turned(current.minusDays(1)); true },
                    CustomAccessibilityAction(dayAfter) { turned(current.plusDays(1)); true },
                )
            },
    ) {
        // Only the page in sight is composed; the finger brings the next, whose words are already read.
        HorizontalPager(state = pager, beyondViewportPageCount = 0, key = { it }, modifier = Modifier.fillMaxSize()) { page ->
            val shown = remember(rows, page) { rows.dayAt(page) }
            Column(Modifier.fillMaxSize()) {
                // The whole head drags, not only the handle.
                Column(
                    Modifier.draggable(
                        rememberDraggableState { drag(it) },
                        Orientation.Vertical,
                        onDragStopped = { release(it) },
                    ),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(12.dp)
                            .clickable(onClickLabel = if (full) collapse else expand) { onFull(!full) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(Lotus.colors.hairline))
                    }
                    // One line, as Lifebear's: the date, then 今天 and the lunar day in grey, then the two icons.
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        // The grey part goes under the date when the line is too short for both (a large font,
                        // a long holy day); nothing is cut off.
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(Modifier.weight(1f), verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
                            Text(dayTitle(shown), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(end = 8.dp))
                            val lunar = fastDays?.let { lunarLine(shown, it) }
                            val todayWord = stringResource(R.string.journal_today).takeIf { shown == today }
                            val aside = buildAnnotatedString {
                                todayWord?.let { append(it) }
                                if (todayWord != null && lunar != null) append(" · ")
                                lunar?.let { append(it) }
                            }
                            if (aside.isNotEmpty()) Text(aside, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                        }
                        TipIconButton(LotusIcons.MoodSmile, stringResource(R.string.stickers), onStickers)
                        // The bar's ＋ adds on the open day; only while the drawer covers the bar does it have one of its own.
                        if (full) TipIconButton(LotusIcons.Plus, stringResource(R.string.journal_add_on_day), { onAdd(shown) })
                    }
                }
                Hairline()
                pages[shown]?.let { detail ->
                    DisposableEffect(Unit) { onDispose { handOver.letGo() } }
                    LazyColumn(
                        Modifier.fillMaxSize().nestedScroll(handOver),
                        contentPadding = PaddingValues(bottom = 24.dp + below),
                    ) {
                        dayEntries(
                            shown, detail, shown == today, categories, onDone, onOpen, onSelectTab,
                            onRemoveSticker = onRemoveSticker,
                            onNote = { onNote(shown, it) },
                        )
                    }
                }
            }
        }
    }
}

private fun cellDescription(res: Resources, letter: org.foyue.lotus.core.ScriptDisplay, day: LocalDate, summary: DaySummary?, lunar: LunarLabel?): String {
    val week = res.getStringArray(R.array.weekday_short)[day.dayOfWeek.value - 1]
    val parts = mutableListOf(res.getString(R.string.journal_day_title, day.monthValue, day.dayOfMonth, week))
    if (lunar != null) {
        Lunar.of(day)?.let { l ->
            val said = mutableListOf(l.name)
            SolarTerms.on(day)?.let { said += it }
            HolyDays.on(l, Lunar.monthLength(day) ?: 30)?.let { said += it.name }
            lunar.fast?.let { said += res.getString(it.dayLabel()) }
            parts += letter(said.joinToString(" · "))
        }
    }
    if (summary != null) {
        if (summary.occurrences.isNotEmpty()) parts += summary.occurrences.joinToString("、") { it.item.title }
        if (summary.recited > 0) parts += res.getString(R.string.journal_cell_recited, summary.recited)
        if (summary.hasWriting) parts += res.getString(R.string.journal_has_records)
        summary.stickers.mapNotNull { StickerArt.of(it.key) }.forEach { parts += res.getString(it.label) }
    }
    return parts.joinToString("，")
}

/** The month's row height as it was before the tray came up; not state, as nothing is drawn from its changing. */
private class KeptRow {
    var height: Dp = 0.dp
}
