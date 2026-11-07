package org.foyue.lotus.feature.journal

import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.animateColorAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.feature.nianfo.label
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.ui.theme.outline
import org.foyue.lotus.ui.theme.onShade
import org.foyue.lotus.ui.components.StickerArt
import org.foyue.lotus.data.Sticker
import org.foyue.lotus.assistant.Preview
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.foyue.lotus.R
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.data.Category
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.feature.chat.label
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.CategoryColor
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.Dp
import org.foyue.lotus.ui.components.LotusMood
import org.foyue.lotus.ui.components.LotusAvatar
import androidx.compose.ui.semantics.clearAndSetSemantics

/** The colour [record] is shown in: its category's, or the uncategorized grey. */
fun categoryColor(record: Record, categories: Map<String, Category>): Color =
    CategoryColor.of(categories[record.category]?.color).color

/**
 * Everything on one day as a flat list: schedule, stickers, recitation, reading, reflection,
 * chats and the diary, shown in the month's day drawer. A day shows only what it holds; an
 * empty one says so in one quiet line. Nothing here adds: the drawer's ＋ is the one way to add
 * (a diary too). A 功過格 shows only on a day one was written; no day asks for one (the ten
 * wholesome deeds are 蓮寶's own rules, not a test the user is set).
 */
fun LazyListScope.dayEntries(
    day: LocalDate,
    d: DayDetail,
    isToday: Boolean,
    categories: Map<String, Category>,
    onDone: (Occurrence, Boolean) -> Unit,
    onOpen: (Route) -> Unit,
    onSelectTab: (Tab) -> Unit,
    tab: Tab = Tab.Journal,
    onRemoveSticker: ((Sticker) -> Unit)? = null,
    /** 「記一筆」 on a sticker: a new record starting from its name. */
    onNote: ((String) -> Unit)? = null,
    /** Earlier to-dos left undone (today only), behind one quiet line that opens them. */
    earlier: List<Occurrence> = emptyList(),
    earlierOpen: Boolean = false,
    onEarlier: () -> Unit = {},
    /** Rows held until they lift, to carry to another day. */
    carry: RowCarry? = null,
) {
    val date = day.toString()
    // The time column is there only when some item has a time (or is an all-day event); otherwise rows start at the edge.
    val timed = d.occurrences.any { it.item.time != null || it.item.kind == RecordType.Event }
    val empty = d.occurrences.isEmpty() && d.stickers.isEmpty() && d.sessions.isEmpty() && d.read.isEmpty() &&
        d.notes.isEmpty() && !d.reflected && d.chats.isEmpty() && d.diaries.isEmpty()
    if (empty) {
        item(key = "empty") {
            // 蓮寶 waits on an empty day, small and still; the line says it, the picture only keeps it company.
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.clearAndSetSemantics {}) { LotusAvatar(LotusMood.Waiting, Modifier.size(64.dp)) }
                Text(
                    stringResource(R.string.journal_no_items),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Lotus.colors.inkFaint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
    d.occurrences.forEach { o ->
        item(key = "o-" + o.item.id) {
            ItemRow(o, categoryColor(o.item, categories), timed, onDone, carry = carry) { onOpen(Route.JournalItem(o.item.id, date)) }
        }
    }

    // Earlier to-dos left undone: one plain line, opened on request; each stays on its own day
    // and is ticked there. No count of days missed, no red.
    if (earlier.isNotEmpty()) {
        item(key = "earlier") {
            val label = stringResource(R.string.journal_earlier, earlier.size)
            Column {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClick = onEarlier)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft, modifier = Modifier.weight(1f))
                    Icon(if (earlierOpen) LotusIcons.ChevronDown else LotusIcons.ChevronRight, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp))
                }
                Hairline(Modifier.padding(start = 16.dp))
            }
        }
        if (earlierOpen) {
            earlier.forEach { o ->
                item(key = "earlier-" + o.item.id + "-" + o.day) {
                    ItemRow(o, categoryColor(o.item, categories), timed = true, onDone, label = "${o.day.monthValue}/${o.day.dayOfMonth}", carry = carry) {
                        onOpen(Route.JournalItem(o.item.id, o.day.toString()))
                    }
                }
            }
        }
    }

    if (d.stickers.isNotEmpty()) {
        item(key = "stickers") {
            StickerRow(d.stickers, timed, onRemoveSticker) { art ->
                onNote?.invoke(art) ?: onOpen(Route.JournalItem(null, date, preset = Preview(Preview.Action.Create, type = RecordType.Event.id, title = art, date = date)))
            }
        }
    }

    if (d.sessions.any { it.count > 0 }) {
        item(key = "nianfo") {
            val number = NumberFormat.getIntegerInstance()
            val counter by LocalAppContainer.current.settings.counter.collectAsStateWithLifecycle(CounterSettings())
            // Each 功課 with its own count and unit (南無阿彌陀佛 1,080 聲 · 大悲咒 7 遍), never one sum across them.
            val counts = d.sessions.groupBy { it.phrase }.map { (p, l) -> p to l.sumOf { it.count } }.filter { it.second > 0 }.sortedByDescending { it.second }
            DayRow(
                timed = timed,
                label = stringResource(R.string.journal_section_nianfo),
                icon = LotusIcons.Mala,
                title = counts.map { (p, n) -> LocalInterfaceScript.current(p) + " " + number.format(n) + " " + stringResource(counter.unitOf(p).label()) }.joinToString(" · "),
                subtitle = if (d.sessions.size > 1) stringResource(R.string.journal_sessions, d.sessions.size) else null,
                onClick = if (isToday) ({ onSelectTab(Tab.Nianfo) }) else null,
            )
        }
    }

    val script = LocalScript
    d.read.forEach { r ->
        item(key = "read-" + r.articleId) {
            val s = script.current
            DayRow(timed, stringResource(R.string.journal_section_reading), LotusIcons.Book, s(r.title), s(r.bookTitle)) {
                onOpen(Route.Reader(r.articleId, tab = tab))
            }
        }
    }
    d.notes.forEach { n ->
        item(key = "note-" + n.id) {
            val s = script.current
            DayRow(timed, stringResource(R.string.notes_title), LotusIcons.FilePencil, if (n.body.isBlank()) stringResource(R.string.journal_mark_line, s(n.refQuote.orEmpty())) else stringResource(R.string.journal_note_line, n.body), s(n.refTitle.orEmpty())) {
                n.refArticle?.let { onOpen(Route.Reader(it, n.refParagraph, tab = tab)) }
            }
        }
    }

    if (d.reflected) {
        item(key = "reflection") {
            // That the day has one, and nothing of what it holds: the journal is opened in front of others.
            DayRow(
                timed = timed,
                label = stringResource(R.string.journal_section_reflection),
                icon = LotusIcons.Reflection,
                title = stringResource(R.string.journal_reflected),
            ) { onOpen(Route.Reflection(date)) }
        }
    }

    d.chats.forEach { t ->
        item(key = "chat-" + t.id) {
            val agent = Agent(t.agent)
            val at = Instant.ofEpochMilli(t.createdAt).atZone(ZoneId.systemDefault()).toLocalTime()
            DayRow(timed, stringResource(R.string.journal_section_chats), LotusIcons.MessageCircle, t.title, agent.label() + " · " + clock(at.hour * 60 + at.minute)) {
                onOpen(Route.Chat(t.id, agent, tab = tab))
            }
        }
    }

    if (d.diaries.isNotEmpty()) {
        item(key = "diary-label") {
            Text(
                stringResource(R.string.journal_section_diary),
                style = MaterialTheme.typography.labelLarge,
                color = Lotus.colors.inkFaint,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
            )
        }
    }
    d.diaries.forEach { r ->
        item(key = "diary-" + r.id) {
            Text(
                listOf(r.title, r.body).filter { it.isNotBlank() }.joinToString("\n"),
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = ReadingFont),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(Route.Diary(r.id, date)) }
                    .semantics { role = Role.Button }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

/** A to-do (with its tick circle) or an event (with its dot), coloured by category. */
@Composable
fun ItemRow(
    o: Occurrence,
    color: Color,
    timed: Boolean,
    onDone: (Occurrence, Boolean) -> Unit,
    /** What the left column says instead of the time, e.g. an earlier to-do's own date. */
    label: String? = null,
    carry: RowCarry? = null,
    onClick: () -> Unit,
) {
    val todo = o.item.kind == RecordType.Todo
    // Done, the words go grey and a stroke goes through them, following what is stored.
    val struck by animateFloatAsState(if (o.done) 1f else 0f, tween(230, easing = LinearOutSlowInEasing))
    val words by animateColorAsState(if (o.done) Lotus.colors.inkFaint else Lotus.colors.ink, tween(200))
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var here by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Column(
        Modifier
            .onGloballyPositioned { here = it }
            .graphicsLayer { alpha = if (carry?.lifted == o.item.id) 0.28f else 1f },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = DAY_ROW)
                .clickable(onClick = onClick)
                .then(if (carry != null) Modifier.liftWhenHeld(o.item.id, { here }, { carry.onLift(o, color, it) }, carry.onMove, carry.onDrop, carry.onCancel) else Modifier)
                .padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (timed) {
                Text(
                    label ?: o.item.time?.let(::clock) ?: if (todo) "" else stringResource(R.string.journal_all_day),
                    style = MaterialTheme.typography.labelMedium,
                    color = Lotus.colors.inkFaint,
                    modifier = Modifier.width(labelWidth()),
                )
            }
            if (todo) {
                TickCircle(o.done, color, onToggle = { onDone(o, it) })
            } else {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(color).border(1.dp, outline(color), CircleShape))
                }
            }
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(
                    o.item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = words,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { layout = it },
                    modifier = Modifier.drawWithContent {
                        drawContent()
                        inkStrike(layout, struck, words, 1.5.dp.toPx())
                    },
                )
                if (o.item.body.isNotBlank()) {
                    Text(o.item.body, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (o.item.repeat != Repeat.None) {
                Icon(LotusIcons.Repeat, stringResource(R.string.item_repeat), tint = Lotus.colors.inkFaint, modifier = Modifier.padding(start = 4.dp).size(16.dp))
            }
            if (o.item.remindBefore != null && o.item.time != null) {
                Icon(LotusIcons.Bell, stringResource(R.string.item_remind), tint = Lotus.colors.inkFaint, modifier = Modifier.padding(start = 4.dp).size(16.dp))
            }
        }
        Hairline(Modifier.padding(start = 16.dp))
    }
}

