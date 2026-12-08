package org.foyue.lotus.feature.chat

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import org.foyue.lotus.ask.Agent

import org.foyue.lotus.LocalAppContainer

import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.InkRing
import org.foyue.lotus.ui.components.TipIconButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.content.Intent
import android.provider.Settings as SystemSettings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.foyue.lotus.R
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.assistant.RecordTools
import org.foyue.lotus.assistant.ListenTools
import org.foyue.lotus.data.Category
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.feature.journal.clock
import org.foyue.lotus.feature.journal.dayTitle
import org.foyue.lotus.feature.journal.repeatText
import org.foyue.lotus.feature.nianfo.labelOf
import org.foyue.lotus.data.PracticeUnit
import java.text.NumberFormat
import org.foyue.lotus.ui.theme.CategoryColor
import org.foyue.lotus.ui.theme.Lotus
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import org.foyue.lotus.assistant.Choices

/** A tool 蓮寶 used: a quiet line for reading, a card asking for a yes for anything that changes records. */
/** The user's categories, so a card can name the one a record is filed under. */
val LocalCategories = compositionLocalOf<Map<String, Category>> { emptyMap() }

@Composable
private fun categoryOf(id: String?): Pair<String, Color>? =
    id?.let { LocalCategories.current[it] }?.let { it.name to CategoryColor.of(it.color).color }

@Composable
fun ToolCard(call: CallUi, onRespond: (accept: Boolean) -> Unit, onOpenDay: (String) -> Unit, onEdit: () -> Unit) {
    if (call.preview == null) ReadingLine(call) else ChangeCard(call, call.preview, onRespond, onOpenDay, onEdit)
}

@Composable
private fun ReadingLine(call: CallUi) {
    val args = argsOf(call.arguments)
    val (icon, label) = when (call.name) {
        RecordTools.QUERY -> LotusIcons.Search to stringResource(R.string.tool_query, args["text"] ?: args["type"]?.let { typeName(it) } ?: stringResource(R.string.tool_records))
        RecordTools.AGENDA -> LotusIcons.CalendarMonth to stringResource(R.string.tool_agenda, span(args["from"], args["to"]))
        RecordTools.LUNAR -> LotusIcons.CalendarMonth to stringResource(R.string.tool_lunar, span(args["from"], args["to"]))
        RecordTools.STATS -> LotusIcons.CircleCheck to stringResource(R.string.tool_stats, span(args["from"], args["to"]))
        // The book it opened, by its own name, and the question.
        RecordTools.ASK -> LotusIcons.Book to stringResource(
            R.string.tool_ask,
            LocalAppContainer.current.agents.of(Agent(args["source"].orEmpty())).source,
            args["question"].orEmpty(),
        )
        RecordTools.SEARCH -> LotusIcons.Search to stringResource(R.string.tool_search, args["text"].orEmpty())
        RecordTools.FORGET -> LotusIcons.Trash to stringResource(R.string.tool_forget, args["text"] ?: stringResource(R.string.about_me))
        RecordTools.WEB_SEARCH -> LotusIcons.World to stringResource(R.string.tool_web_search, args["query"].orEmpty())
        RecordTools.READ_PAGE -> LotusIcons.World to stringResource(R.string.tool_read_page, RecordTools.hostOf(args["url"].orEmpty()).ifBlank { args["url"].orEmpty() })
        ListenTools.FIND -> LotusIcons.Headphones to (args["text"]?.let { stringResource(R.string.tool_listen_find, it) } ?: stringResource(R.string.tool_listen_now))
        ListenTools.PLAY -> LotusIcons.PlayFilled to when {
            args["series"] == ListenTools.CHANNEL -> stringResource(R.string.tool_listen_channel)
            else -> args["part"]?.toIntOrNull()?.let { stringResource(R.string.tool_listen_play_part, it) } ?: stringResource(R.string.tool_listen_play)
        }
        ListenTools.CONTROL -> when (args["action"]) {
            ListenTools.PAUSE -> LotusIcons.PauseFilled to stringResource(R.string.tool_listen_pause)
            ListenTools.NEXT -> LotusIcons.SkipForward to stringResource(R.string.tool_listen_next)
            ListenTools.PREVIOUS -> LotusIcons.SkipBack to stringResource(R.string.tool_listen_previous)
            ListenTools.SLEEP -> LotusIcons.Sleep to stringResource(R.string.tool_listen_sleep, args["minutes"]?.toIntOrNull() ?: 0)
            ListenTools.AT_END -> LotusIcons.Sleep to stringResource(R.string.tool_listen_at_end)
            ListenTools.CANCEL -> LotusIcons.Sleep to stringResource(R.string.tool_listen_cancel)
            else -> LotusIcons.PlayFilled to stringResource(R.string.tool_listen_resume)
        }
        else -> LotusIcons.Search to call.name
    }
    // One quiet line, no box: what was looked at is a footnote; a card asking for a yes is the thing to see.
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        StateMark(call.state)
    }
}

