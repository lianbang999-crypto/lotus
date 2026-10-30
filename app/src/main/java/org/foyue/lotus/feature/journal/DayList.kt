package org.foyue.lotus.feature.journal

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
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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

/** The colour [record] is shown in: its category's, or the uncategorized grey. */
fun categoryColor(record: Record, categories: Map<String, Category>): Color =
    CategoryColor.of(categories[record.category]?.color).color

/**
 * Everything on one day as a flat list: schedule, recitation, reading, reflection,
 * chats and the diary. Shared by the month's day drawer and the day page.
 * As in Lifebear, a day shows what it holds: empty kinds are left out, except the
 * schedule (a quiet line saying there is none) and the diary, which invites a first
 * entry. Only today asks for its reflection; another day shows one if it was written.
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
    onAddSticker: (() -> Unit)? = null,
    onRemoveSticker: ((Sticker) -> Unit)? = null,
    onAdd: (() -> Unit)? = null,
    /** 「記一筆」 on a sticker: a new record starting from its name. */
    onNote: ((String) -> Unit)? = null,
) {
    val date = day.toString()
    if (d.occurrences.isEmpty()) {
        item(key = "no-items") {
            Column {
                // A tap on the empty line adds to this day, as the ＋ above does.
                val add = stringResource(R.string.journal_add_on_day)
                Text(
                    stringResource(R.string.journal_no_items),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Lotus.colors.inkFaint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .then(if (onAdd != null) Modifier.clickable(onClickLabel = add, role = Role.Button, onClick = onAdd) else Modifier)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                )
                Hairline()
            }
        }
    }
    d.occurrences.forEach { o ->
        item(key = "o-" + o.item.id) {
            ItemRow(o, categoryColor(o.item, categories), onDone) { onOpen(Route.JournalItem(o.item.id, date)) }
        }
    }

    if (d.stickers.isNotEmpty()) {
        item(key = "stickers") {
            StickerRow(d.stickers, onAddSticker, onRemoveSticker) { art ->
                onNote?.invoke(art) ?: onOpen(Route.JournalItem(null, date, preset = Preview(Preview.Action.Create, type = RecordType.Event.id, title = art, date = date)))
            }
        }
    }

    val total = d.sessions.sumOf { it.count }
    if (total > 0) {
        item(key = "nianfo") {
            val number = NumberFormat.getIntegerInstance()
            DayRow(
                label = stringResource(R.string.journal_section_nianfo),
                icon = LotusIcons.Mala,
                title = stringResource(R.string.journal_recited_total, number.format(total)),
                subtitle = if (d.sessions.size > 1) stringResource(R.string.journal_sessions, d.sessions.size) else null,
                onClick = if (isToday) ({ onSelectTab(Tab.Nianfo) }) else null,
            )
        }
    }

    val script = LocalScript
    d.read.forEach { r ->
        item(key = "read-" + r.articleId) {
            val s = script.current
            DayRow(stringResource(R.string.journal_section_reading), LotusIcons.Book, s(r.title), s(r.bookTitle)) {
                onOpen(Route.Reader(r.articleId, tab = tab))
            }
        }
    }
    d.notes.forEach { n ->
        item(key = "note-" + n.id) {
            val s = script.current
            DayRow(stringResource(R.string.notes_title), LotusIcons.Book, stringResource(R.string.journal_note_line, n.body), s(n.refTitle.orEmpty())) {
                n.refArticle?.let { onOpen(Route.Reader(it, n.refParagraph, tab = tab)) }
            }
        }
    }

    if (d.reflected || isToday) {
        item(key = "reflection") {
            val words = d.reflection?.body?.takeIf { it.isNotBlank() }
            DayRow(
                label = stringResource(R.string.journal_section_reflection),
                icon = LotusIcons.Reflection,
                title = words ?: stringResource(if (d.reflected) R.string.journal_reflected else R.string.journal_reflection_start),
                subtitle = if (d.reflected) null else stringResource(R.string.journal_reflection_hint),
                strong = d.reflected,
            ) { onOpen(Route.Reflection(date)) }
        }
    }

    d.chats.forEach { t ->
        item(key = "chat-" + t.id) {
            val agent = Agent(t.agent)
            val at = Instant.ofEpochMilli(t.createdAt).atZone(ZoneId.systemDefault()).toLocalTime()
            DayRow(stringResource(R.string.journal_section_chats), LotusIcons.MessageCircle, t.title, agent.label() + " · " + clock(at.hour * 60 + at.minute)) {
                onOpen(Route.Chat(t.id, agent, tab = tab))
            }
        }
    }

    item(key = "diary-label") {
        Text(
            stringResource(R.string.journal_section_diary),
            style = MaterialTheme.typography.labelLarge,
            color = Lotus.colors.inkFaint,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
        )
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
    item(key = "diary-new") {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { onOpen(Route.Diary(null, date)) }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(if (d.diaries.isEmpty()) R.string.journal_write_something else R.string.journal_write_diary),
                style = MaterialTheme.typography.bodyLarge,
                color = Lotus.colors.inkFaint,
            )
            Icon(LotusIcons.Pencil, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp))
        }
    }
}