/**
 * A to-do's done circle: outlined in its category colour, and ink fills it with a tick when it is done,
 * spreading a little past its edge. It follows what is stored. 48dp to tap.
 */
@Composable
fun TickCircle(done: Boolean, color: Color, onToggle: (Boolean) -> Unit) {
    val state = stringResource(if (done) R.string.journal_done else R.string.journal_not_done)
    val haptic = LocalHapticFeedback.current
    val ink = LocalJournalInk.current
    val filled by animateFloatAsState(if (done) 1f else 0f, tween(190, easing = LinearOutSlowInEasing))
    val tint = onShade(color)
    val reach = with(LocalDensity.current) { 20.dp.toPx() }
    var center by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .size(48.dp)
            .toggleable(value = done, interactionSource = null, indication = null, role = Role.Checkbox) { on ->
                haptic.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                if (on) ink?.halo(center, color, reach, 420f, 0.26f)
                onToggle(on)
            }
            .semantics { stateDescription = state },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .onGloballyPositioned { center = it.boundsInRoot().center }
                .clip(CircleShape)
                .drawBehind { drawCircle(color, radius = size.minDimension / 2f * filled) }
                .border(1.8.dp, outline(color), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (filled > 0.5f) {
                Icon(LotusIcons.Check, null, tint = tint, modifier = Modifier.size(15.dp).graphicsLayer { alpha = ((filled - 0.5f) * 2f).coerceIn(0f, 1f) })
            }
        }
    }
}

