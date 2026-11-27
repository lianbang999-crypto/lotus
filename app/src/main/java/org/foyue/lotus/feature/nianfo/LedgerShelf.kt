package org.foyue.lotus.feature.nianfo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import org.foyue.lotus.R
import org.foyue.lotus.data.Record
import org.foyue.lotus.feature.journal.shortDate
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

/*
 * Looking back, with no number anywhere: a month gone by is a sealed jar, a year is the jars on a wooden shelf, each
 * as full as its beans make it, and a month's words are a scroll to read by its days. Nothing is totalled, scored,
 * compared or counted in a row, and a month with no beans is simply not on the shelf, with no gap kept for it.
 */

/**
 * A month gone by, sealed as a jar of the year's making is: a paper cap over its mouth tied with a red cord, a slip
 * down its shoulder and a seal's red square on the slip. In the jar's own units.
 */
internal fun DrawScope.paintSeal(t: Tones) {
    val paper = paperOf(t)
    val skirt = listOf(Offset(-18.5f, -53.5f), Offset(-17.2f, -46.5f), Offset(-6f, -45.6f), Offset(6f, -46f), Offset(17.4f, -46.4f), Offset(18.5f, -53.5f))
    wash(skirt, paper)
    brush(listOf(skirt[0], skirt[1]), 1f, t.line, alpha = 0.7f, taper = 10f)
    brush(listOf(skirt[5], skirt[4]), 1f, t.line, alpha = 0.7f, taper = 10f)
    val cap = oval(0f, -53.5f, 18.5f, 5.6f, n = 36, wob = 0.4f, p = 3f)
    wash(cap, paper)
    brush(cap, 1.2f, t.line, closed = true, alpha = 0.8f, breath = 4f)
    brush(oval(0f, -48f, 17.6f, 3.4f, 0.15f, 3.0f, 20, 0.2f, 1f), 1.5f, t.clay(0xFFB0503C), taper = 10f)
    val slip = listOf(Offset(-4.4f, -48.5f), Offset(4.2f, -48.8f), Offset(4.8f, -24f), Offset(-3.9f, -24.6f))
    wash(slip, paper)
    brush(slip, 0.9f, t.line, closed = true, alpha = 0.65f, breath = 4f)
    brush(listOf(Offset(0.1f, -45f), Offset(0.3f, -38f)), 1f, t.line, alpha = 0.55f, taper = 6f)
    val stamp = listOf(Offset(-2.9f, -34.5f), Offset(3.1f, -34.8f), Offset(3.2f, -28.6f), Offset(-2.8f, -28.5f))
    wash(stamp, t.clay(0xFFB0503C), 0.85f)
    brush(listOf(Offset(-1.2f, -32.6f), Offset(1.3f, -32.7f)), 0.7f, paper, alpha = 0.8f, taper = 6f)
    brush(listOf(Offset(-1.1f, -30.6f), Offset(1.2f, -30.5f)), 0.7f, paper, alpha = 0.8f, taper = 6f)
}

/** 甕架: two jars standing on a plank. */
internal val JarShelfPicture: StagePicture = { t, _ ->
    for (x in listOf(-5.8f, 5.8f)) translate(x, -2.5f) {
        scale(0.12f, 0.12f, Offset.Zero) {
            paintJarBack(t)
            paintJarFront(t)
        }
    }
    brush(listOf(Offset(-12f, 4.5f), Offset(12f, 4.2f)), 2.6f, t.clay(0xFFB98D58), taper = 30f)
    brush(listOf(Offset(-12f, 5.9f), Offset(12f, 5.6f)), 0.8f, t.line, alpha = 0.7f, taper = 30f)
    for (x in listOf(-9.5f, 9.5f)) brush(listOf(Offset(x, 6f), Offset(x + 0.3f, 10.5f)), 1.3f, t.line, alpha = 0.7f, taper = 6f)
}

/** One jar as the shelf shows it: its beans, one place to a bean while they fit, as in the jar on the page. */
private fun DrawScope.paintShelfJar(t: Tones, beans: List<JarBean>, sealed: Boolean) {
    paintJarBack(t)
    val white = Color(0xFFF6EEDD)
    val black = Color(0xFF3D342D)
    val ring = if (t.dark) Color(0xFF8C7D6E) else Color(0xFF8A7458)
    for (slot in JarShape.slots(beans).asReversed()) {
        val shape = oval(slot.x, slot.y, JarShape.BEAN * 1.08f, JarShape.BEAN * 0.82f, n = 12)
        wash(shape, if (slot.bean.white) white else black)
        brush(shape, 0.7f, if (slot.bean.white) ring else t.blackRing, closed = true, alpha = 0.7f)
    }
    paintJarFront(t)
    if (sealed) paintSeal(t)
}

