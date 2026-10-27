package org.foyue.lotus.feature.journal

import org.foyue.lotus.ui.theme.outline
import org.foyue.lotus.ui.theme.onShade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.data.Category
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.theme.Lotus
import java.time.DayOfWeek
import java.time.LocalDate

private val HOUR = 52.dp
private val GUTTER = 40.dp

/**
 * A week as columns over an hour scale. Items without a time sit in the 全天
 * row; timed ones at their hour, an hour tall, side by side when they overlap.
 * Long-press an empty hour to add something there.
 */
@Composable
fun WeekGrid(
    days: List<LocalDate>,
    today: LocalDate,
    summaries: Map<LocalDate, DaySummary>,
    categories: Map<String, Category>,
    onDay: (LocalDate) -> Unit,
    onItem: (Occurrence) -> Unit,
    onNew: (LocalDate, Int) -> Unit,
    modifier: Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = GUTTER)) {
            days.forEach { d ->
                val isToday = d == today
                Column(
                    Modifier.weight(1f).heightIn(min = 52.dp).clickable { onDay(d) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(weekdayNarrow(d.dayOfWeek), style = MaterialTheme.typography.labelSmall, color = weekendColor(d.dayOfWeek) ?: Lotus.colors.inkFaint)
                    Text(
                        d.dayOfMonth.toString(),
                        fontSize = 15.sp,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                        color = if (isToday) Lotus.colors.paper else weekendColor(d.dayOfWeek) ?: Lotus.colors.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (isToday) Lotus.colors.accent else Color.Transparent)
                            .padding(horizontal = 6.dp),
                    )
                }
            }
        }
        Hairline()
        AllDayRow(days, summaries, categories, onItem)
        Hairline()
        HourGrid(days, today, summaries, categories, onItem, onNew, Modifier.weight(1f))
    }
}

@Composable
private fun weekendColor(day: DayOfWeek): Color? = when (day) {
    DayOfWeek.SUNDAY -> Lotus.colors.sunday
    DayOfWeek.SATURDAY -> Lotus.colors.saturday
    else -> null
}

@Composable
private fun AllDayRow(days: List<LocalDate>, summaries: Map<LocalDate, DaySummary>, categories: Map<String, Category>, onItem: (Occurrence) -> Unit) {
    val untimed = days.map { d -> summaries[d]?.occurrences.orEmpty().filter { it.item.time == null } }
    if (untimed.all { it.isEmpty() }) return
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp)) {
        Text(
            stringResource(R.string.journal_all_day),
            style = MaterialTheme.typography.labelSmall,
            color = Lotus.colors.inkFaint,
            textAlign = TextAlign.End,
            modifier = Modifier.width(GUTTER).padding(end = 6.dp, top = 6.dp),
        )
        untimed.forEach { list ->
            Column(Modifier.weight(1f).padding(horizontal = 1.dp, vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                list.take(3).forEach { o -> GridChip(o, categoryColor(o.item, categories), Modifier.fillMaxWidth().height(18.dp)) { onItem(o) } }
                if (list.size > 3) Text("+${list.size - 3}", fontSize = 11.sp, color = Lotus.colors.inkFaint, modifier = Modifier.padding(start = 2.dp))
            }
        }
    }
}