/** A row of the day being carried, and where the finger is, in root coordinates. */
data class RowCarried(val o: Occurrence, val color: Color, val finger: Offset)

/** What a day's rows need to be lifted and carried to another day. */
class RowCarry(
    val lifted: String?,
    val onLift: (Occurrence, Color, Offset) -> Unit,
    val onMove: (Offset) -> Unit,
    val onDrop: () -> Unit,
    val onCancel: () -> Unit,
)

/**
 * A press held still lifts the row; it then follows the finger until let go. It takes nothing from a tap
 * (let go early, the row's own click answers) or a scroll (which takes the finger first, and this lets
 * it). Once lifted it takes every move, so nothing beneath scrolls and the click never comes. The finger
 * is read against the row's place on screen each time, since the row itself goes down with its panel.
 */
private fun Modifier.liftWhenHeld(
    key: Any,
    place: () -> LayoutCoordinates?,
    onLift: (Offset) -> Unit,
    onMove: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
): Modifier = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var early = false
        withTimeoutOrNull(ROW_LIFT_MS) {
            waitForUpOrCancellation()
            early = true
        }
        if (early) return@awaitEachGesture
        val first = place()?.takeIf { it.isAttached } ?: return@awaitEachGesture
        onLift(first.localToRoot(down.position))
        var finished = false
        try {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                change.consume()
                val row = place()?.takeIf { it.isAttached } ?: break
                // The pointer's position is relative to this row's padded box, the same as down's.
                onMove(row.localToRoot(change.position))
                if (!change.pressed) {
                    finished = true
                    onDrop()
                    break
                }
            }
        } finally {
            if (!finished) onCancel()
        }
    }
}