/** The plank the jars stand on, with its two brackets under it. */
private fun DrawScope.paintPlank(t: Tones) {
    val w = size.width
    val y = 1f * density
    val board = listOf(Offset(0f, y), Offset(w, y - 1f), Offset(w, y + 9f * density), Offset(0f, y + 9.5f * density))
    wash(board.map { it + Offset(0f, 3f * density) }, t.shadow, 0.10f)
    wash(board, t.clay(0xFFC9A577))
    brush(listOf(board[0], board[1]), 1.3f * density, t.line, alpha = 0.75f, taper = 40f)
    brush(listOf(board[3], board[2]), 1.1f * density, t.line, alpha = 0.6f, taper = 40f)
    for (k in 0..2) {
        val gy = y + (2.6f + k * 2.4f) * density
        brush(listOf(Offset(w * (0.08f + k * 0.21f), gy), Offset(w * (0.42f + k * 0.17f), gy + 0.4f)), 0.5f * density, t.line, alpha = 0.3f, taper = 8f)
    }
    for (x in listOf(w * 0.035f, w * 0.965f)) {
        val top = y + 9.5f * density
        brush(listOf(Offset(x, top), Offset(x, top + 12f * density)), 2f * density, t.clay(0xFFB98D58), taper = 30f)
        brush(listOf(Offset(x - 1.2f * density, top), Offset(x - 1.2f * density, top + 12f * density)), 0.6f * density, t.line, alpha = 0.6f, taper = 30f)
    }
}

/**
 * 甕架: a year's jars on wooden planks, three to a plank, only the months that hold beans; a tap on a jar opens its
 * month's scroll. Another year is a finger drawn across, or the arrows beside the year.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JarShelf(
    year: Int,
    years: List<Int>,
    jars: Map<YearMonth, List<JarBean>>,
    current: YearMonth,
    onYear: (Int) -> Unit,
    onMonth: (YearMonth) -> Unit,
) {
    val tones = stageTones()
    val at = years.indexOf(year)
    val months = jars.keys.filter { it.year == year }.sorted()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp)
            .pointerInput(year, years) {
                var drawn = 0f
                detectHorizontalDragGestures(
                    onDragStart = { drawn = 0f },
                    onDragEnd = {
                        if (abs(drawn) > 64.dp.toPx()) years.getOrNull(at + if (drawn < 0) 1 else -1)?.let(onYear)
                    },
                ) { _, d -> drawn += d }
            },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            years.getOrNull(at - 1)?.let { y -> MarkButton(stringResource(R.string.ledger_prev_year), { onYear(y) }, Leftward) }
                ?: Spacer(Modifier.size(48.dp))
            Text(
                stringResource(R.string.ledger_year, year),
                style = MaterialTheme.typography.titleMedium,
                fontFamily = ReadingFont,
                color = Lotus.colors.ink,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            years.getOrNull(at + 1)?.let { y -> MarkButton(stringResource(R.string.ledger_next_year), { onYear(y) }, Rightward) }
                ?: Spacer(Modifier.size(48.dp))
        }
        Spacer(Modifier.height(12.dp))
        if (months.isEmpty()) {
            Text(
                stringResource(R.string.ledger_shelf_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = Lotus.colors.inkFaint,
                modifier = Modifier.padding(vertical = 24.dp, horizontal = 4.dp),
            )
            return@Column
        }
        months.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { m ->
                    val label = stringResource(R.string.ledger_month, m.year, m.monthValue)
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button, onClickLabel = label) { onMonth(m) }
                            .semantics { contentDescription = label },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Canvas(Modifier.fillMaxWidth().height(104.dp)) {
                            val k = size.height / 118f
                            translate(size.width / 2f, size.height - 54f * k - 2f * density) {
                                scale(k, k, Offset.Zero) { paintShelfJar(tones, jars.getValue(m), sealed = m < current) }
                            }
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Canvas(Modifier.fillMaxWidth().height(24.dp)) { paintPlank(tones) }
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                row.forEach { m ->
                    Text(
                        stringArrayResource(R.array.month_names)[m.monthValue - 1],
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = ReadingFont,
                        color = Lotus.colors.inkSoft,
                        modifier = Modifier.weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** The scroll's wooden roller at its head, its two knobs past the paper's edges. */
