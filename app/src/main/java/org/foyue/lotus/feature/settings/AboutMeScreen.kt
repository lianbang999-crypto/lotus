package org.foyue.lotus.feature.settings

import org.foyue.lotus.ui.components.Spot
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import org.foyue.lotus.feature.journal.dayTitle
import java.time.Instant
import java.time.ZoneId
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.data.Memory
import org.foyue.lotus.data.MemoryChange
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus

class AboutMeViewModel(private val c: AppContainer) : ViewModel() {
    val memories: StateFlow<List<Memory>> = c.aboutMe.all().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val auto: StateFlow<Boolean> = c.settings.memoryAuto.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    val recent: StateFlow<List<MemoryChange>> = c.aboutMe.recentByAssistant().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The conversations still kept, so an entry links only to one that can be opened. */
    val threads: StateFlow<Set<String>> = c.database.chat().threads().map { list -> list.mapTo(HashSet()) { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun undo(change: MemoryChange) {
        viewModelScope.launch { c.aboutMe.undo(change) }
    }

    fun setAuto(on: Boolean) {
        viewModelScope.launch { c.settings.setMemoryAuto(on) }
    }

    fun add(text: String) {
        if (text.isNotBlank()) viewModelScope.launch { c.aboutMe.add(text) }
    }

    fun update(m: Memory, text: String) {
        if (text.isNotBlank()) viewModelScope.launch { c.aboutMe.update(m, text) }
    }

    fun delete(m: Memory) {
        viewModelScope.launch { c.aboutMe.delete(m.id) }
    }
}

/**
 * 關於我: what 蓮寶 keeps in mind about the user, grouped by kind. Every line is
 * the user's to change or delete. 蓮寶 keeps it up to date in the background unless
 * the switch at the top is off; what it kept is marked with the day it did.
 */
@Composable
fun AboutMeScreen(onBack: () -> Unit, onOpenThread: (String) -> Unit = {}) {
    val vm = lotusViewModel { AboutMeViewModel(it) }
    val memories by vm.memories.collectAsStateWithLifecycle()
    val threads by vm.threads.collectAsStateWithLifecycle()
    val auto by vm.auto.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Memory?>(null) }
    var adding by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.about_me), onBack = onBack) {
            TipIconButton(LotusIcons.Plus, stringResource(R.string.about_me_add), { adding = true })
        }
        Hairline()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "intro") {
                Text(
                    stringResource(R.string.about_me_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Lotus.colors.inkSoft,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )
                Hairline()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .toggleable(value = auto, role = Role.Switch, onValueChange = vm::setAuto)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.about_me_auto), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.about_me_auto_summary), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                    }
                    Switch(checked = auto, onCheckedChange = null)
                }
                Hairline()
            }
            // 蓮寶 writes here on its own, so what it did lately stays in sight, each a tap from undone.
            if (recent.isNotEmpty()) {
                item(key = "recent-title") {
                    Text(
                        stringResource(R.string.about_me_recent),
                        style = MaterialTheme.typography.labelLarge,
                        color = Lotus.colors.inkFaint,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 4.dp),
                    )
                }
                items(recent, key = { "change-${it.id}" }) { ch ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when {
                                ch.added -> stringResource(R.string.about_me_change_added, ch.after.orEmpty())
                                ch.removed -> stringResource(R.string.about_me_change_removed, ch.before.orEmpty())
                                else -> stringResource(R.string.about_me_change_rewritten, ch.before.orEmpty(), ch.after.orEmpty())
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = Lotus.colors.inkSoft,
                            modifier = Modifier.weight(1f),
                        )
                        // No 復原 once the user has put that memory right themselves: taking the
                        // change back would quietly undo their own words.
                        if (ch.stillStands(memories)) {
                            TextButton(onClick = { vm.undo(ch) }) { Text(stringResource(R.string.about_me_undo)) }
                        }
                    }
                }
                item(key = "recent-end") { Hairline(Modifier.padding(top = 8.dp)) }
            }
            if (memories.isEmpty()) {
                item(key = "empty") { Spot(stringResource(R.string.about_me_empty)) }
            }
            // The kinds in order, then those kept before kinds or written without one.
            val groups = memories.groupBy { it.kind?.takeIf { k -> k in Memory.KINDS } }
            (Memory.KINDS + listOf(null)).forEach { kind ->
                val group = groups[kind].orEmpty()
                if (group.isEmpty()) return@forEach
                if (groups.size > 1 || kind != null) item(key = "kind-$kind") {
                    Text(
                        stringResource(kindName(kind)),
                        style = MaterialTheme.typography.labelLarge,
                        color = Lotus.colors.inkFaint,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 4.dp),
                    )
                }
            items(group, key = { it.id }) { m ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { editing = m }
                        .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(m.text, style = MaterialTheme.typography.bodyLarge)
                        if (m.source == Memory.SOURCE_ASSISTANT) {
                            val day = Instant.ofEpochMilli(m.updatedAt).atZone(ZoneId.systemDefault()).toLocalDate()
                            Text(stringResource(R.string.about_me_from_lotus, dayTitle(day)), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                        }
                    }
                    // Where 蓮寶 heard it, while that conversation is still kept.
                    m.threadId?.takeIf { it in threads }?.let { t ->
                        TipIconButton(LotusIcons.MessageCircle, stringResource(R.string.about_me_open_source), { onOpenThread(t) })
                    }
                }
                Hairline(Modifier.padding(start = 16.dp))
            }
            }
        }
    }

    editing?.let { m ->
        MemoryDialog(
            initial = m.text,
            onSave = { vm.update(m, it); editing = null },
            onDelete = { vm.delete(m); editing = null },
            onDismiss = { editing = null },
        )
    }
    if (adding) {
        MemoryDialog(initial = "", onSave = { vm.add(it); adding = false }, onDelete = null, onDismiss = { adding = false })
    }
}

private fun kindName(kind: String?): Int = when (kind) {
    Memory.IDENTITY -> R.string.about_me_kind_identity
    Memory.CONCERN -> R.string.about_me_kind_concern
    Memory.WORKFLOW -> R.string.about_me_kind_workflow
    Memory.VOICE -> R.string.about_me_kind_voice
    Memory.INSTRUCTION -> R.string.about_me_kind_instruction
    else -> R.string.about_me_kind_other
}

@Composable
private fun MemoryDialog(initial: String, onSave: (String) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (onDelete == null) R.string.about_me_add else R.string.about_me_edit)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(Memory.MAX_LENGTH) },
                    placeholder = { Text(stringResource(R.string.about_me_hint)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (onDelete != null) {
                    TextButton(onClick = onDelete, modifier = Modifier.padding(top = 8.dp)) {
                        Text(stringResource(R.string.about_me_delete), color = Lotus.colors.fault)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.item_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.journal_cancel)) } },
    )
}
