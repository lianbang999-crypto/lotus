package org.foyue.lotus.feature.chat

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.data.ChatThread
import org.foyue.lotus.feature.reader.BookCover
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.Spot
import org.foyue.lotus.ui.lotus.LotusFigure
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberMenuPress
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.update.UpdateState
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

/** A place in a conversation the search found, and the words sought, to show where they are. */
internal data class FoundWords(val thread: String, val agent: Agent, val main: Boolean, val message: String, val words: String, val at: Long, val terms: List<String>)

/** Which row stands for what is open now: 蓮寶 on its own page, a book's one conversation, or a side chat. */
internal sealed interface Open {
    data object Lotus : Open
    data class Book(val agent: Agent, val thread: String?) : Open
    data class Side(val thread: String) : Open
    data object Elsewhere : Open
}

internal fun openOf(route: Route, books: Set<Agent>): Open = when {
    route is Route.Home -> Open.Lotus
    route is Route.Chat && route.agent in books -> Open.Book(route.agent, route.threadId)
    route is Route.Chat && route.threadId != null -> Open.Side(route.threadId)
    else -> Open.Elsewhere
}

private val citationMarks = Regex("\\s*\\[\\d{1,2}(?:\\s*[,，、]\\s*\\d{1,2})*]")

/** A conversation's last words on one quiet line: plain text, without the [1] marks that open sources in the conversation itself. */
internal fun panelLine(text: String?): String? =
    text?.let { AnswerFormat.plain(it).replace(citationMarks, "").replace('\n', ' ').trim() }?.takeIf { it.isNotEmpty() }

/** [words] with each of [terms] in it set apart, so a result shows where the words sought are. */
internal fun marked(words: String, terms: List<String>, style: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(words)
    terms.filter { it.isNotBlank() }.forEach { t ->
        var at = words.indexOf(t, ignoreCase = true)
        while (at >= 0) {
            addStyle(style, at, at + t.length)
            at = words.indexOf(t, at + t.length, ignoreCase = true)
        }
    }
}

/** A book that can be asked, as the panel lists it: its cover is its set's, and [thread] its one conversation, if begun. */
internal data class BookRow(val agent: Agent, val collection: String?, val thread: String?)

/** More books than this, and the rest wait behind one row. */
internal const val BOOKS_SHOWN = 5

/** The books the panel shows: all of them up to [BOOKS_SHOWN], or once [unfolded]; the one open now is always among them. */
internal fun shownBooks(all: List<BookRow>, unfolded: Boolean, open: Agent?): List<BookRow> {
    if (unfolded || all.size <= BOOKS_SHOWN) return all
    val first = all.take(BOOKS_SHOWN)
    val opened = all.firstOrNull { it.agent == open } ?: return first
    return if (opened in first) first else first.dropLast(1) + opened
}

class SidePanelViewModel(private val c: AppContainer) : ViewModel() {
    /** A newer version waits in 設定: a dot on its button says so, nothing more. */
    val updateWaiting: StateFlow<Boolean> = c.updates.state
        .map { it !is UpdateState.None }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val lines = c.database.chat().lastWords().map { list -> list.associate { it.threadId to it.text } }

