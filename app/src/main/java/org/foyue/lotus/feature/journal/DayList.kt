package org.foyue.lotus.feature.journal

import androidx.compose.ui.layout.LayoutCoordinates
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.feature.nianfo.label
import org.foyue.lotus.feature.nianfo.unitLabel
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.ui.theme.outline
import org.foyue.lotus.ui.theme.onShade
import org.foyue.lotus.ui.components.StickerArt
import org.foyue.lotus.data.Sticker
import org.foyue.lotus.assistant.Preview
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.semantics.contentDescription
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
import org.foyue.lotus.core.lastDay
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.feature.chat.label
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.CategoryColor
import org.foyue.lotus.ui.theme.LocalDarkTheme
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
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
 * Everything on one day as a flat list: schedule, stickers, recitation, reading, reflection
 * and the diary (not conversations), shown in the month's day drawer. A day shows only what it holds; an
 * empty one says so in one quiet line. Nothing here adds: the bar's ＋ (the drawer's own only while it covers the bar) is the one way to add
 * (a diary too). A 功過格 shows only on a day one was written; no day asks for one (the ten
 * wholesome deeds are 蓮寶's own rules, not a test the user is set).
 */
fun LazyListScope.dayEntries(
    day: LocalDate,
    d: DayDetail,
    categories: Map<String, Category>,
    onDone: (Occurrence, Boolean) -> Unit,
    onOpen: (Route) -> Unit,
    tab: Tab = Tab.Journal,
    onRemoveSticker: ((Sticker) -> Unit)? = null,
    /** 「記一筆」 on a sticker: a new record starting from its name. */
    onNote: ((String) -> Unit)? = null,
) {
    val date = day.toString()
    // The time column is there only when some item has a time (or is an all-day event); otherwise rows start at the edge.
    val timed = d.occurrences.any { it.item.time != null || it.item.kind == RecordType.Event }
    val empty = d.occurrences.isEmpty() && d.stickers.isEmpty() && d.sessions.isEmpty() && d.read.isEmpty() &&
        d.notes.isEmpty() && !d.reflected && d.diaries.isEmpty()
    if (empty) {
        item(key = "empty") {
            // As Lifebear's: one grey line on an empty day, and nothing more.
            Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(
                    stringResource(R.string.journal_no_items),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Lotus.colors.inkFaint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
    }
    d.occurrences.forEach { o ->
        item(key = "o-" + o.item.id) {
            ItemRow(o, categoryColor(o.item, categories), timed, onDone) { onOpen(Route.JournalItem(o.item.id, date)) }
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
            val counts = d.sessions.groupBy { it.practice }.map { (p, l) -> p to l.sumOf { it.count } }.filter { it.second > 0 }.sortedByDescending { it.second }
            DayRow(
                timed = timed,
                label = stringResource(R.string.journal_section_nianfo),
                icon = LotusIcons.Mala,
                title = counts.map { (p, n) -> LocalInterfaceScript.current(counter.nameOf(p)) + " " + number.format(n) + " " + counter.unitLabel(p) }.joinToString(" · "),
                subtitle = if (d.sessions.size > 1) stringResource(R.string.journal_sessions, d.sessions.size) else null,
                // Every day's count opens 功課記錄 on its own month, where the day's counting is kept:
                // before, only today's row answered a tap (it went to the 功課 tab), so on any other day
                // the number simply would not open.
                onClick = { onOpen(Route.PracticeRecords(YearMonth.from(day).toString())) },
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
                // A note on a passage opens at its passage, where its words are written and changed; one of
                // the user's own, tied to no passage, opens on its own page, as it does from 搜尋. Tapped it
                // did nothing at all, so what was written could neither be read whole nor put right.
                n.refArticle?.let { onOpen(Route.Reader(it, n.refParagraph, tab = tab)) }
                    ?: onOpen(Route.Diary(n.id, date, note = true, tab = tab))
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

    // Conversations are not the day's: they live in 蓮寶's pages and the side panel, and the journal keeps to what the user put down.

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
            // When it was first written, small and grey over its words, so two pages of one day are told apart.
            val written = remember(r.createdAt) { Instant.ofEpochMilli(r.createdAt).atZone(ZoneId.systemDefault()).toLocalTime().let { clock(it.hour * 60 + it.minute) } }
            // Its first photo, if it has any, beside its words, as Lifebear's diary list shows one.
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(Route.Diary(r.id, date)) }
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(written, style = MaterialTheme.typography.labelSmall, color = Lotus.colors.inkFaint)
                    val words = listOf(r.title, r.body).filter { it.isNotBlank() }.joinToString("\n")
                    if (words.isNotEmpty()) Text(
                        words,
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = ReadingFont),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FirstPhoto(r.id, 56.dp, Modifier.padding(start = 12.dp, top = 4.dp))
            }
        }
    }
}

/** A to-do (with its tick circle) or an event (with its dot), coloured by category. A tap opens it, where it can be changed or deleted. */
@Composable
fun ItemRow(
    o: Occurrence,
    color: Color,
    timed: Boolean,
    onDone: (Occurrence, Boolean) -> Unit,
    /** What the left column says instead of the time, e.g. an earlier to-do's own date. */
    label: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val todo = o.item.kind == RecordType.Todo
    Column(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = DAY_ROW)
                .clickable(onClick = onClick)
                .padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (timed) {
                Column(Modifier.width(labelWidth())) {
                    Text(
                        label ?: o.item.time?.let(::clock) ?: if (todo) "" else stringResource(R.string.journal_all_day),
                        style = MaterialTheme.typography.labelMedium,
                        color = Lotus.colors.inkFaint,
                    )
                    if (label == null) o.item.endTime?.let { Text(clock(it), style = MaterialTheme.typography.labelSmall, color = Lotus.colors.inkFaint) }
                }
            }
            if (todo) {
                TickCircle(o.done, color, o.item.title, onToggle = { onDone(o, it) })
            } else {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(color).border(1.dp, outline(color), CircleShape))
                }
            }
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                // Done, the words go grey and a stroke goes through them.
                Text(
                    o.item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (o.done) Lotus.colors.inkFaint else Lotus.colors.ink,
                    textDecoration = if (o.done) TextDecoration.LineThrough else null,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                o.item.lastDay?.let { Text(stringResource(R.string.item_until, shortDate(it)), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint) }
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

/** Where something was last placed, read only when asked, so that nothing is written as the page moves. */
internal class PlaceHolder {
    var at: LayoutCoordinates? = null
}

/**
 * A to-do's done circle: outlined in its category colour, filled with a tick when it is done. 48dp to tap.
 * TalkBack says [name], the to-do's own words, so that the tick is not a nameless checkbox.
 */
@Composable
fun TickCircle(done: Boolean, color: Color, name: String, onToggle: (Boolean) -> Unit) {
    val state = stringResource(if (done) R.string.journal_done else R.string.journal_not_done)
    val haptic = LocalHapticFeedback.current
    Box(
        Modifier
            .size(48.dp)
            .toggleable(value = done, interactionSource = null, indication = null, role = Role.Checkbox) { on ->
                haptic.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onToggle(on)
            }
            .semantics {
                stateDescription = state
                contentDescription = name
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (done) color else Color.Transparent)
                .border(1.8.dp, outline(color), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(LotusIcons.Check, null, tint = onShade(color), modifier = Modifier.size(15.dp))
        }
    }
}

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

/** The day's sheet: a shadow does not show on a dark ground, a lighter surface does. */
@Composable
internal fun daySheetColor(): Color =
    if (LocalDarkTheme.current) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.background

/** A row in the day's panel, as tall as Lifebear's (72dp): one thing to a line, with room around it. */
private val DAY_ROW = 72.dp

/** The left column of a day's rows (a time, or 念佛 / 功過格 / 貼紙), as wide as the font needs. */
@Composable
private fun labelWidth(): Dp = 44.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
