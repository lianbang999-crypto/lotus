package org.foyue.lotus.feature.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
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
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.data.ChatThread
import org.foyue.lotus.ui.components.Message
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class ChatHistoryViewModel(private val c: AppContainer) : ViewModel() {
    val threads: StateFlow<List<ChatThread>> =
        c.database.chat().threads().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun delete(id: String) {
        c.chat.stop(id)
        c.assistant.stop(id)
        viewModelScope.launch { c.database.chat().deleteThread(id) }
    }
}

@Composable
fun ChatHistoryScreen(onOpen: (threadId: String?, agent: Agent) -> Unit, onBack: () -> Unit) {
    val vm = lotusViewModel { ChatHistoryViewModel(it) }
    val threads by vm.threads.collectAsStateWithLifecycle()
    val dateFormat = remember { DateTimeFormatter.ofPattern("M月d日 HH:mm") }

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.chat_history), onBack = onBack) {
            IconButton(onClick = { onOpen(null, Agent.Baolian) }) {
                Icon(Icons.Outlined.Add, stringResource(R.string.chat_new))
            }
        }
        if (threads.isEmpty()) {
            Message(stringResource(R.string.chat_empty_history))
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(threads, key = { it.id }) { t ->
                    var menu by remember { mutableStateOf(false) }
                    val agent = Agent.of(t.agent)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(t.id, agent) }
                            .padding(start = 20.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                stringResource(agent.nameRes()) + " · " +
                                    dateFormat.format(Instant.ofEpochMilli(t.updatedAt).atZone(ZoneId.systemDefault())),
                                style = MaterialTheme.typography.bodySmall,
                                color = Lotus.colors.inkFaint,
                            )
                        }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, null, tint = Lotus.colors.inkFaint) }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.chat_delete), color = Lotus.colors.fault) },
                                    onClick = { menu = false; vm.delete(t.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
