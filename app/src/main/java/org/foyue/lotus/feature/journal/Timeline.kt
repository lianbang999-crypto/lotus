package org.foyue.lotus.feature.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.foyue.lotus.ui.beat
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import kotlinx.coroutines.delay
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.core.lastDay
import org.foyue.lotus.R
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.rememberWholeCut
import org.foyue.lotus.ui.components.wholeCut
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.onShade
import org.foyue.lotus.ui.theme.outline

/** Lifebear's: a day 1800dp tall, so 75dp to the hour, under a 40dp ruler. */
private val HOUR = 75.dp

/** How far under the band a tapped hour's block is brought, so a little of the hour before it shows. */
private val ADDING_LEAD = 24.dp
internal val RULER = 40.dp

/** The band's height in a day's column when it holds more than one thing: two rows, the rest scrolling; half that otherwise. */
private val DAY_BAND = 84.dp

/** However short an event, this much of it shows. */
private val MIN_BLOCK = 24.dp

/** A record has one time and no end, so a block stands for an hour. */
internal const val BLOCK_MINUTES = 60

/** At most this many lines in a day's all-day band; the rest are counted. Two, as Lifebear's week band holds. */
private const val BAND_LINES = 2

/** Today's column in the week, as Lifebear's: a breath of grey. */
private const val TODAY_SHADE = 0.045f

/** When [o] ends in its day: as said, or an hour on; never past midnight. */
internal fun endOf(o: Occurrence): Int = (o.item.endTime ?: (o.item.time!! + BLOCK_MINUTES)).coerceAtMost(24 * 60)

/** A timed item in its day, and which of how many side-by-side places it takes. */
internal data class TimelineBlock(val o: Occurrence, val lane: Int, val lanes: Int)

/**
 * Items that overlap stand side by side, each in the first place free; a run of overlapping items
 * shares one width, so that a block does not change width along its run. Only timed items.
 */
internal fun timelineBlocks(items: List<Occurrence>): List<TimelineBlock> {
    val timed = items.filter { it.item.time != null }.sortedWith(compareBy({ it.item.time }, { it.item.createdAt }))
    val out = ArrayList<TimelineBlock>(timed.size)
    var run = ArrayList<Pair<Occurrence, Int>>()
    var runEnd = Int.MIN_VALUE
    var laneEnds = ArrayList<Int>()
    fun finish() {
        run.forEach { (o, lane) -> out += TimelineBlock(o, lane, laneEnds.size) }
        run = ArrayList()
        laneEnds = ArrayList()
    }
    timed.forEach { o ->
        val start = o.item.time!!
        if (start >= runEnd) {
            finish()
            runEnd = start
        }
        val end = endOf(o)
        val free = laneEnds.indexOfFirst { it <= start }
        val lane = if (free >= 0) free else laneEnds.size
        if (free >= 0) laneEnds[free] = end else laneEnds += end
        run += o to lane
        runEnd = maxOf(runEnd, end)
    }
    finish()
    return out
}

/**
 * The week as Lifebear shows it: seven columns with a ruler of hours, what has no hour in a band above
 * them, and the weeks turning sideways. A tap on a date or an empty part of a day opens that day's drawer,
 * a tap on a block opens what it names.
 */