@Composable
private fun HourGrid(
    days: List<LocalDate>,
    today: LocalDate,
    summaries: Map<LocalDate, DaySummary>,
    categories: Map<String, Category>,
    onItem: (Occurrence) -> Unit,
    onNew: (LocalDate, Int) -> Unit,
    modifier: Modifier,
) {
    val time = LocalAppContainer.current.time
    // The current minute, so today's time line moves.
    val minute by produceState(time.now().let { it.hour * 60 + it.minute }) {
        while (true) {
            delay(60_000)
            value = time.now().let { it.hour * 60 + it.minute }
        }
    }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    // Open at the morning, or an hour before now when today is in view.
    LaunchedEffect(days.first()) {
        val start = if (today in days) (minute / 60 - 1).coerceIn(0, 18) else 6
        scroll.scrollTo(with(density) { (HOUR * start).roundToPx() })
    }
    val rule = Lotus.colors.hairline
    Row(modifier.fillMaxWidth().verticalScroll(scroll)) {
        Column(Modifier.width(GUTTER)) {
            repeat(24) { h ->
                Box(Modifier.height(HOUR).fillMaxWidth()) {
                    if (h > 0) {
                        Text(
                            h.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Lotus.colors.inkFaint,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth().padding(end = 6.dp).offset(y = (-8).dp),
                        )
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).height(HOUR * 24)) {
            val column = maxWidth / days.size
            val hourPx = with(density) { HOUR.toPx() }
            val columnPx = with(density) { column.toPx() }
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val w = 0.5.dp.toPx()
                        for (h in 1 until 24) drawLine(rule, Offset(0f, h * hourPx), Offset(size.width, h * hourPx), w)
                        for (i in 0..days.size) drawLine(rule, Offset(i * columnPx, 0f), Offset(i * columnPx, size.height), w)
                    }
                    .pointerInput(days.first()) {
                        detectTapGestures(onLongPress = { at ->
                            val i = (at.x / columnPx).toInt().coerceIn(0, days.lastIndex)
                            // To the half hour pressed.
                            val m = ((at.y / hourPx) * 2).toInt() * 30
                            onNew(days[i], m.coerceIn(0, 23 * 60 + 30))
                        })
                    },
            )
            val todayIndex = days.indexOf(today)
            if (todayIndex >= 0) {
                Box(
                    Modifier
                        .offset(x = column * todayIndex, y = HOUR * (minute / 60f) - 1.dp)
                        .width(column)
                        .height(2.dp)
                        .background(Lotus.colors.lotus),
                )
            }
            days.forEachIndexed { i, d ->
                val timed = summaries[d]?.occurrences.orEmpty().filter { it.item.time != null }
                lanes(timed).forEach { (o, lane, of) ->
                    val start = o.item.time!!
                    val laneWidth = column / of
                    GridChip(
                        o,
                        categoryColor(o.item, categories),
                        Modifier
                            .offset(x = column * i + laneWidth * lane, y = HOUR * (start / 60f))
                            .width(laneWidth)
                            .height(HOUR)
                            .padding(1.dp),
                        showTime = true,
                    ) { onItem(o) }
                }
            }
        }
    }
}

/** Each item with its lane and how many lanes its cluster of overlapping hours needs. */
private fun lanes(items: List<Occurrence>): List<Triple<Occurrence, Int, Int>> {
    val sorted = items.sortedBy { it.item.time }
    val out = ArrayList<Triple<Occurrence, Int, Int>>()
    var cluster = ArrayList<Pair<Occurrence, Int>>()
    var clusterEnd = -1
    fun close() {
        val n = (cluster.maxOfOrNull { it.second } ?: 0) + 1
        cluster.forEach { (o, lane) -> out += Triple(o, lane, n) }
        cluster = ArrayList()
    }
    for (o in sorted) {
        val start = o.item.time!!
        if (start >= clusterEnd) close()
        // The first lane whose last item has ended.
        val busy = cluster.filter { (other, _) -> other.item.time!! + 60 > start }.map { it.second }.toSet()
        val lane = generateSequence(0) { it + 1 }.first { it !in busy }
        cluster += o to lane
        clusterEnd = maxOf(clusterEnd, start + 60)
    }
    close()
    return out
}

/** An item in the week: an event as a solid block, a to-do as a ring and its title on a faint wash. */
@Composable
private fun GridChip(o: Occurrence, color: Color, modifier: Modifier, showTime: Boolean = false, onClick: () -> Unit) {
    val event = o.item.kind == RecordType.Event
    val describe = listOfNotNull(o.item.time?.let(::clock), o.item.title).joinToString(" ")
    Box(
        modifier
            .clip(RoundedCornerShape(3.dp))
            .background(if (event) color else color.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .semantics { contentDescription = describe }
            .padding(horizontal = 3.dp, vertical = 1.dp),
    ) {
        Column {
            if (showTime && o.item.time != null) {
                Text(clock(o.item.time), fontSize = 10.sp, lineHeight = 12.sp, color = if (event) onShade(color) else Lotus.colors.inkSoft, maxLines = 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!event) {
                    Box(
                        Modifier
                            .padding(end = 2.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (o.done) color else Color.Transparent)
                            .border(1.2.dp, outline(color), CircleShape),
                    )
                }
                Text(
                    o.item.title,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = if (event) FontWeight.Bold else FontWeight.Medium,
                    color = if (event) onShade(color) else if (o.done) Lotus.colors.inkFaint else Lotus.colors.ink,
                    textDecoration = if (o.done) TextDecoration.LineThrough else null,
                    maxLines = if (showTime) 2 else 1,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}
