package org.foyue.lotus.feature.chat

import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import org.foyue.lotus.ask.AgentInfo
import org.foyue.lotus.feature.reader.BookCover
import org.foyue.lotus.ui.components.LotusMood
import org.foyue.lotus.ui.lotus.LotusFigure
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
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
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberMenuPress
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

/** Each book agent's one conversation: the thread last touched with it, from [all], newest first. Older ones stay among the side chats. */
internal fun bookThreads(all: List<ChatThread>, books: List<Agent>): Map<Agent, ChatThread> =
    books.mapNotNull { agent -> all.firstOrNull { it.agent == agent.id }?.let { agent to it } }.toMap()

/** One book agent as the panel lists it: like a friend, with its name and the last thing said, and nothing to say it wants attention. */
internal data class BookRow(val info: AgentInfo, val thread: String?, val line: String?)

/** A place in a conversation the search found. */
internal data class FoundWords(val thread: String, val agent: Agent, val main: Boolean, val message: String, val words: String, val at: Long)

private fun lineOf(text: String?) = text?.let { AnswerFormat.plain(it).replace('\n', ' ').trim() }?.takeIf { it.isNotEmpty() }

class SidePanelViewModel(private val c: AppContainer) : ViewModel() {
    /** A newer version waits in 設定: a dot on its button says so, nothing more. */
    val updateWaiting: StateFlow<Boolean> = c.updates.state
        .map { it !is UpdateState.None }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val lines = c.database.chat().lastWords().map { list -> list.associate { it.threadId to it.text } }