@Composable
internal fun Timeline(
    rows: WeekRows,
    /** One day's column, not a week's seven. */
    single: Boolean,
    /** Where all the hours stand, so that a change of view keeps them. */
    scroll: ScrollState,
    weekDay: LocalDate,
    selected: LocalDate?,
    look: CellLook,
    /** Settled on another week or day: the day it is now on, the same weekday if a week. */
    onTurn: (LocalDate) -> Unit,
    onDay: (LocalDate) -> Unit,
    onItem: (Occurrence) -> Unit,
    /** A to-do ticked where it stands, in a day's column. */
    onDone: (Occurrence, Boolean) -> Unit,
    /** A tap on an empty place in the hours: that day, in minutes after midnight, to the half hour. */
    onHour: (LocalDate, Int) -> Unit,
    /** Where a tap on an empty hour is adding, while its sheet is up: that day and minute. */
    adding: Pair<LocalDate, Int>?,
    animate: Boolean,
    modifier: Modifier,
) {
    fun pageOf(day: LocalDate) = if (single) rows.dayIndex(day) else rows.indexOf(day)
    // A page is a week or a day: a change of view makes a new pager, or a week's number would be read as a day's (and land in 1918).
    val pager = key(single) { rememberPagerState(initialPage = pageOf(weekDay)) { if (single) rows.days else rows.count } }
    val current by rememberUpdatedState(weekDay)
    val turned by rememberUpdatedState(onTurn)
    LaunchedEffect(pager, rows, single) {
        snapshotFlow { pager.settledPage }.collect { page ->
            if (page != pageOf(current)) turned(if (single) rows.dayAt(page) else rows.sameWeekday(current, page))
        }
    }
    // A day chosen from elsewhere (今天, a reminder, a picked month, the drawer) brings its page here.
    LaunchedEffect(weekDay, single) {
        val to = pageOf(weekDay)
        if (pager.settledPage == to) return@LaunchedEffect
        if (animate && abs(to - pager.currentPage) == 1) pager.animateScrollToPage(to) else pager.scrollToPage(to)
    }
    // An empty hour tapped: its pale block is brought up under the band, so that it stays in sight over the sheet
    // that rises for it instead of lying under it. Where the hours then rest is left as it is when the sheet goes.
    val density = LocalDensity.current
    LaunchedEffect(adding) {
        val minute = adding?.second ?: return@LaunchedEffect
        val top = with(density) { (HOUR * minute / 60).roundToPx() }
        val lead = with(density) { ADDING_LEAD.roundToPx() }
        if (top - scroll.value in 0..lead * 2) return@LaunchedEffect
        val to = (top - lead).coerceIn(0, scroll.maxValue)
        if (animate) scroll.animateScrollTo(to, beat()) else scroll.scrollTo(to)
    }
    val now = rememberMinuteOfDay()
    HorizontalPager(state = pager, beyondViewportPageCount = 1, key = { it }, modifier = modifier) { page ->
        val week = remember(rows, page, single) { if (single) listOf(rows.dayAt(page)) else rows.week(page) }
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        Column(Modifier.fillMaxSize()) {
            val letter = LocalInterfaceScript.current
            Row(Modifier.fillMaxWidth()) {
                Box(Modifier.width(RULER))
                week.forEach { d ->
                    // Under the date, its lunar day as the month shows it (a week's heads keep a line for it, so that
                    // the hours do not jump as weeks turn); a day's own head says the lunar date whole.
                    val fast = look.fastDays
                    val head = remember(d, fast, look.lunarEveryDay, letter) {
                        fast?.let { headLunar(d, it, look.lunarEveryDay) }?.let { l -> l.copy(text = l.text?.let(letter::invoke)) }
                    }
                    // A week's head says 六齋 or 十齋 in the lunar words' place, in a holy day's red.
                    val mark = head?.fast?.let { stringResource(it.short()) }
                    val lotus = Lotus.colors.holiday
                    val under = if (single) {
                        fast?.let { dayLunarLine(d, it) }
                    } else {
                        mark?.let { buildAnnotatedString { withStyle(SpanStyle(color = lotus, fontWeight = FontWeight.Medium)) { append(it) } } }
                            ?: head?.text?.let { AnnotatedString(it) }
                    }
                    DateHead(
                        d, d == look.today, !single && d == selected,
                        under = under,
                        keepLine = !single && fast != null,
                        large = single,
                        onClick = { onDay(d) }, onLongClick = { look.addOn(d) }, modifier = Modifier.weight(1f),
                    )
                }
            }
            Hairline()
            // A week's band keeps one height, so the hours do not jump as its pages turn; a day's fits what it holds,
            // one row for nothing or one thing, two at most (the rest scroll inside it).
            val band = if (single) {
                val d = week.first()
                val things = look.summaries[d]?.occurrences.orEmpty().count { it.item.time == null } +
                    (if (look.fastDays?.let { lunarLabel(d, it, false) }?.holy == true) 1 else 0)
                (if (things <= 1) DAY_BAND / 2 else DAY_BAND) * fontScale
            } else {
                (look.line + 2.dp) * BAND_LINES + 8.dp
            }
            // As Lifebear's week: today's column a breath of grey, down through the band and the hours.
            val todayAt = if (single) -1 else week.indexOf(look.today)
            val todayShade = Lotus.colors.ink.copy(alpha = TODAY_SHADE)
            val shadeToday = Modifier.drawBehind {
                if (todayAt >= 0) {
                    val ruler = RULER.toPx()
                    val w = (size.width - ruler) / week.size
                    drawRect(todayShade, Offset(ruler + todayAt * w, 0f), Size(w, size.height))
                }
            }
            Row(Modifier.fillMaxWidth().height(band).then(shadeToday)) {
                Box(Modifier.width(RULER).padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
                    Text(stringResource(R.string.journal_all_day), fontSize = 10.sp, lineHeight = 12.sp, color = Lotus.colors.inkFaint)
                }
                week.forEach { d ->
                    val holy = remember(d, look.fastDays, letter) {
                        look.fastDays?.let { lunarLabel(d, it, false) }?.takeIf { it.holy }?.text?.let(letter::invoke)
                    }
                    if (single) {
                        BandRows(holy, look, d, onDone, onItem, onClick = { onDay(d) }, modifier = Modifier.weight(1f))
                    } else {
                        BandDay(d, holy, look, firstColumn = d == week.first(), onClick = { onDay(d) }, modifier = Modifier.weight(1f))
                    }
                }
            }
            Hairline()
            Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
                HourLines(week.size, Modifier.fillMaxWidth().height(HOUR * 24).then(shadeToday))
                // Now runs under what is on, so it never strikes a title through; its dot stays over them at the column's edge.
                NowLine(week.indexOf(look.today), week.size, now, Modifier.fillMaxWidth().height(HOUR * 24), dot = false)
                Row(Modifier.fillMaxWidth().height(HOUR * 24).padding(start = RULER)) {
                    week.forEach { d ->
                        DayColumn(d, look, large = single, adding = adding?.takeIf { it.first == d }?.second, onHour = onHour, onItem = onItem, onDone = onDone, modifier = Modifier.weight(1f).fillMaxHeight())
                    }
                }
                NowLine(week.indexOf(look.today), week.size, now, Modifier.fillMaxWidth().height(HOUR * 24), dot = true)
            }
        }
    }
}

