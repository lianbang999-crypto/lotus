package org.foyue.lotus.feature.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.dates
import org.foyue.lotus.core.today
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.theme.Lotus
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs

enum class CalendarMode { Month, Week }

class JournalViewModel(private val c: AppContainer) : ViewModel() {
    val weekStart: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val today: StateFlow<LocalDate> = c.time.dates().stateIn(viewModelScope, SharingStarted.Eagerly, c.time.today())

    private val _mode = MutableStateFlow(CalendarMode.Month)
    val mode: StateFlow<CalendarMode> = _mode.asStateFlow()

    /** A day inside the month or week on screen. */
    private val _anchor = MutableStateFlow(c.time.today())
    val anchor: StateFlow<LocalDate> = _anchor.asStateFlow()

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

    fun setMode(m: CalendarMode) {
        _mode.value = m
    }

    fun shift(by: Long) {
        _anchor.value = when (_mode.value) {
            CalendarMode.Month -> _anchor.value.plusMonths(by)
            CalendarMode.Week -> _anchor.value.plusWeeks(by)
        }
    }

    fun goToday() {
        _anchor.value = today.value
    }

    fun setDone(o: Occurrence, done: Boolean) = c.agenda.setDone(o, done)

    val showDaily: StateFlow<Boolean> = c.settings.monthShowsDaily.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setShowDaily(on: Boolean) {
        viewModelScope.launch { c.settings.setMonthShowsDaily(on) }
    }
}

@Composable
fun JournalScreen(onOpen: (Route) -> Unit) {
    val vm = lotusViewModel { JournalViewModel(it) }
    val mode by vm.mode.collectAsStateWithLifecycle()
    val anchor by vm.anchor.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val summaries by vm.summaries.collectAsStateWithLifecycle()
    val showDaily by vm.showDaily.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            // The title takes whatever the arrows and the Today button leave, so a week range fits.
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.shift(-1) }) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.journal_previous))
                }
                Text(
                    periodTitle(mode, anchor, vm.weekStart, today),
                    style = if (mode == CalendarMode.Month) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                IconButton(onClick = { vm.shift(1) }) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.journal_next))
                }
            }
            TextButton(onClick = vm::goToday) { Text(stringResource(R.string.journal_today), color = Lotus.colors.lotus) }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            ModeSwitch(mode, vm::setMode)
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Outlined.FilterList, stringResource(R.string.journal_view_options), tint = Lotus.colors.inkSoft)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.journal_show_daily)) },
                        leadingIcon = { Checkbox(checked = showDaily, onCheckedChange = null) },
                        onClick = { vm.setShowDaily(!showDaily); menu = false },
                    )
                }
            }
            IconButton(onClick = { onOpen(Route.Notes) }) {
                Icon(Icons.Outlined.EditNote, stringResource(R.string.notes_title), tint = Lotus.colors.inkSoft)
            }
            IconButton(onClick = { onOpen(Route.JournalItem(null, anchorForNew(mode, anchor, today).toString())) }) {
                Icon(Icons.Outlined.Add, stringResource(R.string.journal_add), tint = Lotus.colors.lotus)
            }
        }

        val density = LocalDensity.current
        val swipe = Modifier.pointerInput(mode) {
            val threshold = with(density) { 72.dp.toPx() }
            var dragged = 0f
            detectHorizontalDragGestures(
                onDragStart = { dragged = 0f },
                onDragEnd = { if (abs(dragged) > threshold) vm.shift(if (dragged < 0) 1 else -1) },
            ) { _, dx -> dragged += dx }
        }
        when (mode) {
            CalendarMode.Month -> MonthView(
                month = YearMonth.from(anchor),
                weekStart = vm.weekStart,
                today = today,
                // Daily routines fill every cell; the week and day views still show them.
                summaries = if (showDaily) summaries else summaries.mapValues { (_, s) -> s.copy(occurrences = s.occurrences.filter { it.item.repeat != Repeat.Daily }) },
                onDay = { onOpen(Route.JournalDay(it.toString())) },
                modifier = Modifier.weight(1f).then(swipe),
            )
            CalendarMode.Week -> WeekView(
                days = weekOf(anchor, vm.weekStart),
                today = today,
                summaries = summaries,
                onDay = { onOpen(Route.JournalDay(it.toString())) },
                onDone = vm::setDone,
                modifier = Modifier.weight(1f).then(swipe),
            )
        }
    }
}