@Composable
private fun StateMark(state: CallState) {
    when (state) {
        CallState.Running, CallState.Pending -> InkRing(Lotus.colors.accent, size = 14.dp, label = stringResource(R.string.tool_working))
        CallState.Done -> Icon(LotusIcons.CircleCheck, stringResource(R.string.tool_done), tint = Lotus.colors.inkFaint, modifier = Modifier.size(16.dp))
        CallState.Declined -> Icon(LotusIcons.Ban, stringResource(R.string.tool_declined), tint = Lotus.colors.inkFaint, modifier = Modifier.size(16.dp))
        CallState.Failed -> Icon(LotusIcons.Alert, stringResource(R.string.tool_failed), tint = Lotus.colors.fault, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun ChangeCard(call: CallUi, p: Preview, onRespond: (Boolean) -> Unit, onOpenDay: (String) -> Unit, onEdit: () -> Unit) {
    if (p.action == Preview.Action.Send) return SendCard(call, p, onRespond)
    val (icon, verb) = when (p.action) {
        Preview.Action.Create -> LotusIcons.FilePencil to R.string.tool_create
        Preview.Action.Update -> LotusIcons.Pencil to R.string.tool_update
        Preview.Action.Delete -> LotusIcons.Trash to R.string.tool_delete
        Preview.Action.MarkDone -> LotusIcons.CircleCheck to R.string.tool_mark_done
        Preview.Action.MarkUndone, Preview.Action.Send -> LotusIcons.CircleCheck to R.string.tool_mark_undone
        // A 功課's count: the counter's own mark, as the journal's day wears it.
        Preview.Action.Count -> LotusIcons.Mala to R.string.tool_count
    }
    val danger = p.action == Preview.Action.Delete
    val accent = if (danger) Lotus.colors.fault else Lotus.colors.accent
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(3.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, if (danger && call.state == CallState.Pending) accent.copy(alpha = 0.5f) else Lotus.colors.hairline, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = if (danger) accent else Lotus.colors.inkSoft, modifier = Modifier.size(18.dp))
            Text(stringResource(verb, typeName(p.type)), style = MaterialTheme.typography.labelLarge, color = if (danger) accent else Lotus.colors.inkSoft)
            categoryOf(p.category)?.let { (name, color) ->
                Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                Text(name, style = MaterialTheme.typography.labelLarge, color = Lotus.colors.inkSoft)
            }
        }
        val headline = p.title.ifBlank { p.body.lineSequence().firstOrNull().orEmpty() }
        Text(
            headline,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textDecoration = if (danger && call.state == CallState.Done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
        )
        countLine(p)?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = Lotus.colors.ink) }
        whenLine(p)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft) }
        if (p.title.isNotBlank() && p.body.isNotBlank()) {
            Text(p.body, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        if (p.tags.isNotEmpty()) Text(p.tags.joinToString(" ") { "#$it" }, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.gold)
        p.before?.let { b ->
            Text(
                stringResource(R.string.tool_before, listOfNotNull(b.title.ifBlank { null }, whenLine(b)).joinToString(" · ")),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
            )
        }
        val from = p.from?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val only = p.only?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        when {
            p.action == Preview.Action.Delete && only != null ->
                Text(stringResource(R.string.tool_delete_only, dayTitle(only)), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.fault)
            p.action == Preview.Action.Delete && from != null ->
                Text(stringResource(R.string.tool_delete_from, dayTitle(from)), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.fault)
            p.action == Preview.Action.Delete && p.repeat != Repeat.None ->
                Text(stringResource(R.string.tool_delete_repeating), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.fault)
            from != null -> Text(stringResource(R.string.tool_from, dayTitle(from)), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkSoft)
        }
        if (p.similar.isNotEmpty() && call.state == CallState.Pending) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Lotus.colors.accentSoft).padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(LotusIcons.Info, null, tint = Lotus.colors.inkSoft, modifier = Modifier.padding(top = 1.dp).size(16.dp))
                Text(stringResource(R.string.tool_similar, p.similar.joinToString("、")), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.ink)
            }
        }
        if (p.action == Preview.Action.Create && !p.aiReadable) {
            Text(stringResource(R.string.tool_private), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }

        Spacer(Modifier.size(2.dp))
        when (call.state) {
            CallState.Pending -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onRespond(true) },
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                ) { Text(stringResource(if (danger) R.string.tool_confirm_delete else R.string.tool_confirm)) }
                // Adjusting happens in the real editor, so a time or tag can be changed before anything is written.
                // A change from one day on writes two records; the editor knows only one.
                if ((p.action == Preview.Action.Create || p.action == Preview.Action.Update) && p.from == null) {
                    FilledTonalButton(onClick = onEdit) { Text(stringResource(R.string.tool_edit)) }
                }
                TextButton(onClick = { onRespond(false) }) { Text(stringResource(R.string.tool_cancel), color = Lotus.colors.inkSoft) }
            }
            CallState.Running -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InkRing(accent, size = 16.dp)
                Text(stringResource(R.string.tool_working), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            }
            CallState.Done -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(LotusIcons.CircleCheck, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                val doneLabel = when (p.action) {
                    Preview.Action.Create -> R.string.tool_done_create
                    Preview.Action.Update -> R.string.tool_done_update
                    Preview.Action.Delete -> R.string.tool_done_delete
                    Preview.Action.Count -> R.string.tool_done_count
                    Preview.Action.MarkDone, Preview.Action.MarkUndone, Preview.Action.Send -> R.string.tool_done_mark
                }
                Text(stringResource(doneLabel), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft, modifier = Modifier.weight(1f))
                if (p.action != Preview.Action.Delete && p.date != null) {
                    TipIconButton(LotusIcons.Calendar, stringResource(R.string.tool_open_day), { onOpenDay(p.date) })
                }
            }
            CallState.Declined -> Text(stringResource(R.string.tool_declined), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
            CallState.Failed -> Text(
                stringResource(R.string.tool_failed_reason, call.reason ?: stringResource(R.string.tool_failed)),
                style = MaterialTheme.typography.bodyMedium,
                color = Lotus.colors.fault,
            )
        }
        if (call.state == CallState.Done && writesReminder(p)) ReminderOff()
    }
}