/**
 * A date over its column: its weekday, its number (today's in an ink block), the lunar words [under] it (a fast
 * day's 六齋 or 十齋 in the lotus's colour), and the frame when it is the open day. With [keepLine] the line under stands even
 * when empty, so that every week's heads are one height.
 */
@Composable
private fun DateHead(
    day: LocalDate,
    isToday: Boolean,
    isSelected: Boolean,
    under: AnnotatedString?,
    keepLine: Boolean,
    large: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier,
) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val addLabel = stringResource(R.string.journal_add_on_day)
    val fill = Lotus.colors.ink.copy(alpha = 0.11f)
    val ink = Lotus.colors.accent
    val tint = when (day.dayOfWeek) {
        DayOfWeek.SUNDAY -> Lotus.colors.sunday
        DayOfWeek.SATURDAY -> Lotus.colors.saturday
        else -> Lotus.colors.inkFaint
    }
    val described = dayTitle(day)
    Column(
        modifier
            .heightIn(min = 48.dp)
            .then(if (isSelected) Modifier.background(fill).border(2.dp, ink) else Modifier)
            .combinedClickable(
                onLongClickLabel = addLabel,
                onLongClick = {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    onLongClick()
                },
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = described
                this.selected = isSelected
            }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(weekdayNarrow(day.dayOfWeek), style = MaterialTheme.typography.labelSmall, color = tint, textAlign = TextAlign.Center)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .background(if (isToday) Lotus.colors.accent else Color.Transparent)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    day.dayOfMonth.toString(),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                    color = if (isToday) Lotus.colors.paper else if (tint == Lotus.colors.inkFaint) Lotus.colors.ink else tint,
                )
            }
        }
        if (large) {
            if (under != null) Text(under, style = MaterialTheme.typography.labelSmall, color = Lotus.colors.inkFaint, textAlign = TextAlign.Center)
        } else if (under != null || keepLine) {
            val cut = rememberWholeCut()
            Text(
                under ?: AnnotatedString(""),
                fontSize = 10.sp,
                lineHeight = 12.sp,
                color = Lotus.colors.inkFaint,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                onTextLayout = cut::measure,
                modifier = Modifier.wholeCut(cut),
            )
        }
    }
}

