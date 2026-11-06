package org.foyue.lotus.feature.chat

import kotlinx.coroutines.flow.map
import org.foyue.lotus.update.UpdateState
import org.foyue.lotus.ui.components.Spot
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.data.ChatThread
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.look
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The side chats: every thread but the main one, newest first, narrowed to titles holding [query]. */
fun sideChats(all: List<ChatThread>, main: String, query: String): List<ChatThread> {
    val q = query.trim()
    return all.filter { it.id != main && (q.isEmpty() || it.title.contains(q, ignoreCase = true)) }
}

class SidePanelViewModel(private val c: AppContainer) : ViewModel() {
    /** A newer version waits in 設定: a dot on its button says so, nothing more. */
    val updateWaiting: StateFlow<Boolean> = c.updates.state
        .map { it !is UpdateState.None }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val threads: StateFlow<List<ChatThread>> = combine(c.database.chat().threads(), c.settings.mainThread) { all, main ->
        sideChats(all, main, "")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun delete(id: String) {
        c.chat.stop(id)
        c.assistant.stop(id)
        viewModelScope.launch { c.database.chat().deleteThread(id) }
    }
}

/**
 * The side panel, as in Muse but without the tabs the bar already holds: the main conversation on top
 * (on a pale pill while in view), the side chats below, and a row at the foot with settings, a search over the side chats and a new side chat.
 * [org.foyue.lotus.ui.LotusRoot] lays it under the page, which slides aside to show it.
 */
@Composable
fun SidePanel(
    current: Tab,
    onTab: (Tab) -> Unit,
    onOpen: (threadId: String?, agent: Agent) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm = lotusViewModel { SidePanelViewModel(it) }
    val threads by vm.threads.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val shown = remember(threads, query) { sideChats(threads, "", query) }
    // With no side chat there is nothing to name or search.
    val any = threads.isNotEmpty()
    LaunchedEffect(any) { if (!any) query = "" }
    Column(
        modifier
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp),
    ) {
        Text(
            stringResource(R.string.panel_side_title),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(start = 12.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
        )
        // Only the main conversation: the other tabs are in the bar at the foot, not repeated here.
        // A line icon in the panel's list; the stickers belong to the bar.
        val on = current == Tab.Home
        NavRow(
            stringResource(R.string.panel_side_main),
            if (on) LotusIcons.ChatSelected else LotusIcons.Chat,
            selected = on,
            onClick = { onTab(Tab.Home) },
        )
        Hairline(Modifier.padding(vertical = 10.dp))
        if (any) SectionLabel(stringResource(R.string.chat_side_chats))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (shown.isEmpty()) {
                Spot(
                    if (query.isBlank()) R.drawable.spot_chats else R.drawable.spot_search,
                    stringResource(if (query.isBlank()) R.string.panel_side_empty else R.string.panel_side_none_found),
                )
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(shown, key = { it.id }) { t -> SideChatRow(t, onOpen = { onOpen(t.id, Agent(t.agent)) }, onDelete = { vm.delete(t.id) }) }
                }
            }
        }
        // As in Muse: settings, search, a new side chat.
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val updateWaiting by vm.updateWaiting.collectAsStateWithLifecycle()
            Box {
                RoundButton(LotusIcons.Settings, stringResource(R.string.settings_title), onSettings)
                if (updateWaiting) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(8.dp).clip(CircleShape).background(Lotus.colors.lotus))
            }
            if (any) SearchPill(query, onQuery = { query = it }, modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) else Spacer(Modifier.weight(1f))
            RoundButton(LotusIcons.Compose, stringResource(R.string.panel_side_new)) { onOpen(null, Agent.Lotus) }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = Lotus.colors.inkFaint,
        modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun NavRow(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SideChatRow(t: ChatThread, onOpen: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val dateFormat = remember { DateTimeFormatter.ofPattern("M月d日") }
    val deleteLabel = stringResource(R.string.chat_delete)
    Box {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(14.dp))
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true })
                .semantics { customActions = listOf(CustomAccessibilityAction(deleteLabel) { confirm = true; true }) }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                Agent(t.agent).label() + " · " + dateFormat.format(Instant.ofEpochMilli(t.updatedAt).atZone(ZoneId.systemDefault())),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
            )
        }
        DropdownMenu(shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp, tonalElevation = 0.dp, expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text(deleteLabel, color = Lotus.colors.fault) }, onClick = { menu = false; confirm = true })
        }
    }
    if (confirm) {
        // A conversation is the user's own; it goes only when they say so twice.
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.panel_side_delete_title)) },
            text = { Text(stringResource(R.string.panel_side_delete_text, t.title)) },
            confirmButton = { TextButton(onClick = { confirm = false; onDelete() }) { Text(stringResource(R.string.delete), color = Lotus.colors.fault) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { this.contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun SearchPill(query: String, onQuery: (String) -> Unit, modifier: Modifier) {
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(LotusIcons.Search, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        val hint = stringResource(R.string.panel_side_search)
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Lotus.colors.ink),
            cursorBrush = SolidColor(Lotus.colors.accent),
            modifier = Modifier.weight(1f).semantics { this.contentDescription = hint },
            decorationBox = { inner ->
                if (query.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = Lotus.colors.inkFaint, maxLines = 1)
                inner()
            },
        )
        if (query.isNotEmpty()) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button) { onQuery("") },
                contentAlignment = Alignment.Center,
            ) { Icon(LotusIcons.Close, stringResource(R.string.panel_side_clear), tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp)) }
        }
    }
}