/** A card that wrote a reminder onto a day: there is then something for the phone to show. */
private fun writesReminder(p: Preview?): Boolean =
    p != null && p.remindBefore != null && p.date != null && !p.undated &&
        (p.action == Preview.Action.Create || p.action == Preview.Action.Update)

/**
 * The reminder is written, but notifications are off, so the phone would show nothing: said once
 * under the card, with the way to turn them on. Read again at every return, as the user may have
 * just turned them on there; it then simply goes.
 */
@Composable
private fun ReminderOff(modifier: Modifier = Modifier) {
    val reminders = LocalAppContainer.current.reminders
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumed++
        onPauseOrDispose {}
    }
    if (remember(resumed) { reminders.notificationsAllowed }) return
    val context = LocalContext.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.tool_reminder_off),
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.fault,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = {
            context.startActivity(
                Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }) { Text(stringResource(R.string.tool_allow_notifications), color = Lotus.colors.accent) }
    }
}

/**
 * Words about to leave the phone (a web search, a page to read), held because this question
 * read the user's records: shown exactly as they would go, sent only on the user's yes.
 */
@Composable
private fun SendCard(call: CallUi, p: Preview, onRespond: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, Lotus.colors.hairline, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(LotusIcons.World, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(18.dp))
            Text(
                stringResource(if (p.type == RecordTools.READ_PAGE) R.string.tool_send_read else R.string.tool_send_search),
                style = MaterialTheme.typography.labelLarge,
                color = Lotus.colors.inkSoft,
            )
        }
        Text(p.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Text(stringResource(R.string.tool_send_note), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        when (call.state) {
            CallState.Pending -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onRespond(true) }) { Text(stringResource(R.string.tool_confirm_send)) }
                TextButton(onClick = { onRespond(false) }) { Text(stringResource(R.string.tool_cancel), color = Lotus.colors.inkSoft) }
            }
            else -> Row(verticalAlignment = Alignment.CenterVertically) { StateMark(call.state) }
        }
    }
}

/** 1,080 聲: a count on the card, in the 功課's own unit, as the journal's day writes it. */
@Composable
private fun countLine(p: Preview): String? {
    val n = p.count ?: return null
    return NumberFormat.getIntegerInstance().format(n) + " " + labelOf(PracticeUnit.of(p.unit), PracticeUnit.wordOf(p.unit))
}