/** What has no hour on a day, as in its month cell: all-day events first, then to-dos. */
@Composable
private fun BandDay(day: LocalDate, holy: String?, look: CellLook, firstColumn: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val summary = look.summaries[day]
    val untimed = remember(summary, look.lanes) {
        cellLines(summary?.occurrences.orEmpty().filter { it.item.time == null }.sortedBy { it.item.kind != RecordType.Event }, look.lanes)
    }
    val room = BAND_LINES - if (holy != null) 1 else 0
    Box(modifier.clickable(onClick = onClick).padding(horizontal = 1.dp, vertical = 4.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // Stretches of days first, so that nothing breaks their bars.
            val shown = untimed.take(room)
            val stretches = shown.indexOfLast { it?.item?.endDate != null } + 1
            shown.take(stretches).forEach { o ->
                if (o == null) Spacer(Modifier.height(look.line)) else CellLine(o, categoryColor(o.item, look.categories), look.line, gap = 1.dp, firstColumn = firstColumn)
            }
            if (holy != null) HolyBar(holy)
            shown.drop(stretches).forEach { o ->
                if (o != null) CellLine(o, categoryColor(o.item, look.categories), look.line)
            }
        }
        val hidden = untimed.drop(room.coerceAtLeast(0)).count { it != null }
        if (hidden > 0) MoreCorner(hidden, Modifier.align(Alignment.BottomEnd))
    }
}

/** The same in a day's column, where there is room: each on its line, a to-do ticked with a tap and the rest scrolling. */
@Composable
private fun BandRows(
    holy: String?,
    look: CellLook,
    day: LocalDate,
    onDone: (Occurrence, Boolean) -> Unit,
    onItem: (Occurrence) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val summary = look.summaries[day]
    val untimed = remember(summary) { summary?.occurrences.orEmpty().filter { it.item.time == null }.sortedBy { it.item.kind != RecordType.Event } }
    Column(modifier.fillMaxHeight().clickable(onClick = onClick).verticalScroll(rememberScrollState())) {
        if (holy != null) {
            HolyBar(holy, Modifier.padding(start = 12.dp, top = 6.dp, end = 12.dp, bottom = 4.dp), across = false)
        }
        untimed.forEach { o ->
            val color = categoryColor(o.item, look.categories)
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onItem(o) }, verticalAlignment = Alignment.CenterVertically) {
                if (o.item.kind == RecordType.Todo) {
                    TickCircle(o.done, color, o.item.title) { onDone(o, it) }
                } else {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(color).border(1.dp, outline(color), CircleShape))
                    }
                }
                Text(
                    o.item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (o.done) Lotus.colors.inkFaint else Lotus.colors.ink,
                    textDecoration = if (o.done) TextDecoration.LineThrough else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                o.item.lastDay?.let {
                    Text(stringResource(R.string.item_until, shortDate(it)), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp))
                }
            }
        }
    }
}