@Composable
private fun Roller() {
    val tones = stageTones()
    Canvas(Modifier.fillMaxWidth().height(18.dp)) {
        val y = size.height / 2f
        val w = size.width
        brush(listOf(Offset(w * 0.07f, y), Offset(w * 0.93f, y - 0.5f)), 7f * density, tones.clay(0xFF8E6A45), taper = 60f)
        brush(listOf(Offset(w * 0.08f, y - 1.6f * density), Offset(w * 0.92f, y - 2f * density)), 1.2f * density, tones.clay(0xFFC9A577), alpha = 0.8f, taper = 40f)
        for (x in listOf(w * 0.06f, w * 0.94f)) {
            val knob = oval(x, y, 5f * density, 6f * density, n = 20, wob = 0.3f * density, p = x)
            wash(knob, tones.clay(0xFF6F4F33))
            brush(knob, 1f * density, tones.line, closed = true, alpha = 0.8f, breath = 4f)
        }
        brush(listOf(Offset(w * 0.5f - 4f * density, y + 3f * density), Offset(w * 0.5f + 4f * density, y + 3f * density)), 1.2f * density, tones.clay(0xFFB0503C), alpha = 0.8f, taper = 6f)
    }
}

/**
 * A month's beans poured out of its jar onto the paper, white to the left and black to the right, each heap as large
 * as its beans make it: the month's contrast at a glance, with no figure. Past [HEAP_MOST] the two keep their true
 * proportion. In the heap's own units, its foot at 0.
 */
private fun DrawScope.paintHeap(t: Tones, white: Boolean, n: Int, x: Float) {
    if (n <= 0) return
    val ring = if (white) (if (t.dark) Color(0xFF8C7D6E) else t.line) else t.blackRing
    val body = if (white) Color(0xFFF6EEDD) else Color(0xFF3D342D)
    val shade = if (white) Color(0xFFDCCCAD) else Color(0xFF2C2520)
    // The widest row that the beans need, then each row one fewer, as beans poured from a jar lie.
    var base = 1
    while (base * (base + 1) / 2 < n) base++
    wash(oval(x, 2f, base * 4.6f + 6f, 4.2f, n = 30, wob = 0.4f, p = x), t.shadow, 0.10f)
    var left = n
    var row = 0
    while (left > 0) {
        val count = minOf(left, base - row)
        for (i in 0 until count) {
            val bx = x + (i - (count - 1) / 2f) * 8.4f + mix(row * 31 + i) * 1.6f - 0.8f
            val by = -3.6f - row * 5.6f + mix(row * 17 + i + 3) * 1.2f
            val shape = oval(bx, by, 4.6f, 3.4f, n = 14, wob = 0.15f, p = bx)
            wash(shape, body)
            inside(shape) { wash(oval(bx + 0.6f, by + 2f, 4.4f, 2f, n = 12), shade, 0.6f) }
            brush(shape, 0.7f, ring, closed = true, alpha = 0.75f)
        }
        left -= count
        row++
    }
}

private const val HEAP_MOST = 66

/** How large the poured beans are drawn, in dp to a unit of the heap. */
private const val HEAP_SCALE = 1.7f

/** How many of each colour the heaps show: all while they fit, else in their true proportion. */
internal fun heapShares(white: Int, black: Int): Pair<Int, Int> {
    val n = white + black
    if (n <= HEAP_MOST) return white to black
    val w = Math.round(HEAP_MOST.toFloat() * white / n).coerceIn(if (white > 0) 1 else 0, HEAP_MOST - if (black > 0) 1 else 0)
    return w to HEAP_MOST - w
}