/** 10月26日 週一 15:00 · 每週 · 提前 1 小時提醒 */
@Composable
private fun whenLine(p: Preview): String? {
    if (p.undated) return stringResource(R.string.item_no_date)
    val date = p.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    val parts = mutableListOf(dayTitle(date) + (p.time?.let { t -> " " + clock(t) + (p.endTime?.let { "–" + clock(it) } ?: "") } ?: ""))
    p.endDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { parts += stringResource(R.string.item_until, dayTitle(it)) }
    if (p.repeat != Repeat.None) {
        parts += repeatText(p.repeat, date)
        p.repeatUntil?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { parts += stringResource(R.string.tool_until, dayTitle(it)) }
    }
    p.remindBefore?.let { m ->
        val lead = when {
            m == 0 -> stringResource(R.string.remind_on_time)
            m % 1440 == 0 -> stringResource(R.string.remind_days, m / 1440)
            m % 60 == 0 -> stringResource(R.string.remind_hours, m / 60)
            else -> stringResource(R.string.remind_minutes, m)
        }
        parts += stringResource(R.string.tool_remind, lead)
    }
    return parts.joinToString(" · ")
}


@Composable
private fun typeName(type: String?): String = stringResource(
    if (type == RecordTools.MEMORY) R.string.tool_type_memory
    else if (type == RecordTools.COUNT) R.string.tool_type_practice
    else when (RecordType.of(type.orEmpty())) {
        RecordType.Todo -> R.string.item_kind_todo
        RecordType.Event -> R.string.item_kind_event
        RecordType.Diary -> R.string.journal_section_diary
        RecordType.Note -> R.string.tool_type_note
        RecordType.Reflection -> R.string.journal_section_reflection
        RecordType.Merit -> R.string.reflection_merits
        RecordType.Fault -> R.string.reflection_faults
        null -> R.string.tool_records
    },
)

@Composable
private fun span(from: String?, to: String?): String {
    val f = from?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return ""
    val t = to?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: f
    val fs = stringResource(R.string.journal_date, f.monthValue, f.dayOfMonth)
    return if (t == f) fs else fs + " – " + stringResource(R.string.journal_date, t.monthValue, t.dayOfMonth)
}

/** The call's string arguments, for labels. */
private fun argsOf(arguments: String): Map<String, String> =
    runCatching {
        (Json.parseToJsonElement(arguments) as JsonObject).mapValues { (_, v) -> runCatching { v.jsonPrimitive.content }.getOrDefault("") }
    }.getOrDefault(emptyMap())

/**
 * Choices 蓮寶 offered, as in Muse: one tap answers. Once answered, the chosen one keeps
 * a tick and the rest fade; a later card of choices is the only one that still takes taps.
 */