/** A to-do (with its tick circle) or an event (with its dot), coloured by category. */
@Composable
fun ItemRow(o: Occurrence, color: Color, onDone: (Occurrence, Boolean) -> Unit, onClick: () -> Unit) {
    val todo = o.item.kind == RecordType.Todo
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(onClick = onClick)
                .padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                o.item.time?.let(::clock) ?: if (todo) "" else stringResource(R.string.journal_all_day),
                style = MaterialTheme.typography.labelMedium,
                color = Lotus.colors.inkFaint,
                modifier = Modifier.width(labelWidth()),
            )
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
                    color = if (o.done) Lotus.colors.inkFaint else Lotus.colors.ink,
                    textDecoration = if (o.done) TextDecoration.LineThrough else null,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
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

/** A to-do's done circle: outlined in its category colour, filled with a tick when done. 48dp to tap. */
@Composable
fun TickCircle(done: Boolean, color: Color, onToggle: (Boolean) -> Unit) {
    val state = stringResource(if (done) R.string.journal_done else R.string.journal_not_done)
    val haptic = LocalHapticFeedback.current
    Box(
        Modifier
            .size(48.dp)
            .toggleable(value = done, role = Role.Checkbox) { on ->
                haptic.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onToggle(on)
            }
            .semantics { stateDescription = state },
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

/** One flat row of the day list: a small label, an icon, a line or two, and a chevron when it opens something. */
@Composable
private fun DayRow(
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
                .heightIn(min = 56.dp)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Lotus.colors.inkFaint, maxLines = 1, modifier = Modifier.width(labelWidth()))
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(22.dp))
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
            if (onClick != null) {
                Icon(LotusIcons.ChevronRight, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(20.dp))
            }
        }
        Hairline(Modifier.padding(start = 16.dp))
    }
}

/** The day's stickers; tapping one offers to remove it or to make a record of it. */
@Composable
private fun StickerRow(stickers: List<Sticker>, onAdd: (() -> Unit)?, onRemove: ((Sticker) -> Unit)?, onNote: (String) -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.stickers), style = MaterialTheme.typography.labelMedium, color = Lotus.colors.inkFaint, maxLines = 1, modifier = Modifier.width(labelWidth()))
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
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.sticker_note)) }, onClick = { menu = false; onNote(label) })
                            if (onRemove != null) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.sticker_remove), color = Lotus.colors.fault) }, onClick = { menu = false; onRemove(st) })
                            }
                        }
                    }
                }
                if (onAdd != null) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onAdd),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(36.dp).border(1.5.dp, Lotus.colors.inkFaint, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Icon(LotusIcons.Plus, stringResource(R.string.stickers), tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
        Hairline(Modifier.padding(start = 16.dp))
    }
}

/** The left column of a day's rows (a time, or 念佛 / 功過格 / 貼紙), as wide as the font needs. */
@Composable
private fun labelWidth(): Dp = 44.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
