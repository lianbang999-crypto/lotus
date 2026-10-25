package org.foyue.lotus.feature.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.foyue.lotus.R
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.ui.theme.Lotus

/**
 * One journal item on one day. To-dos get a checkbox; events show their time.
 * [onClick] opens the item, when given.
 */
@Composable
fun OccurrenceLine(o: Occurrence, onDone: (Occurrence, Boolean) -> Unit, onClick: (() -> Unit)? = null) {
    val todo = o.item.kind == RecordType.Todo
    val doneLabel = stringResource(if (o.done) R.string.journal_done else R.string.journal_not_done)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (todo) {
            Checkbox(
                checked = o.done,
                onCheckedChange = { onDone(o, it) },
                colors = CheckboxDefaults.colors(checkedColor = Lotus.colors.accent),
                modifier = Modifier.semantics { stateDescription = doneLabel },
            )
        } else {
            Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(width = 4.dp, height = 22.dp).clip(RoundedCornerShape(2.dp)).background(Lotus.colors.gold))
            }
        }
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(
                o.item.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (o.done) Lotus.colors.inkFaint else Lotus.colors.ink,
                textDecoration = if (o.done) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val time = o.item.time?.let(::clock) ?: if (todo) null else stringResource(R.string.journal_all_day)
            if (time != null || o.item.body.isNotBlank()) {
                Text(
                    listOfNotNull(time, o.item.body.takeIf { it.isNotBlank() }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(end = 8.dp)) {
            if (o.item.repeat != Repeat.None) {
                Icon(Icons.Outlined.Repeat, stringResource(R.string.item_repeat), tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp))
            }
            if (o.item.remindBefore != null && o.item.time != null) {
                Icon(Icons.Outlined.NotificationsNone, stringResource(R.string.item_remind), tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** A titled block on the day page, with an optional action at its right. */
@Composable
fun DaySection(title: String, action: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 10.dp),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Lotus.colors.inkSoft, modifier = Modifier.weight(1f))
            action?.invoke()
        }
        content()
    }
}

@Composable
fun Faint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint, modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp))
}

/** A tappable row inside a [DaySection]. */
@Composable
fun SectionRow(title: String, subtitle: String? = null, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .semantics { role = Role.Button },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Tags as removable chips, a field to add more, and tags already in use as suggestions. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagField(tags: List<String>, suggestions: List<String>, onChange: (List<String>) -> Unit) {
    var input by remember { mutableStateOf("") }
    fun commit(text: String) {
        val added = Agenda.normalizeTags(text.split(' ', ',', '，', '、', '\n'))
        if (added.isNotEmpty()) onChange(Agenda.normalizeTags(tags + added))
        input = ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tags.forEach { t ->
                    InputChip(
                        selected = true,
                        onClick = { onChange(tags - t) },
                        label = { Text("#$t") },
                        trailingIcon = { Icon(Icons.Outlined.Close, stringResource(R.string.tag_remove, t), Modifier.size(18.dp)) },
                    )
                }
            }
        }
        OutlinedTextField(
            value = input,
            onValueChange = { v -> if (v.isNotEmpty() && v.last() in " ,，、") commit(v) else input = v.take(48) },
            placeholder = { Text(stringResource(R.string.tag_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit(input) }),
            modifier = Modifier.fillMaxWidth(),
        )
        val unused = suggestions.filter { it !in tags }
        if (unused.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                unused.forEach { t -> SuggestionChip(onClick = { onChange(tags + t) }, label = { Text("#$t") }) }
            }
        }
    }
}

/** The per-record "the assistant may read this" switch. */
@Composable
fun AiReadableRow(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.record_ai_readable), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.record_ai_readable_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = Lotus.colors.accent))
    }
}