    val mainThread: StateFlow<String> = c.settings.mainThread.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    /** What 蓮寶 last said or was told in the main conversation. */
    val lotusLine: StateFlow<String?> = combine(c.settings.mainThread, lines) { main, l -> lineOf(l[main]) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Every book agent there is, whether or not it has been asked yet. */
    internal val books: StateFlow<List<BookRow>> = combine(c.database.chat().threads(), c.agents.all, lines) { all, agents, l ->
        val scripture = agents.filter { it.service != null }
        val latest = bookThreads(all, scripture.map { it.agent })
        scripture.map { info -> latest[info.agent].let { t -> BookRow(info, t?.id, t?.let { lineOf(l[it.id]) }) } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val threads: StateFlow<List<ChatThread>> = combine(c.database.chat().threads(), c.settings.mainThread, c.agents.all) { all, main, agents ->
        val booksOwn = bookThreads(all, agents.filter { it.service != null }.map { it.agent }).values.map { it.id }.toSet()
        sideChats(all, main, "").filter { it.id !in booksOwn }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Whether anything has been said anywhere, and so whether there is anything to search. */
    val anyTalk: StateFlow<Boolean> = c.database.chat().threads().map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _found = MutableStateFlow<List<FoundWords>>(emptyList())
    internal val found: StateFlow<List<FoundWords>> = _found.asStateFlow()

    /** Every conversation's words, on the phone, in either script. */
    suspend fun search(query: String) {
        if (query.isBlank()) {
            _found.value = emptyList()
            return
        }
        val terms = c.script.variants(query.trim()).filter { it.isNotBlank() }.distinct().take(3)
        val patterns = terms.map { t -> "%" + t.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%" }
        if (patterns.isEmpty()) return
        val (a, b, d) = (patterns + patterns.last() + patterns.last()).take(3)
        val dao = c.database.chat()
        val all = dao.threads().first().associateBy { it.id }
        val main = c.settings.mainThread.first()
        _found.value = dao.searchWords(a, b, d, FOUND_MOST).mapNotNull { m ->
            val t = all[m.threadId] ?: return@mapNotNull null
            FoundWords(t.id, Agent(t.agent), t.id == main, m.id, excerptAround(AnswerFormat.plain(m.text), terms), m.createdAt)
        }
    }

    /** The message is sought once its conversation is open. */
    fun seek(thread: String, message: String) = c.chatJump.seek(thread, message)

    fun delete(id: String) {
        c.chat.stop(id)
        c.assistant.stop(id)
        viewModelScope.launch { c.database.chat().deleteThread(id) }
    }

    private companion object {
        const val FOUND_MOST = 50
    }
}

/**
 * The side panel, as in Muse but without the tabs the bar already holds: who there is to talk to on top, like a list of friends
 * (蓮寶, then a book for each book agent, its title on its slip), the side chats below, and a row at the foot with settings,
 * a search over all the words and a new side chat. Nobody here calls for attention: no dots, no counts, no one online.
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
    val books by vm.books.collectAsStateWithLifecycle()
    val lotusLine by vm.lotusLine.collectAsStateWithLifecycle()
    val anyTalk by vm.anyTalk.collectAsStateWithLifecycle()
    val found by vm.found.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val titled = remember(threads, query) { sideChats(threads, "", query) }
    LaunchedEffect(anyTalk) { if (!anyTalk) query = "" }
    LaunchedEffect(query) {
        delay(SEARCH_WAIT_MS)
        vm.search(query)
    }
    Column(
        modifier
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp),
    ) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (query.isBlank()) {
                item(key = "lotus") {
                    val on = current == Tab.Home
                    FriendRow(stringResource(R.string.agent_lotus), lotusLine, selected = on, onClick = { onTab(Tab.Home) }, top = 8.dp) {
                        LotusFigure(LotusMood.Idle, Modifier.size(56.dp))
                    }
                }
                items(books, key = { it.info.agent.id }) { b ->
                    val name = b.info.agent.label()
                    FriendRow(name, b.thread?.let { b.line }, selected = false, onClick = { onOpen(b.thread, b.info.agent) }) {
                        // A book agent's face is its book, its name on the slip.
                        BookCover(b.info.collections.firstOrNull().orEmpty(), name, Modifier.width(40.dp))
                    }
                }
                item(key = "rule") { Hairline(Modifier.padding(vertical = 10.dp)) }
                if (threads.isEmpty()) {
                    item(key = "empty") { Spot(R.drawable.spot_chats, stringResource(R.string.panel_side_empty)) }
                } else {
                    item(key = "label") { SectionLabel(stringResource(R.string.chat_side_chats)) }
                    items(threads, key = { it.id }) { t -> SideChatRow(t, onOpen = { onOpen(t.id, Agent(t.agent)) }, onDelete = { vm.delete(t.id) }) }
                }
            } else {
                items(titled, key = { it.id }) { t -> SideChatRow(t, onOpen = { onOpen(t.id, Agent(t.agent)) }, onDelete = { vm.delete(t.id) }) }
                items(found, key = { it.message }) { f ->
                    FoundRow(f) {
                        vm.seek(f.thread, f.message)
                        if (f.main) onTab(Tab.Home) else onOpen(f.thread, f.agent)
                    }
                }
                if (titled.isEmpty() && found.isEmpty()) {
                    item(key = "none") { Spot(R.drawable.spot_search, stringResource(R.string.panel_side_none_found)) }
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
            if (anyTalk) SearchPill(query, onQuery = { query = it }, modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) else Spacer(Modifier.weight(1f))
            RoundButton(LotusIcons.Compose, stringResource(R.string.panel_side_new)) { onOpen(null, Agent.Lotus) }
        }
    }
}

private const val SEARCH_WAIT_MS = 200L

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = Lotus.colors.inkFaint,
        modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** One who can be talked to: a figure or a book, the name, and the last thing said on one quiet line. */
@Composable
private fun FriendRow(name: String, line: String?, selected: Boolean, onClick: () -> Unit, top: Dp = 0.dp, face: @Composable () -> Unit) {
    Row(
        Modifier
            .padding(top = top)
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(56.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) { face() }
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (line != null) {
                Text(line, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A place in a conversation holding the words sought: those words, whose conversation it is and the day. */
@Composable
private fun FoundRow(f: FoundWords, onClick: () -> Unit) {
    val dateFormat = remember { DateTimeFormatter.ofPattern("M月d日") }
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(f.words, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            (if (f.main) stringResource(R.string.panel_side_main) else f.agent.label()) + " · " + dateFormat.format(Instant.ofEpochMilli(f.at).atZone(ZoneId.systemDefault())),
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.inkFaint,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SideChatRow(t: ChatThread, onOpen: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val dateFormat = remember { DateTimeFormatter.ofPattern("M月d日") }
    val deleteLabel = stringResource(R.string.chat_delete)
    val press = rememberMenuPress()
    Box(Modifier.menuPress(press)) {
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
        LotusMenu(expanded = menu, onDismissRequest = { menu = false }, press = press) {
            LotusMenuItem(text = { Text(deleteLabel, color = Lotus.colors.fault) }, onClick = { menu = false; confirm = true })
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