    /** Cards still waiting for a yes, by conversation: the user's own unfinished changes, said on the row where they are. */
    val waiting: StateFlow<Map<String, Int>> = c.database.chat().callMessages()
        .combine(c.database.chat().answeredCalls()) { calls, answered -> waitingCards(calls, answered.toSet()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val mainThread: StateFlow<String> = c.settings.mainThread.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    /** What 蓮寶 last said or was told in the main conversation. */
    val lotusLine: StateFlow<String?> = combine(c.settings.mainThread, lines) { main, l -> panelLine(l[main]) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Every book agent there is: its conversation, open, is none of the panel's rows. */
    val books: StateFlow<Set<Agent>> = c.agents.all.map { all -> all.filter { it.service != null }.map { it.agent }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** The books that can be asked, in the registry's order, each with its one conversation once there is one. */
    internal val bookRows: StateFlow<List<BookRow>> = combine(c.agents.all, c.database.chat().threads()) { agents, all ->
        val asked = agents.filter { it.service != null }
        val own = bookThreads(all, asked.map { it.agent })
        asked.map { BookRow(it.agent, it.collections.firstOrNull(), own[it.agent]?.id) }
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
        val terms = c.script.variants(query.trim()).filter { it.isNotBlank() }.distinct().take(3)
        if (query.isBlank() || terms.isEmpty()) {
            _found.value = emptyList()
            return
        }
        val patterns = terms.map { t -> "%" + t.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%" }
        val (a, b, d) = (patterns + patterns.last() + patterns.last()).take(3)
        val dao = c.database.chat()
        val all = dao.threads().first().associateBy { it.id }
        val main = c.settings.mainThread.first()
        _found.value = dao.searchWords(a, b, d, FOUND_MOST).mapNotNull { m ->
            val t = all[m.threadId] ?: return@mapNotNull null
            FoundWords(t.id, Agent(t.agent), t.id == main, m.id, excerptAround(AnswerFormat.plain(m.text), terms), m.createdAt, terms)
        }
    }

    /** The message is sought once its conversation is open. */
    fun seek(thread: String, message: String) = c.chatJump.seek(thread, message)

    /** A whole conversation, gone from the phone; the main one or a book's begins again with the next word. */
    fun delete(id: String) {
        c.chat.stop(id)
        c.assistant.stop(id)
        viewModelScope.launch { c.database.chat().deleteThread(id) }
    }

    fun rename(id: String, title: String) {
        val name = title.trim().takeIf { it.isNotEmpty() } ?: return
        viewModelScope.launch { c.database.chat().rename(id, name) }
    }

    private companion object {
        const val FOUND_MOST = 50
    }
}

/**
 * The side panel, as in Muse but without the tabs the bar already holds: 蓮寶 on top, the one who is talked to, then the
 * books that can be asked, each a row with its cover (a list of bots, as Grok's; more than five fold behind 全部), the side
 * chats below, and a row at the foot with settings,
 * 關於我, a search over all the words and a new side chat. Nobody here calls for attention: no dots, no counts, no one online;
 * only a change of the user's own still waiting for a yes is said, in place of the last words.
 * [org.foyue.lotus.ui.LotusRoot] lays it under the page, which slides aside to show it.
 */
@Composable
fun SidePanel(
    current: Route,
    onTab: (Tab) -> Unit,
    onOpen: (threadId: String?, agent: Agent) -> Unit,
    onSettings: () -> Unit,
    onShop: () -> Unit,
    onAboutMe: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm = lotusViewModel { SidePanelViewModel(it) }
    val threads by vm.threads.collectAsStateWithLifecycle()
    val books by vm.books.collectAsStateWithLifecycle()
    val lotusLine by vm.lotusLine.collectAsStateWithLifecycle()
    val mainThread by vm.mainThread.collectAsStateWithLifecycle()
    val waiting by vm.waiting.collectAsStateWithLifecycle()
    val anyTalk by vm.anyTalk.collectAsStateWithLifecycle()
    val found by vm.found.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val titled = remember(threads, query) { sideChats(threads, "", query) }
    val open = remember(current, books) { openOf(current, books) }
    val bookRows by vm.bookRows.collectAsStateWithLifecycle()
    var allBooks by rememberSaveable { mutableStateOf(false) }
    val shown = remember(bookRows, allBooks, open) { shownBooks(bookRows, allBooks, (open as? Open.Book)?.agent) }
    // The search is a button until it is wanted.
    var searching by remember { mutableStateOf(false) }
    val endSearch = {
        searching = false
        query = ""
    }
    BackHandler(searching) { endSearch() }
    LaunchedEffect(anyTalk) { if (!anyTalk) endSearch() }
    LaunchedEffect(query) {
        delay(SEARCH_WAIT_MS)
        vm.search(query)
    }
    val waitingLine = @Composable { thread: String? -> thread?.let { waiting[it] }?.takeIf { it > 0 }?.let { stringResource(R.string.panel_status_pending, it) } }
    Column(
        modifier
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp),
    ) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (query.isBlank()) {
                item(key = "lotus") {
                    val main = mainThread.takeIf { it.isNotBlank() && lotusLine != null }
                    FriendRow(
                        stringResource(R.string.agent_lotus),
                        waitingLine(main),
                        selected = open == Open.Lotus,
                        onClick = { onTab(Tab.Home) },
                        onDelete = main?.let { id -> { vm.delete(id) } },
                        top = 8.dp,
                        face = { Slot { LotusFigure(null, Modifier.size(SLOT)) } },
                    )
                }
                // The books that can be asked, each its book from the shelf, as a list of bots: a tap goes on with its one
                // conversation. A name alone: no last words, no dots, and none of them speaks first.
                items(shown, key = { "book:" + it.agent.id }) { b ->
                    val name = b.agent.label()
                    FriendRow(
                        name,
                        line = null,
                        selected = (open as? Open.Book)?.agent == b.agent,
                        onClick = { onOpen(null, b.agent) },
                        onDelete = b.thread?.let { id -> { vm.delete(id) } },
                        face = {
                            Slot {
                                if (b.collection != null) BookCover(b.collection, name, Modifier.width(BOOK_IN_SLOT))
                                else Icon(LotusIcons.Book, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(22.dp))
                            }
                        },
                    )
                }
                if (shown.size < bookRows.size) {
                    item(key = "books-all") {
                        FriendRow(stringResource(R.string.panel_books_all), line = null, selected = false, onClick = { allBooks = true }, onDelete = null,
                            face = { Slot { Icon(LotusIcons.ChevronDown, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(20.dp)) } })
                    }
                }
                // Only a space before the side chats, and no line or heading.
                item(key = "gap") { Spacer(Modifier.height(16.dp)) }
                items(threads, key = { it.id }) { t ->
                    SideChatRow(
                        t,
                        waiting = waitingLine(t.id),
                        selected = open == Open.Side(t.id),
                        onOpen = { onOpen(t.id, Agent(t.agent)) },
                        onRename = { vm.rename(t.id, it) },
                        onDelete = { vm.delete(t.id) },
                    )
                }
            } else {
                items(titled, key = { it.id }) { t ->
                    SideChatRow(
                        t,
                        waiting = waitingLine(t.id),
                        selected = open == Open.Side(t.id),
                        onOpen = { onOpen(t.id, Agent(t.agent)) },
                        onRename = { vm.rename(t.id, it) },
                        onDelete = { vm.delete(t.id) },
                    )
                }
                items(found, key = { it.message }) { f ->
                    FoundRow(f) {
                        vm.seek(f.thread, f.message)
                        if (f.main) onTab(Tab.Home) else onOpen(f.thread, f.agent)
                    }
                }
                if (titled.isEmpty() && found.isEmpty()) {
                    item(key = "none") { Spot(stringResource(R.string.panel_side_none_found)) }
                }
            }
        }
        // As in Muse: settings, the search as a pill between, a new side chat. 關於我 is among the settings.
        // 商店 stands beside settings, a section of its own; it gives way while the search box is open.
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val updateWaiting by vm.updateWaiting.collectAsStateWithLifecycle()
            Box {
                RoundButton(LotusIcons.Settings, stringResource(R.string.settings_title), onSettings)
                if (updateWaiting) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(8.dp).clip(CircleShape).background(Lotus.colors.lotus))
            }
            if (!searching) {
                Spacer(Modifier.width(8.dp))
                RoundButton(LotusIcons.Bag, stringResource(R.string.shop_title), onShop)
            }
            val between = Modifier.weight(1f).padding(horizontal = 8.dp)
            when {
                searching -> SearchPill(query, onQuery = { query = it }, onClose = endSearch, modifier = between)
                anyTalk -> SearchButton(between) { searching = true }
                else -> Spacer(between)
            }
            RoundButton(LotusIcons.Compose, stringResource(R.string.panel_side_new)) { onOpen(null, Agent.Lotus) }
        }
    }
}