/** The minute of the day now, changing on the minute, for drawing to read. */
@Composable
private fun rememberMinuteOfDay(): State<Int> {
    val time = LocalAppContainer.current.time
    return produceState(time.now().let { it.hour * 60 + it.minute }) {
        while (true) {
            delay((60 - time.now().second) * 1_000L)
            value = time.now().let { it.hour * 60 + it.minute }
        }
    }
}

/**
 * Where now is in today's column: one line of ink under what is on ([dot] false), or its dot at the column's
 * edge over them ([dot] true); nothing on another day's page. Only drawing reads the minute.
 */
@Composable
private fun NowLine(column: Int, columns: Int, now: State<Int>, modifier: Modifier, dot: Boolean) {
    if (column < 0) return
    val ink = Lotus.colors.accent
    Spacer(
        modifier.drawBehind {
            val y = now.value / 60f * HOUR.toPx()
            val left = RULER.toPx()
            val w = (size.width - left) / columns
            val x = left + column * w
            if (dot) drawCircle(ink, 3.5.dp.toPx(), Offset(x, y)) else drawLine(ink, Offset(x, y), Offset(x + w, y), 1.5.dp.toPx())
        },
    )
}

/** The ruler's hours and the lines across, a dashed one at each half hour, drawn once and not composed. */
@Composable
private fun HourLines(columns: Int, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val rule = Lotus.colors.hairline
    val faint = Lotus.colors.inkFaint
    val style = remember(faint) { TextStyle(fontSize = 12.sp, color = faint) }
    Box(
        modifier.drawBehind {
            val hour = HOUR.toPx()
            val left = RULER.toPx()
            val thin = 0.5.dp.toPx()
            val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
            for (h in 0 until 24) {
                val y = h * hour
                drawLine(rule, Offset(left, y), Offset(size.width, y), thin)
                drawLine(rule, Offset(left, y + hour / 2), Offset(size.width, y + hour / 2), thin, pathEffect = dash)
                if (h > 0) {
                    val text = measurer.measure(h.toString(), style)
                    drawText(text, topLeft = Offset(left - text.size.width - 6.dp.toPx(), y - text.size.height / 2f))
                }
            }
            val w = (size.width - left) / columns
            for (c in 0 until columns) drawLine(rule, Offset(left + c * w, 0f), Offset(left + c * w, size.height), thin)
        },
    )
}

/** One day's hours: its blocks at their times and for as long as they last, side by side where they overlap. A tap on an empty place adds there. */
@Composable
private fun DayColumn(
    day: LocalDate,
    look: CellLook,
    large: Boolean,
    /** The minute a tap here is adding at, while its sheet is up. */
    adding: Int?,
    onHour: (LocalDate, Int) -> Unit,
    onItem: (Occurrence) -> Unit,
    onDone: (Occurrence, Boolean) -> Unit,
    modifier: Modifier,
) {
    val summary = look.summaries[day]
    val faint = Lotus.colors.ink.copy(alpha = 0.07f)
    val edge = Lotus.colors.ink.copy(alpha = 0.28f)
    val blocks = remember(summary) { timelineBlocks(summary?.occurrences.orEmpty()) }
    val hourPx = with(LocalDensity.current) { HOUR.toPx() }
    val shortest = with(LocalDensity.current) { MIN_BLOCK.toPx() }
    val addLabel = stringResource(R.string.journal_add_on_day)
    val hour by rememberUpdatedState(onHour)
    Layout(
        content = {
            blocks.forEach { b -> Block(b.o, categoryColor(b.o.item, look.categories), large, onDone, onClick = { onItem(b.o) }) }
        },
        modifier = modifier
            // Where the new one will stand, as long as its sheet is up: a pale block an hour long.
            .drawBehind {
                val at = adding ?: return@drawBehind
                val inset = 1.dp.toPx()
                val top = at / 60f * hourPx + inset
                // An hour long, or to midnight if that comes first, as the item will be.
                val h = hourPx * minOf(BLOCK_MINUTES, 24 * 60 - at) / 60f - inset * 2
                val r = CornerRadius(2.dp.toPx())
                drawRoundRect(faint, Offset(inset, top), Size(size.width - inset * 2, h), r)
                drawRoundRect(edge, Offset(inset, top), Size(size.width - inset * 2, h), r, style = Stroke(1.dp.toPx()))
            }
            .pointerInput(day, hourPx) { detectTapGestures { at -> hour(day, halfHourAt(at.y, hourPx)) } }
            .semantics { onClick(addLabel) { hour(day, 9 * 60); true } },
    ) { measurables, constraints ->
        val placed = measurables.mapIndexed { i, m ->
            val b = blocks[i]
            val w = constraints.maxWidth / b.lanes
            val minutes = endOf(b.o) - b.o.item.time!!
            m.measure(Constraints.fixed(w, (hourPx * minutes / 60f).coerceAtLeast(shortest).roundToInt()))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placed.forEachIndexed { i, p ->
                val b = blocks[i]
                p.place(b.lane * constraints.maxWidth / b.lanes, (b.o.item.time!! / 60f * hourPx).roundToInt())
            }
        }
    }
}

