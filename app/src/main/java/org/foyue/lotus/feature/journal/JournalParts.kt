package org.foyue.lotus.feature.journal

import org.foyue.lotus.ui.components.LotusIcons
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import org.foyue.lotus.R
import org.foyue.lotus.ui.theme.Lotus

/** A titled group: a small grey label (and an optional action), then its rows. No box around it. */
@Composable
fun DaySection(title: String, action: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = Lotus.colors.inkFaint, modifier = Modifier.weight(1f))
            action?.invoke()
        }
        content()
    }
}

@Composable
fun Faint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint, modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp))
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
                        trailingIcon = { Icon(LotusIcons.Close, stringResource(R.string.tag_remove, t), Modifier.size(18.dp)) },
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
