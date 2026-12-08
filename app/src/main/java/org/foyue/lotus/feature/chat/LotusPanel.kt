package org.foyue.lotus.feature.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.data.Memory
import org.foyue.lotus.data.MemoryRank
import org.foyue.lotus.feature.journal.shortDate
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.LotusMood
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.lotus.LotusFrom
import org.foyue.lotus.ui.lotus.LotusHome
import org.foyue.lotus.ui.theme.Lotus

/**
 * 蓮寶's own page, whichever 蓮寶 was tapped ([LotusHome]): the child to touch and dress, and in the drawer under it
 * only what holds something, one after another with no tabs: the cards waiting for a yes, 關於我, and what 蓮寶 did
 * lately in any conversation, each taken back where that cannot undo the user's own words. What is coming up is the
 * journal's, and is not repeated here.
 */
@Composable
fun LotusPanel(
    calls: List<CallUi>,
    working: Boolean,
    from: LotusFrom,
    mood: LotusMood,
    onRespond: (callId: String, accept: Boolean) -> Unit,
    onStop: () -> Unit,
    onEdit: (CallUi) -> Unit,
    onOpenDay: (String) -> Unit,
    onAboutMe: () -> Unit,
    /** A tap on something 蓮寶 can be asked to do writes it into the box; null in a book's chat, whose box is its own. */
    onIdea: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val vm = lotusViewModel(key = "lotus_done") { LotusDoneModel(it) }
    val memories by vm.memories.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val pending = calls.filter { it.state == CallState.Pending }
    val aboutMe = stringResource(R.string.about_me)
    val recentTitle = stringResource(R.string.panel_recent_done)
    val peek = when {
        pending.isNotEmpty() -> stringResource(R.string.panel_status_pending, pending.size)
        recent.isNotEmpty() -> "$aboutMe · $recentTitle"
        else -> aboutMe
    }
    LotusHome(
        mood = mood,
        from = from,
        status = {
            when {
                working -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.panel_status_working), style = MaterialTheme.typography.bodyLarge, color = Lotus.colors.inkFaint)
                    // What is running can be stopped from here, as from the input.
                    TipIconButton(LotusIcons.StopFilled, stringResource(R.string.chat_stop), onStop, tint = Lotus.colors.inkSoft)
                }
                pending.isNotEmpty() -> Text(
                    stringResource(R.string.panel_status_pending, pending.size),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Lotus.colors.inkFaint,
                )
            }
        },
        peek = peek,
        startHalf = pending.isNotEmpty(),
        onClose = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.padding(top = 4.dp)) {
            if (pending.isNotEmpty()) Section(stringResource(R.string.panel_pending) + " · " + pending.size) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Several waiting are one card with one yes, as in the conversation; each line still opens or is left out.
                    val changes = pending.filter { it.isChange() }
                    val grouped = changes.size >= 2
                    pending.filter { !(grouped && it.isChange()) }.forEach { call ->
                        ToolCard(call, onRespond = { onRespond(call.id, it) }, onOpenDay = onOpenDay, onEdit = { onEdit(call) })
                    }
                    if (grouped) ChangeGroup(changes, onRespond, onOpenDay, onEdit)
                }
            }
            Section(aboutMe, more = onAboutMe) {
                val shown = factsOf(memories)
                if (shown.isEmpty()) {
                    Quiet(stringResource(R.string.about_me_empty))
                } else {
                    Column { shown.forEach { m -> Fact(m, onAboutMe) } }
                }
            }
            if (recent.isNotEmpty()) Section(recentTitle) {
                Column { recent.forEach { row -> Done(row, onOpenDay, onAboutMe, onUndo = { vm.undo(row) }) } }
            }
            // Last of all: what the user's own data says comes before what 蓮寶 could be asked.
            if (onIdea != null) Section(stringResource(R.string.panel_ideas)) {
                val day = LocalAppContainer.current.time.now().toLocalDate().toEpochDay()
                Column { lotusIdeas(day).forEach { line -> Idea(stringResource(line), onIdea) } }
            }
        }
    }
}

/**
 * What the user may ask 蓮寶 to do (Muse's Ideas), worked out on the phone with no model and no
 * credit: [IDEAS_SHOWN] of them a day, in turn, so the panel does not hold up the same words for a
 * month. They are only there because what 蓮寶 can do is otherwise invisible — each is a plain line
 * in the user's own voice, none of them an errand of someone's or a number about their practice
 * (「幫我記今天的念佛數」, never 「我剛念了五百聲」, which would put a count in their mouth), and a tap
 * writes it into the box rather than sending it, so the asking stays theirs. Nothing here presses
 * the user to use more, says one is better, or mentions anything that is bought.
 */