@Composable
fun ChoiceCard(call: CallUi, showQuestion: Boolean, answered: String?, onChoose: ((String) -> Unit)?) {
    val c = Choices.of(call.arguments) ?: return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showQuestion && c.question != null) Text(c.question, style = MaterialTheme.typography.bodyLarge)
        c.options.forEach { o ->
            val chosen = answered?.trim() == o
            val shape = RoundedCornerShape(14.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .alpha(if (answered != null && !chosen) 0.4f else 1f)
                    .clip(shape)
                    // As in Muse: a dashed edge until chosen, then solid ink and a check.
                    .background(Lotus.colors.paper)
                    .then(if (chosen) Modifier.border(1.5.dp, Lotus.colors.accent, shape) else Modifier.dashedBorder(Lotus.colors.inkFaint, 14.dp))
                    .then(if (onChoose != null) Modifier.clickable(role = Role.Button) { onChoose(o) } else Modifier)
                    // One node per option, with its text and whether it was the answer.
                    .semantics(mergeDescendants = true) { selected = chosen }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(o, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                if (chosen) Icon(LotusIcons.Check, null, tint = Lotus.colors.accent, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** A thin dashed edge round a rounded shape: an option not yet chosen. */
private fun Modifier.dashedBorder(color: Color, radius: Dp): Modifier = drawBehind {
    val w = 1.dp.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(w / 2, w / 2),
        size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(width = w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
    )
}

/** A change asking for a yes, drawn as a card; a word going out of the phone has a card of its own. */
fun CallUi.isChange(): Boolean = preview != null && preview.action != Preview.Action.Send

/**
 * Several things said at once, as one card (the user, 11-28: 「一下子出好多件事，一張卡片就夠了」): a line to each,
 * marked as the journal marks it (a ring for a to-do, a bar for an event, in its category's colour), one 確認 and one
 * 不要 for them all. A line still opens the editor, and its ✕ leaves that one out; what is settled shows at its end.
 */
@Composable
fun ChangeGroup(calls: List<CallUi>, onRespond: (callId: String, accept: Boolean) -> Unit, onOpenDay: (String) -> Unit, onEdit: (CallUi) -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val pending = calls.filter { it.state == CallState.Pending }
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(3.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, Lotus.colors.hairline, shape)
            .padding(vertical = 6.dp),
    ) {
        calls.forEachIndexed { i, call ->
            if (i > 0) Box(Modifier.padding(start = 44.dp).fillMaxWidth().height(1.dp).background(Lotus.colors.hairline))
            GroupLine(call, call.preview!!, onLeaveOut = { onRespond(call.id, false) }, onOpenDay = onOpenDay, onEdit = { onEdit(call) })
        }
        if (pending.isNotEmpty()) Row(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { pending.forEach { onRespond(it.id, true) } },
                colors = ButtonDefaults.buttonColors(containerColor = Lotus.colors.accent),
            ) { Text(stringResource(R.string.tool_confirm)) }
            TextButton(onClick = { pending.forEach { onRespond(it.id, false) } }) { Text(stringResource(R.string.tool_cancel), color = Lotus.colors.inkSoft) }
        }
        // One line for the whole card, however many of its lines carry a reminder.
        if (calls.any { it.state == CallState.Done && writesReminder(it.preview) }) {
            ReminderOff(Modifier.padding(start = 16.dp, end = 4.dp, bottom = 4.dp))
        }
    }
}

@Composable
private fun GroupLine(call: CallUi, p: Preview, onLeaveOut: () -> Unit, onOpenDay: (String) -> Unit, onEdit: () -> Unit) {
    val danger = p.action == Preview.Action.Delete
    val pending = call.state == CallState.Pending
    // A change from one day on writes two records, which the editor cannot hold; nothing else stops a line opening.
    val editable = pending && (p.action == Preview.Action.Create || p.action == Preview.Action.Update) && p.from == null
    val category = categoryOf(p.category)
    val mark = category?.second ?: Lotus.colors.inkFaint
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .alpha(if (call.state == CallState.Declined) 0.4f else 1f)
            .then(if (editable) Modifier.clickable(role = Role.Button, onClick = onEdit) else Modifier)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Shape is the kind and colour the category, as in the calendar.
        // The category's name is said by its colour, and to TalkBack in words.
        Box(Modifier.size(28.dp).semantics { category?.let { contentDescription = it.first } }, contentAlignment = Alignment.CenterStart) {
            when (RecordType.of(p.type.orEmpty())) {
                RecordType.Todo -> Box(Modifier.size(14.dp).border(1.5.dp, mark, CircleShape))
                RecordType.Event -> Box(Modifier.size(width = 4.dp, height = 18.dp).clip(RoundedCornerShape(2.dp)).background(mark))
                else -> Box(Modifier.size(8.dp).clip(CircleShape).background(mark))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                p.title.ifBlank { p.body.lineSequence().firstOrNull().orEmpty() },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (danger) Lotus.colors.fault else Lotus.colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (danger && call.state == CallState.Done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
            )
            // A new record needs no verb: the line is it. Anything else says what is done to it.
            val verb = if (p.action == Preview.Action.Create) null else stringResource(
                when (p.action) {
                    Preview.Action.Update -> R.string.tool_update
                    Preview.Action.Delete -> R.string.tool_delete
                    Preview.Action.MarkDone -> R.string.tool_mark_done
                    Preview.Action.Count -> R.string.tool_count
                    else -> R.string.tool_mark_undone
                },
                typeName(p.type),
            )
            val line = listOfNotNull(verb, countLine(p), whenLine(p)).joinToString(" · ")
            if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = if (danger) Lotus.colors.fault else Lotus.colors.inkSoft)
            if (pending && p.similar.isNotEmpty()) {
                Text(stringResource(R.string.tool_similar, p.similar.joinToString("、")), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            }
            if (call.state == CallState.Failed) {
                Text(stringResource(R.string.tool_failed_reason, call.reason ?: stringResource(R.string.tool_failed)), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.fault)
            }
        }
        when (call.state) {
            CallState.Pending -> TipIconButton(LotusIcons.Close, stringResource(R.string.tool_leave_out), onLeaveOut, tint = Lotus.colors.inkFaint)
            CallState.Running -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { InkRing(Lotus.colors.accent, size = 16.dp) }
            CallState.Done -> if (!danger && p.date != null) {
                TipIconButton(LotusIcons.Calendar, stringResource(R.string.tool_open_day), { onOpenDay(p.date) }, tint = Lotus.colors.inkFaint)
            } else Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { StateMark(call.state) }
            CallState.Declined, CallState.Failed -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { StateMark(call.state) }
        }
    }
}