/**
 * 月卷, what a tap on the jar asks for: the month's beans, poured out by colour at its head, then the days that hold
 * beans from the first, each with its beans in the order they were put down (only their colours, no number) and the
 * lines written for them; a tap on a day opens it. Another month is the arrows or a finger across the head, and the
 * year's shelf is at its corner.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MonthScroll(
    month: YearMonth,
    beans: List<Record>,
    months: List<YearMonth>,
    onMonth: (YearMonth) -> Unit,
    onDay: (LocalDate) -> Unit,
    onShelf: () -> Unit,
) {
    val tones = stageTones()
    val byDay = beans.groupBy { it.date }.toSortedMap()
    val at = months.indexOf(month)
    Column(Modifier.fillMaxWidth()) {
        Roller()
        Column(
            Modifier.fillMaxWidth().pointerInput(month, months) {
                var drawn = 0f
                detectHorizontalDragGestures(
                    onDragStart = { drawn = 0f },
                    onDragEnd = {
                        if (abs(drawn) > 64.dp.toPx()) months.getOrNull(at + if (drawn < 0) 1 else -1)?.let(onMonth)
                    },
                ) { _, d -> drawn += d }
            },
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                months.getOrNull(at - 1)?.let { m -> MarkButton(stringResource(R.string.ledger_prev_month), { onMonth(m) }, Leftward) }
                    ?: Spacer(Modifier.size(48.dp))
                Text(
                    stringResource(R.string.ledger_month, month.year, month.monthValue),
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = ReadingFont,
                    color = Lotus.colors.ink,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                months.getOrNull(at + 1)?.let { m -> MarkButton(stringResource(R.string.ledger_next_month), { onMonth(m) }, Rightward) }
                    ?: Spacer(Modifier.size(48.dp))
                MarkButton(stringResource(R.string.ledger_shelf), onShelf, JarShelfPicture)
            }
            if (byDay.isNotEmpty()) {
                val (white, black) = remember(beans) { heapShares(beans.count { it.white }, beans.count { !it.white }) }
                val said = stringResource(R.string.ledger_heaps)
                // As tall as the taller heap, so that a few beans lie low and many stand high.
                var rows = 1
                while (rows * (rows + 1) / 2 < maxOf(white, black)) rows++
                Canvas(
                    Modifier.fillMaxWidth().height((rows * 5.6f * HEAP_SCALE + 26f).dp).padding(horizontal = 24.dp).semantics { contentDescription = said },
                ) {
                    val k = density * HEAP_SCALE
                    translate(0f, size.height - 8f * density) {
                        scale(k, k, Offset.Zero) {
                            val w = size.width / k
                            paintHeap(tones, true, white, w * 0.27f)
                            paintHeap(tones, false, black, w * 0.73f)
                        }
                    }
                }
            }
        }
        if (byDay.isEmpty()) {
            Text(
                stringResource(R.string.ledger_scroll_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = Lotus.colors.inkFaint,
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 24.dp),
            )
            return@Column
        }
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            items(byDay.entries.toList(), key = { it.key }) { (date, list) ->
                val day = LocalDate.parse(date)
                val ordered = list.sortedBy { it.createdAt }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button) { onDay(day) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(shortDate(day), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft, modifier = Modifier.width(72.dp))
                        // The day's beans as they were put down: colour only, never a figure.
                        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            ordered.forEach { Bean(it.white, 12.dp) }
                        }
                    }
                    ordered.filter { it.title.isNotBlank() }.forEach { bean ->
                        Row(Modifier.padding(start = 72.dp, top = 6.dp), verticalAlignment = Alignment.Top) {
                            Bean(bean.white, 12.dp, Modifier.padding(top = 5.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(bean.title, style = MaterialTheme.typography.bodyLarge, fontFamily = ReadingFont, color = Lotus.colors.ink)
                        }
                    }
                }
            }
        }
    }
}

/** 月卷: a scroll half unrolled, its roller's knobs at the head. */
internal val ScrollPicture: StagePicture = { t, _ ->
    val sheet = listOf(Offset(-7.5f, -8f), Offset(7.5f, -8f), Offset(7.8f, 9f), Offset(-7.2f, 9.4f))
    wash(sheet, paperOf(t))
    brush(sheet, 1f, t.line, closed = true, alpha = 0.8f, breath = 4f)
    for (y in listOf(-3f, 0.5f, 4f)) brush(listOf(Offset(-4f, y), Offset(4f - (y + 3f) * 0.4f, y + 0.2f)), 0.9f, t.line, alpha = 0.55f, taper = 6f)
    brush(listOf(Offset(-10f, -8.5f), Offset(10f, -8.7f)), 2.6f, t.clay(0xFF8E6A45), taper = 40f)
    for (x in listOf(-10.5f, 10.5f)) wash(oval(x, -8.6f, 1.6f, 2f, n = 12), t.clay(0xFF6F4F33))
    brush(listOf(Offset(-1.5f, 9.6f), Offset(1.5f, 9.6f)), 1.1f, t.clay(0xFFB0503C), alpha = 0.8f, taper = 6f)
}