/** How long a row is held before it lifts, the same as a sticker. */
private const val ROW_LIFT_MS = 300L

/**
 * One flat row of the day list: an icon (its [label] for TalkBack and a long press) and a line or two.
 * The whole row opens what it names, so it needs no chevron. With [timed] it keeps the time column's
 * room, so its icon lines up with the to-dos' circles.
 */
@Composable
private fun DayRow(
    timed: Boolean,
    label: String,
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    strong: Boolean = true,
    onClick: (() -> Unit)?,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = DAY_ROW)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (timed) Spacer(Modifier.width(labelWidth()))
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(icon, label, tint = Lotus.colors.inkSoft, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (strong) FontWeight.Medium else FontWeight.Normal,
                    color = if (strong) Lotus.colors.ink else Lotus.colors.inkSoft,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Hairline(Modifier.padding(start = 16.dp))
    }
}

/** The day's stickers; tapping one offers to remove it or to make a record of it. */
@Composable
private fun StickerRow(stickers: List<Sticker>, timed: Boolean, onRemove: ((Sticker) -> Unit)?, onNote: (String) -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = DAY_ROW).padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (timed) Spacer(Modifier.width(labelWidth()))
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                stickers.forEach { st ->
                    val art = StickerArt.of(st.key) ?: return@forEach
                    var menu by remember { mutableStateOf(false) }
                    val label = stringResource(art.label)
                    Box {
                        Image(
                            painterResource(art.image),
                            contentDescription = label,
                            modifier = Modifier.size(48.dp).clip(CircleShape).clickable { menu = true }.padding(8.dp),
                        )
                        // The same little bubble as on the month.
                        if (menu) {
                            val half = with(LocalDensity.current) { 24.dp.toPx() }
                            StickerMenu(
                                anchor = Offset(half, half),
                                onNote = { menu = false; onNote(label) },
                                onRemove = onRemove?.let { remove -> { menu = false; remove(st) } },
                                onDismiss = { menu = false },
                            )
                        }
                    }
                }
            }
        }
        Hairline(Modifier.padding(start = 16.dp))
    }
}

/** A row in the day's panel, as tall as Lifebear's (72dp): one thing to a line, with room around it. */
private val DAY_ROW = 72.dp

/** The left column of a day's rows (a time, or 念佛 / 功過格 / 貼紙), as wide as the font needs. */
@Composable
private fun labelWidth(): Dp = 44.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
