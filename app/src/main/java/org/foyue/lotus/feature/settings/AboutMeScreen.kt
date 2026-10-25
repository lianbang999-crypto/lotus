package org.foyue.lotus.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.data.Memory
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus

class AboutMeViewModel(private val c: AppContainer) : ViewModel() {
    val memories: StateFlow<List<Memory>> = c.aboutMe.all().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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
 * 關於我: what 寶蓮 keeps in mind about the user. Every line is the user's to
 * change or delete; 寶蓮 can only add one after its card is confirmed.
 */
@Composable
fun AboutMeScreen(onBack: () -> Unit) {
    val vm = lotusViewModel { AboutMeViewModel(it) }
    val memories by vm.memories.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Memory?>(null) }
    var adding by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.about_me), onBack = onBack) {
            TextButton(onClick = { adding = true }) {
                Icon(LotusIcons.Plus, null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.about_me_add), modifier = Modifier.padding(start = 4.dp))
            }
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
            }
            if (memories.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.about_me_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Lotus.colors.inkFaint,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(memories, key = { it.id }) { m ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { editing = m }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(m.text, style = MaterialTheme.typography.bodyLarge)
                    if (m.source == Memory.SOURCE_ASSISTANT) {
                        Text(stringResource(R.string.about_me_from_baolian), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                    }
                }
                Hairline(Modifier.padding(start = 16.dp))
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