private const val SEARCH_WAIT_MS = 200L

/** Whoever is talked to stands in the same round place, so the names line up and a later agent with no book has one too. */
private val SLOT = 40.dp

/** A book stands whole in its place, never cut to the circle: its binding and slip are what make it a book. */
private val BOOK_IN_SLOT = 21.dp

@Composable
private fun Slot(content: @Composable () -> Unit) {
    Box(Modifier.size(SLOT).clip(CircleShape).background(Lotus.colors.quiet), contentAlignment = Alignment.Center) { content() }
}

/**
 * One who can be talked to: a figure or a book, the name, and the last thing said on one quiet line. A long press offers to
 * delete the whole conversation ([onDelete], asked twice), when there is one.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FriendRow(
    name: String,
    line: String?,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)?,
    top: Dp = 0.dp,
    /** Who it is, before the name, in a [Slot]. */
    face: (@Composable () -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val deleteLabel = stringResource(R.string.panel_conversation_delete)
    val press = rememberMenuPress()
    Box(Modifier.padding(top = top).then(if (onDelete != null) Modifier.menuPress(press) else Modifier)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (selected) Lotus.colors.accentSoft else Color.Transparent)
                .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onDelete?.let { { menu = true } })
                .semantics {
                    this.selected = selected
                    if (onDelete != null) customActions = listOf(CustomAccessibilityAction(deleteLabel) { confirm = true; true })
                }
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (face != null) Box(Modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) { face() }
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (line != null) {
                    Text(line, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        LotusMenu(expanded = menu, onDismissRequest = { menu = false }, press = press) {
            LotusMenuItem(text = { Text(deleteLabel, color = Lotus.colors.fault) }, onClick = { menu = false; confirm = true })
        }
    }
    if (confirm && onDelete != null) {
        DeleteDialog(
            title = stringResource(R.string.panel_conversation_delete_title, name),
            text = stringResource(R.string.panel_conversation_delete_text),
            onDelete = { confirm = false; onDelete() },
            onDismiss = { confirm = false },
        )
    }
}