/** New items go on today when today is on screen, else on the first day shown. */
private fun anchorForNew(mode: CalendarMode, anchor: LocalDate, today: LocalDate): LocalDate = when (mode) {
    CalendarMode.Month -> if (YearMonth.from(anchor) == YearMonth.from(today)) today else YearMonth.from(anchor).atDay(1)
    CalendarMode.Week -> anchor
}

@Composable
private fun periodTitle(mode: CalendarMode, anchor: LocalDate, weekStart: DayOfWeek, today: LocalDate): String = when (mode) {
    CalendarMode.Month -> stringResource(R.string.journal_month_title, anchor.year, anchor.monthValue)
    CalendarMode.Week -> {
        val days = weekOf(anchor, weekStart)
        val (first, last) = days.first() to days.last()
        // 10月25日 – 31日, or 10月28日 – 11月3日 across a month end.
        val end = if (first.month == last.month) stringResource(R.string.journal_day_only, last.dayOfMonth) else shortDate(last)
        val range = shortDate(first) + " – " + end
        if (days.last().year == today.year) range else stringResource(R.string.journal_year_prefix, days.last().year) + range
    }
}

@Composable
private fun ModeSwitch(mode: CalendarMode, onMode: (CalendarMode) -> Unit) {
    val modes = listOf(CalendarMode.Month to R.string.journal_mode_month, CalendarMode.Week to R.string.journal_mode_week)
    SingleChoiceSegmentedButtonRow {
        modes.forEachIndexed { i, (m, label) ->
            SegmentedButton(
                selected = mode == m,
                onClick = { onMode(m) },
                shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                icon = {},
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = Lotus.colors.lotusSoft,
                    activeContentColor = Lotus.colors.ink,
                    inactiveContainerColor = Color.Transparent,
                    inactiveContentColor = Lotus.colors.inkSoft,
                ),
            ) { Text(stringResource(label)) }
        }
    }
}