internal fun lotusIdeas(day: Long): List<Int> {
    val pool = listOf(
        R.string.panel_idea_record,
        R.string.panel_idea_tomorrow,
        R.string.panel_idea_count,
        R.string.panel_idea_recited,
        R.string.panel_idea_lunar,
        R.string.panel_idea_open,
        R.string.panel_idea_listen,
        R.string.panel_idea_ask,
        R.string.panel_idea_about,
    )
    val from = Math.floorMod(day, pool.size.toLong()).toInt()
    return List(IDEAS_SHOWN) { pool[(from + it) % pool.size] }
}

private const val IDEAS_SHOWN = 3

/** A few of 關於我: the user's requests of 蓮寶 first, then the newest. */
private fun factsOf(memories: List<Memory>): List<Memory> =
    MemoryRank.order(memories, memories.associate { it.id to it.text }, "").take(FACTS_SHOWN)

private const val FACTS_SHOWN = 3

@Composable
private fun Section(title: String, more: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (more != null) {
                Row(
                    Modifier.clickable(onClick = more).heightIn(min = 48.dp).padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.panel_books_all), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
                    Icon(LotusIcons.ChevronRight, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(16.dp))
                }
            }
        }
        content()
    }
}

@Composable
private fun Fact(m: Memory, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column(Modifier.heightIn(min = 52.dp).padding(vertical = 8.dp), verticalArrangement = Arrangement.Center) {
            Text(m.text, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(if (m.source == Memory.SOURCE_ASSISTANT) R.string.about_me_auto else R.string.about_me_yours),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
            )
        }
        Hairline()
    }
}

@Composable
private fun Done(row: DoneRow, onOpenDay: (String) -> Unit, onAboutMe: () -> Unit, onUndo: () -> Unit) {
    val p = row.preview
    val change = row.change
    val title = when {
        p != null -> p.title.ifBlank { p.body.lineSequence().firstOrNull().orEmpty() }
        change != null && change.added -> stringResource(R.string.about_me_change_added, change.after.orEmpty())
        change != null && change.removed -> stringResource(R.string.about_me_change_removed, change.before.orEmpty())
        change != null -> stringResource(R.string.about_me_change_rewritten, change.before.orEmpty(), change.after.orEmpty())
        else -> ""
    }
    val sub = when {
        row.undone -> stringResource(R.string.panel_undone)
        p != null -> stringResource(doneLabel(p.action)) + (p.date?.let { " · " + shortDate(LocalDate.parse(it)) } ?: "")
        else -> stringResource(R.string.about_me)
    }
    val open: (() -> Unit)? = when {
        row.undone -> null
        p != null -> p.date?.let { d -> { onOpenDay(d) } }
        else -> onAboutMe
    }
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).let { if (open != null) it.clickable(onClick = open) else it }, verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (row.undone) LotusIcons.Undo else if (p != null) LotusIcons.CircleCheck else LotusIcons.User,
                null,
                tint = Lotus.colors.inkSoft,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (row.undone) Lotus.colors.inkFaint else Lotus.colors.ink)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            }
            if (row.canUndo && !row.undone) {
                TipIconButton(LotusIcons.Undo, stringResource(R.string.about_me_undo) + "：" + title, onUndo, tint = Lotus.colors.inkSoft)
            }
        }
        Hairline()
    }
}

/** One thing 蓮寶 can be asked, as the user would say it; a tap writes it into the box, unsent. */
@Composable
private fun Idea(line: String, onIdea: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { onIdea(line) }) {
        Row(Modifier.heightIn(min = 52.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(line, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(LotusIcons.ChevronRight, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(16.dp))
        }
        Hairline()
    }
}

@Composable
private fun Quiet(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint, modifier = Modifier.padding(vertical = 8.dp))
}

private fun doneLabel(action: Preview.Action): Int = when (action) {
    Preview.Action.Create -> R.string.tool_done_create
    Preview.Action.Update -> R.string.tool_done_update
    Preview.Action.Delete -> R.string.tool_done_delete
    Preview.Action.Count -> R.string.tool_done_count
    Preview.Action.MarkDone, Preview.Action.MarkUndone, Preview.Action.Send -> R.string.tool_done_mark
}
