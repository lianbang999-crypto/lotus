package org.foyue.lotus.feature.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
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
 * The 蓮寶 tab's side panel, as in Muse: the main chat on top, the side chats below, and a row
 * at the foot with settings, a search over the side chats and a new side chat. It slides in from
 * the left over the whole screen; a tap outside, a swipe back or the back key closes it.
 */
@Composable
fun SidePanel(onDismiss: () -> Unit, onOpen: (threadId: String?, agent: Agent) -> Unit, onSettings: () -> Unit) {
    val vm = lotusViewModel { SidePanelViewModel(it) }
    val threads by vm.threads.collectAsStateWithLifecycle()
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    // What to do once the panel has slid away: nothing, or open what was tapped.
    var then by remember { mutableStateOf<(() -> Unit)?>(null) }
    val close = { after: () -> Unit -> then = after; shown.targetState = false }
    LaunchedEffect(shown.isIdle, shown.currentState) {
        if (shown.isIdle && !shown.currentState && !shown.targetState) {
            onDismiss()
            then?.invoke()
        }
    }

    Dialog(
        onDismissRequest = { close {} },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // The panel brings its own shade, which fades with it.
        // and keeps the status bar's icons readable on the light page.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val light = Lotus.colors.ground.luminance() > 0.5f
        SideEffect {
            window?.let { w ->
                w.setDimAmount(0f)
                WindowCompat.getInsetsController(w, w.decorView).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
        }
        Box(Modifier.fillMaxSize()) {
            AnimatedVisibility(shown, enter = fadeIn(tween(250)), exit = fadeOut(tween(200))) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.32f))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close {} },
                )
            }
            AnimatedVisibility(
                shown,
                enter = slideInHorizontally(tween(250)) { -it },
                exit = slideOutHorizontally(tween(200)) { -it },
            ) {
                val width = (LocalConfiguration.current.screenWidthDp * 0.84f).dp.coerceAtMost(360.dp)
                Panel(
                    threads = threads,
                    modifier = Modifier.width(width),
                    onMain = { close {} },
                    onOpen = { id, agent -> close { onOpen(id, agent) } },
                    onSettings = { close(onSettings) },
                    onDelete = vm::delete,
                )
            }
        }
    }
}

@Composable
private fun Panel(
    threads: List<ChatThread>,
    modifier: Modifier,
    onMain: () -> Unit,
    onOpen: (String?, Agent) -> Unit,
    onSettings: () -> Unit,
    onDelete: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(threads, query) { sideChats(threads, "", query) }
    Column(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp))
            .background(Lotus.colors.ground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp),
    ) {
        Text(
            stringResource(R.string.panel_side_title),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(start = 12.dp, top = 20.dp, bottom = 12.dp).semantics { heading() },
        )
        NavRow(stringResource(R.string.panel_side_main), LotusIcons.Lotus, selected = true, onClick = onMain)
        Hairline(Modifier.padding(vertical = 10.dp))
        Text(
            stringResource(R.string.chat_side_chats),
            style = MaterialTheme.typography.labelLarge,
            color = Lotus.colors.inkFaint,
            modifier = Modifier.padding(start = 12.dp, bottom = 4.dp).semantics { heading() },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (shown.isEmpty()) {
                Text(
                    stringResource(if (query.isBlank()) R.string.panel_side_empty else R.string.panel_side_none_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Lotus.colors.inkFaint,
                    modifier = Modifier.padding(12.dp),
                )
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(shown, key = { it.id }) { t -> SideChatRow(t, onOpen = { onOpen(t.id, Agent(t.agent)) }, onDelete = { onDelete(t.id) }) }
                }
            }
        }
        // As in Muse: settings, search, a new side chat.
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.Outlined.Settings, stringResource(R.string.settings_title), onSettings)
            SearchPill(query, onQuery = { query = it }, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            RoundButton(LotusIcons.Compose, stringResource(R.string.panel_side_new)) { onOpen(null, Agent.Lotus) }
        }
    }
}

@Composable
private fun NavRow(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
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
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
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
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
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
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(20.dp))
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
            ) { Icon(Icons.Outlined.Close, stringResource(R.string.panel_side_clear), tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp)) }
        }
    }
}