@Composable
private fun MonthView(
    month: YearMonth,
    weekStart: DayOfWeek,
    today: LocalDate,
    summaries: Map<LocalDate, DaySummary>,
    onDay: (LocalDate) -> Unit,
    modifier: Modifier,
) {
    val weeks = monthWeeks(month, weekStart)
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            weeks.first().forEach { d ->
                val weekend = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
                Text(
                    weekdayNarrow(d.dayOfWeek),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (weekend) Lotus.colors.lotus else Lotus.colors.inkFaint,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Hairline()
        weeks.forEach { week ->
            Row(Modifier.weight(1f).fillMaxWidth()) {
                week.forEach { d ->
                    DayCell(
                        day = d,
                        inMonth = YearMonth.from(d) == month,
                        isToday = d == today,
                        summary = summaries[d],
                        onClick = { onDay(d) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
            Hairline()
        }
        Legend()
    }
}

@Composable
private fun DayCell(day: LocalDate, inMonth: Boolean, isToday: Boolean, summary: DaySummary?, onClick: () -> Unit, modifier: Modifier) {
    val describe = cellDescription(day, summary)
    Column(
        modifier
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = describe }
            .padding(horizontal = 2.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            Modifier.size(30.dp).clip(CircleShape).background(if (isToday) Lotus.colors.lotus else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                day.dayOfMonth.toString(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    isToday -> MaterialTheme.colorScheme.onPrimary
                    inMonth -> Lotus.colors.ink
                    else -> Lotus.colors.inkFaint.copy(alpha = 0.6f)
                },
            )
        }
        val occ = summary?.occurrences.orEmpty()
        occ.take(2).forEach { o -> EntryChip(o, faded = !inMonth) }
        if (occ.size > 2) {
            Text("+${occ.size - 2}", fontSize = 11.sp, lineHeight = 13.sp, color = Lotus.colors.inkFaint)
        }
        Spacer(Modifier.weight(1f))
        if (summary != null) {
            // Marks and the count on separate lines, so a large font never cuts the number.
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                if (summary.read + summary.notes > 0) Dot(Lotus.colors.gold)
                if (summary.diaries > 0) Dot(Lotus.colors.transInk)
                if (summary.reflected) Dot(Lotus.colors.good)
            }
            if (summary.recited > 0) {
                Text(
                    compactCount(summary.recited, stringResource(R.string.ten_thousand)),
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    color = Lotus.colors.lotus,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun EntryChip(o: Occurrence, faded: Boolean) {
    val event = o.item.kind == RecordType.Event
    Text(
        o.item.title,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        maxLines = 1,
        overflow = TextOverflow.Clip,
        color = if (o.done || faded) Lotus.colors.inkFaint else Lotus.colors.ink,
        textDecoration = if (o.done) TextDecoration.LineThrough else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(3.dp))
            .background(if (event) Lotus.colors.gold.copy(alpha = 0.16f) else Lotus.colors.lotusSoft)
            .padding(horizontal = 3.dp),
    )
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.size(6.dp).clip(CircleShape).background(color))
}

@Composable
private fun Legend() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.journal_legend_recited), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.lotus)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Dot(Lotus.colors.gold)
            Text(stringResource(R.string.journal_legend_read), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Dot(Lotus.colors.transInk)
            Text(stringResource(R.string.journal_legend_diary), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Dot(Lotus.colors.good)
            Text(stringResource(R.string.journal_legend_reflected), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }
    }
}

@Composable
private fun cellDescription(day: LocalDate, summary: DaySummary?): String {
    val parts = mutableListOf(dayTitle(day))
    if (summary != null) {
        if (summary.occurrences.isNotEmpty()) parts += stringResource(R.string.journal_cell_items, summary.occurrences.size)
        if (summary.recited > 0) parts += stringResource(R.string.journal_cell_recited, summary.recited)
        if (summary.read + summary.notes > 0) parts += stringResource(R.string.journal_legend_read)
        if (summary.diaries > 0) parts += stringResource(R.string.journal_legend_diary)
        if (summary.reflected) parts += stringResource(R.string.journal_legend_reflected)
    }
    return parts.joinToString("，")
}

@Composable
private fun WeekView(
    days: List<LocalDate>,
    today: LocalDate,
    summaries: Map<LocalDate, DaySummary>,
    onDay: (LocalDate) -> Unit,
    onDone: (Occurrence, Boolean) -> Unit,
    modifier: Modifier,
) {
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(days, key = { it.toString() }) { d ->
            WeekDayCard(d, d == today, summaries[d], onClick = { onDay(d) }, onDone = onDone)
        }
    }
}

@Composable
private fun WeekDayCard(day: LocalDate, isToday: Boolean, summary: DaySummary?, onClick: () -> Unit, onDone: (Occurrence, Boolean) -> Unit) {
    val number = NumberFormat.getIntegerInstance()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(dayTitle(day), style = MaterialTheme.typography.titleMedium, color = if (isToday) Lotus.colors.lotus else Lotus.colors.ink)
            if (isToday) {
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.journal_today),
                    style = MaterialTheme.typography.labelMedium,
                    color = Lotus.colors.lotus,
                    modifier = Modifier.clip(CircleShape).background(Lotus.colors.lotusSoft).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        val occ = summary?.occurrences.orEmpty()
        occ.forEach { o -> OccurrenceLine(o, onDone) }
        val stats = buildList {
            if (summary != null && summary.recited > 0) add(stringResource(R.string.journal_stat_recited, number.format(summary.recited)))
            if (summary != null && summary.read > 0) add(stringResource(R.string.journal_stat_read, summary.read))
            if (summary != null && summary.notes > 0) add(stringResource(R.string.journal_stat_notes, summary.notes))
            if (summary != null && summary.diaries > 0) add(stringResource(R.string.journal_legend_diary))
            if (summary?.reflected == true) add(stringResource(R.string.journal_legend_reflected))
        }
        if (occ.isEmpty() && stats.isEmpty()) {
            Text(stringResource(R.string.journal_nothing), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
        }
        if (stats.isNotEmpty()) {
            Text(stats.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
        }
    }
}