/** A conversation's day, short: 11月5日, or with its year when not this one. */
@Composable
private fun dayOf(at: Long): String {
    val day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    return if (day.year == java.time.LocalDate.now().year) stringResource(R.string.journal_date, day.monthValue, day.dayOfMonth)
    else stringResource(R.string.chat_day_with_year, day.year, day.monthValue, day.dayOfMonth)
}

/** A place in a conversation holding the words sought: those words, set apart where they are, whose conversation it is and the day. */
@Composable
private fun FoundRow(f: FoundWords, onClick: () -> Unit) {
    val style = SpanStyle(fontWeight = FontWeight.Bold, color = Lotus.colors.ink)
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(marked(f.words, f.terms, style), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            (if (f.main) stringResource(R.string.panel_side_main) else f.agent.label()) + " · " + dayOf(f.at),
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.inkFaint,
        )
    }
}

/**
 * A side chat: its name and, quietly under it, whose it is when not 蓮寶's and its day (or a card still waiting for a yes).
 * A long press renames or deletes it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SideChatRow(t: ChatThread, waiting: String?, selected: Boolean, onOpen: () -> Unit, onRename: (String) -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val deleteLabel = stringResource(R.string.chat_delete)
    val renameLabel = stringResource(R.string.panel_rename)
    val press = rememberMenuPress()
    // As in Muse, a side chat is its name alone; only a change of the user's own still waiting says so under it.
    val line = waiting
    Box(Modifier.menuPress(press)) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (selected) Lotus.colors.accentSoft else Color.Transparent)
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true })
                .semantics {
                    this.selected = selected
                    customActions = listOf(
                        CustomAccessibilityAction(renameLabel) { renaming = true; true },
                        CustomAccessibilityAction(deleteLabel) { confirm = true; true },
                    )
                }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (line != null) Text(line, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        LotusMenu(expanded = menu, onDismissRequest = { menu = false }, press = press) {
            LotusMenuItem(renameLabel, LotusIcons.Pencil, onClick = { menu = false; renaming = true })
            LotusMenuItem(text = { Text(deleteLabel, color = Lotus.colors.fault) }, onClick = { menu = false; confirm = true })
        }
    }
    if (renaming) RenameDialog(t.title, onRename = { renaming = false; onRename(it) }, onDismiss = { renaming = false })
    if (confirm) {
        // A conversation is the user's own; it goes only when they say so twice.
        DeleteDialog(
            title = stringResource(R.string.panel_side_delete_title),
            text = stringResource(R.string.panel_side_delete_text, t.title),
            onDelete = { confirm = false; onDelete() },
            onDismiss = { confirm = false },
        )
    }
}

@Composable
private fun DeleteDialog(title: String, text: String, onDelete: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = Lotus.colors.fault) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun RenameDialog(title: String, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(title) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.panel_rename)) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(focus)) },
        confirmButton = { TextButton(onClick = { onRename(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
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

/** The search at rest: a quiet pill that says what it is, opening into the box on a tap (so opening the panel brings no keyboard). */
@Composable
private fun SearchButton(modifier: Modifier, onClick: () -> Unit) {
    val label = stringResource(R.string.panel_side_search)
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(LotusIcons.Search, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = Lotus.colors.inkFaint, maxLines = 1)
    }
}

@Composable
private fun SearchPill(query: String, onQuery: (String) -> Unit, onClose: () -> Unit, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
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
            modifier = Modifier.weight(1f).focusRequester(focus).semantics { this.contentDescription = hint },
            decorationBox = { inner ->
                if (query.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = Lotus.colors.inkFaint, maxLines = 1)
                inner()
            },
        )
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClose),
            contentAlignment = Alignment.Center,
        ) { Icon(LotusIcons.Close, stringResource(R.string.panel_side_clear), tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp)) }
    }
}