/** The half hour a place in the hours falls in. */
internal fun halfHourAt(y: Float, hourPx: Float): Int =
    ((y / hourPx * 2).toInt() * 30).coerceIn(0, 24 * 60 - 30)

/**
 * An event as a solid block in its colour; one that comes back every day (a 早課) in a wash of it with its edge
 * drawn, so a week of the same practice does not outweigh what happens once; a to-do as its ring and title on
 * a pale one, struck through once done.
 */
@Composable
private fun Block(o: Occurrence, color: Color, large: Boolean, onDone: (Occurrence, Boolean) -> Unit, onClick: () -> Unit) {
    val event = o.item.kind == RecordType.Event
    val routine = o.item.routine
    Row(
        Modifier
            .padding(horizontal = 1.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(2.dp))
            .then(if (routine) Modifier.routineWash(color) else Modifier.background(if (event) color else color.copy(alpha = 0.16f)))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 2.dp),
    ) {
        if (!event && large) {
            TickCircle(o.done, color, o.item.title) { onDone(o, it) }
        } else if (!event) {
            Box(
                Modifier
                    .padding(top = 3.dp, end = 2.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (o.done) color else Color.Transparent)
                    .border(1.4.dp, outline(color), CircleShape),
            )
        }
        val ink = if (event && !routine) onShade(color) else if (o.done) Lotus.colors.inkFaint else Lotus.colors.ink
        Column(if (routine) Modifier.padding(start = 2.dp) else Modifier) {
            Text(
                o.item.title,
                fontSize = if (large) 14.sp else 11.sp,
                lineHeight = if (large) 18.sp else 13.sp,
                fontWeight = if (event && !routine) FontWeight.Bold else FontWeight.Medium,
                color = ink,
                textDecoration = if (o.done) TextDecoration.LineThrough else null,
                overflow = TextOverflow.Clip,
            )
            // In the day, where there is room, its hours under its name; a block too short simply clips them.
            if (large) {
                val start = o.item.time
                if (start != null) {
                    Text(
                        clock(start) + (o.item.endTime?.let { "–" + clock(it) } ?: ""),
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        color = ink.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                    )
                }
            }
        }
    }
}

/** Where the hours stand when they open: a little before now, or the morning if it is earlier than that, with the hour's number whole. */
@Composable
internal fun rememberTimelineScroll(): ScrollState {
    val time = LocalAppContainer.current.time
    return rememberScrollState(hoursOpenAt(time.now().hour, LocalDensity.current))
}

/** The scroll, in px, that has the hours stand with [minute] (after midnight) in sight, its hour's number whole. */
internal fun hoursBefore(minute: Int, density: Density): Int =
    with(density) { (HOUR * (minute / 60) - 12.dp).roundToPx().coerceAtLeast(0) }

/** The scroll, in px, that has the hours stand a little before [hour]. */
internal fun hoursOpenAt(hour: Int, density: Density): Int =
    with(density) { (HOUR * (hour - 2).coerceAtLeast(7) - 12.dp).roundToPx() }
