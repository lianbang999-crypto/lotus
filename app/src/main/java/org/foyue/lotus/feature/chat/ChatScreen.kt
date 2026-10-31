package org.foyue.lotus.feature.chat

import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.combinedClickable
import org.foyue.lotus.core.Listener
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.components.Spot
import androidx.annotation.DrawableRes
import android.content.ClipData
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.feature.journal.Occurrence
import org.foyue.lotus.feature.journal.dayTitle
import org.foyue.lotus.feature.journal.clock
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import java.time.Instant
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.ask.Citation
import org.foyue.lotus.ask.Quote
import org.foyue.lotus.assistant.AssistantDraft
import org.foyue.lotus.assistant.Quota
import org.foyue.lotus.assistant.RecordTools
import org.foyue.lotus.data.MessageStatus
import org.foyue.lotus.ui.components.FloatingCircle
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.Tip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.rotate
import androidx.compose.runtime.DisposableEffect
import org.foyue.lotus.ui.components.TabTopBar
import org.foyue.lotus.ui.components.rememberVoiceInput
import org.foyue.lotus.ui.components.drawLeftRule
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.text
import org.foyue.lotus.ui.components.AnswerEnd
import org.foyue.lotus.ui.components.LotusAvatar
import org.foyue.lotus.ui.components.LotusMood
import org.foyue.lotus.ui.components.rememberLotusMood
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

@Composable
fun ChatScreen(
    threadId: String?,
    agent: Agent,
    quote: Quote?,
    shared: String? = null,
    onBack: () -> Unit,
    onOpenSource: (articleId: String, paragraph: Int?) -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onOpenDay: (String) -> Unit = {},
    onEditDraft: (AssistantDraft) -> Unit = {},
    onAboutMe: () -> Unit = {},
    /** Open 蓮寶's panel on arrival: its avatar was tapped on another tab. */
    openPanel: Boolean = false,
    onPanelOpened: () -> Unit = {},
    main: Boolean = false,
    startAtTop: Boolean = false,
    headerItems: Int = 0,
    /** For the main conversation's welcome: the bar's four pages, named and opened from it. */
    onTab: ((Tab) -> Unit)? = null,
    /** Turned on once, after the lotus birth: the page scrolls down to the welcome. */
    revealWelcome: Boolean = false,
    header: (LazyListScope.(mood: LotusMood, openPanel: () -> Unit) -> Unit)? = null,
) {
    // [main]: the 蓮寶 tab itself, one long conversation (Muse's main chat). [header] puts the
    // page's own items ([headerItems] of them) above the messages; they scroll away as the talk goes on.
    val vm = lotusViewModel(key = if (main) "chat-main" else "chat-$threadId-${agent.id}-${quote?.articleId}-${quote?.paragraph}") {
        ChatViewModel(it, threadId, agent, quote, main)
    }
    val messages by vm.messages.collectAsStateWithLifecycle()
    val currentAgent by vm.agent.collectAsStateWithLifecycle()
    val pendingQuote by vm.quote.collectAsStateWithLifecycle()
    val pendingItem by vm.item.collectAsStateWithLifecycle()
    // The 「＋」's picker: one of the user's passages, or one of their journal items, to show 蓮寶.
    var picking by rememberSaveable { mutableStateOf<Pick?>(null) }
    val quotaNotice by vm.quotaNotice.collectAsStateWithLifecycle()
    val thread by vm.thread.collectAsStateWithLifecycle()
    val speaking by vm.speaking.collectAsStateWithLifecycle()
    // Reading aloud ends when the conversation is left.
    DisposableEffect(vm) { onDispose { vm.stopReading() } }
    // Text from another app starts the input, quoted, for the user to ask about.
    var draft by rememberSaveable { mutableStateOf(shared?.let { "「$it」\n" } ?: "") }
    // Replying to a message quotes it at the start of the input and brings up the keyboard.
    var focusKey by remember { mutableStateOf(0) }
    val reply = { quoted: String -> draft = quoted + draft; focusKey += 1 }
    var follow by remember { mutableStateOf(false) }
    var openCitation by remember { mutableStateOf<Citation?>(null) }
    var panel by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openPanel) {
        if (openPanel) {
            panel = true
            onPanelOpened()
        }
    }
    val categories by vm.categories.collectAsStateWithLifecycle()
    val upcoming by vm.upcoming.collectAsStateWithLifecycle()
    val streaming = messages.any { it.status == MessageStatus.Streaming }
    val defaultQuestion = stringResource(R.string.chat_quote_default_question)
    // A tapped choice is sent as the user's own words.
    val choose = { option: String -> follow = true; vm.send(option, defaultQuestion) }
    val calls = messages.flatMap { it.calls }
    val pendingCalls = calls.count { it.state == CallState.Pending }
    val lastAnswer by rememberUpdatedState(messages.lastOrNull { !it.fromUser })
    val mood = rememberLotusMood(
        pendingCalls,
        working = streaming || calls.any { it.state == CallState.Running },
        // Changes the user confirmed and that are now in the journal.
        written = calls.count { it.state == CallState.Done && it.preview != null },
    ) {
        when (lastAnswer?.status) {
            MessageStatus.Done -> AnswerEnd.Done
            MessageStatus.Failed -> AnswerEnd.Failed
            MessageStatus.Stopped -> AnswerEnd.Stopped
            else -> null
        }
    }
    // Speaking instead of typing: a tap on the microphone listens inside the app, the words coming
    // into the box as they are heard (the phone's dialog only where it cannot); a long press is the
    // voice conversation, which takes the box's place until it ends.
    val context = LocalContext.current
    val listener = remember { Listener(context) }
    DisposableEffect(listener) { onDispose { listener.cancel() } }
    val microphone = rememberMicrophone()
    val systemVoice = rememberVoiceInput { spoken -> draft = if (draft.isBlank()) spoken else draft + spoken }
    var dictating by remember { mutableStateOf(false) }
    var dictatedFrom by remember { mutableStateOf("") }
    var talking by remember { mutableStateOf(false) }
    val dictate: (() -> Unit)? = if (listener.available) ({
        // A second tap: what was heard stays in the box; with nothing heard yet it simply stops.
        if (dictating) {
            if (draft == dictatedFrom) { listener.cancel(); dictating = false } else listener.stop()
        } else microphone {
            val before = draft
            dictatedFrom = before
            dictating = true
            listener.listen { h ->
                when (h) {
                    is Listener.Heard.Partial -> draft = before + h.text
                    is Listener.Heard.Final -> { draft = before + h.text; dictating = false }
                    Listener.Heard.Failed -> { draft = before; dictating = false; systemVoice?.invoke() }
                }
            }
        }
    }) else systemVoice
    val talk: (() -> Unit)? = if (listener.available) ({ microphone { talking = true } }) else null
    val editCall = { call: CallUi -> thread?.let { t -> call.preview?.let { onEditDraft(AssistantDraft(t, call.id, it)) } }; Unit }

    CompositionLocalProvider(LocalCategories provides categories) {
        Column(Modifier.fillMaxSize().background(Lotus.colors.ground).imePadding()) {
            val list = rememberLazyListState()
            // Where the messages begin in the list, after the page's own items.
            val first = if (main) headerItems else 0
            if (main) {
                // The big 蓮寶 at the top of the page scrolls away; then a small one appears in the bar.
                val collapsed by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
                TabTopBar(
                    mood = mood,
                    lotusShown = collapsed,
                    overlay = true,
                    pending = pendingCalls,
                    // Thinking shows in the answer itself; the bar speaks only of what waits for a yes.
                    status = if (pendingCalls > 0) stringResource(R.string.panel_status_pending, pendingCalls) else null,
                    onLotus = { panel = true },
                    action = {
                        FloatingCircle(onClick = onSettings) {
                            Icon(LotusIcons.Settings, stringResource(R.string.settings_title), modifier = Modifier.size(22.dp))
                        }
                    },
                )
            } else {
                ChatTopBar(
                    agent = currentAgent,
                    onBack = onBack,
                    onHistory = onHistory,
                    pending = pendingCalls,
                    mood = mood,
                    onAvatar = if (currentAgent == Agent.Lotus) ({ panel = true }) else null,
                )
            }

            // Whether the newest words stay in view: the reader leaves the end only by scrolling up
            // themself, and comes back by scrolling down to it. A card or a longer answer appearing
            // below never counts as leaving. The main page opened at its top is not at the end.
            var stick by remember { mutableStateOf(!(main && startAtTop)) }
            LaunchedEffect(list) {
                snapshotFlow { list.isScrollInProgress to list.canScrollForward }
                    .collect { (moving, more) -> if (moving) stick = !more }
            }
            // Text, a card or its state changing: anything that makes the last message grow.
            val growth = messages.lastOrNull()?.let { m -> m.text.length to m.calls.map { it.state } }
            // After the user sends, follow the answer even from the top of the page.
            LaunchedEffect(messages.size, growth) {
                if (messages.isNotEmpty() && (follow || stick || list.layoutInfo.totalItemsCount <= 2)) {
                    toEnd(list, first + messages.lastIndex)
                    stick = true
                    follow = false
                }
            }
            // The main conversation opens on today's page the first time each day, else on the latest words.
            var placed by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(messages.isNotEmpty()) {
                if (main && !placed && messages.isNotEmpty()) {
                    placed = true
                    if (!startAtTop) toEnd(list, first + messages.lastIndex)
                }
            }
            LaunchedEffect(revealWelcome) {
                if (revealWelcome && main && messages.isEmpty()) list.animateScrollToItem(first)
            }
            val scope = rememberCoroutineScope()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (!main && messages.isEmpty()) {
                    // Inside a Box: the plain AnimatedVisibility, not the Column one.
                    androidx.compose.animation.AnimatedVisibility(draft.isEmpty(), enter = fadeIn(tween(250)), exit = fadeOut(tween(150))) {
                        EmptyChat(currentAgent, onSuggest = { draft = it })
                    }
                } else {
                    val zone = LocalAppContainer.current.time.now().zone
                    LazyColumn(
                        state = list,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        header?.invoke(this, mood) { panel = true }
                        if (main && messages.isEmpty() && draft.isEmpty()) {
                            item(key = "suggestions") {
                                if (onTab != null) Welcome(onTab, onSuggest = { draft = it })
                                else Suggestions(currentAgent, onSuggest = { draft = it })
                            }
                        }
                        itemsIndexed(messages, key = { _, m -> m.id }) { i, m ->
                            // What the user said next answers any choices in this message.
                            val next = if (m.fromUser) null else messages.subList(i + 1, messages.size).firstOrNull { it.fromUser }?.text
                            if (m.fromUser) {
                                // After hours of quiet, or on a new day, the talk shows when it began again.
                                Column {
                                    if (opensTalk(messages.getOrNull(i - 1)?.at, m.at, zone)) TimeLine(m.at)
                                    UserMessage(m, onReply = reply)
                                }
                            } else AnswerMessage(
                                m = m,
                                agent = currentAgent,
                                onCite = { n -> openCitation = m.citations.firstOrNull { it.n == n } },
                                onRetry = { vm.retry(m.id) },
                                onSettings = onSettings,
                                onRespond = vm::respond,
                                onAcceptAll = vm::acceptAll,
                                onOpenDay = onOpenDay,
                                onEdit = editCall,
                                onReply = reply,
                                answered = next,
                                onChoose = if (next == null && !streaming) choose else null,
                                speaking = speaking == m.id,
                                onReadAloud = { vm.readAloud(m) },
                                onSaveNote = { done -> vm.saveNote(m, done) },
                            )
                        }
                    }
                    // Reading back through a conversation: a way down to the newest without losing the place by accident.
                    val behind by remember { derivedStateOf { list.canScrollForward } }
                    if (behind && !stick && messages.isNotEmpty()) {
                        // Centred above the input, as in Muse; the same white circle as the bar's, not a tinted FAB.
                        FloatingCircle(
                            onClick = { scope.launch { stick = true; list.animateScrollToItem(first + messages.lastIndex); toEnd(list, first + messages.lastIndex) } },
                            modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                        ) { Icon(LotusIcons.ChevronDown, stringResource(R.string.chat_to_latest), tint = Lotus.colors.ink, modifier = Modifier.size(22.dp)) }
                    }
                }
            }

            // After each answer, see how much of today's allowance is left.
            LaunchedEffect(streaming) { if (!streaming) vm.refreshQuota() }
            quotaNotice?.let { q -> QuotaNotice(q, onSettings = onSettings, onDismiss = vm::dismissQuotaNotice) }

            if (talking) {
                VoiceBar(
                    listener = listener,
                    speaker = LocalAppContainer.current.speaker,
                    mood = mood,
                    messages = messages,
                    streaming = streaming,
                    onSay = { said -> follow = true; vm.send(said, defaultQuestion) },
                    onStopAnswer = vm::stop,
                    onEnd = { talking = false },
                )
            } else Composer(
                draft = draft,
                onDraft = { draft = it },
                quote = pendingQuote,
                onClearQuote = vm::clearQuote,
                item = pendingItem,
                onClearItem = vm::clearItem,
                streaming = streaming,
                onSend = {
                    follow = true
                    vm.send(draft, defaultQuestion)
                    draft = ""
                },
                onStop = vm::stop,
                // The 蓮寶 tab is a page to look at first; the keyboard waits for a tap.
                autoFocus = !main && threadId == null && quote == null,
                focusKey = focusKey,
                onVoice = dictate,
                listening = dictating,
                onTalk = talk,
                // As in Muse, 「＋」 is for showing 蓮寶 something; a thing to keep is simply said.
                onShow = if (currentAgent == Agent.Lotus) { pick -> picking = pick } else null,
            )
        }

        when (picking) {
            Pick.Passage -> {
                val passages by vm.passages.collectAsStateWithLifecycle()
                PickSheet(
                    title = stringResource(R.string.chat_show_passage),
                    empty = stringResource(R.string.chat_show_passage_empty),
                    rows = passages.map { n -> PickRow(n.id, n.refQuote.orEmpty(), n.refTitle.orEmpty(), reading = true) { vm.showPassage(n) } },
                    onDismiss = { picking = null },
                    art = R.drawable.spot_marks,
                )
            }
            Pick.Item -> {
                val items by vm.items.collectAsStateWithLifecycle()
                PickSheet(
                    title = stringResource(R.string.chat_show_item),
                    empty = stringResource(R.string.chat_show_item_empty),
                    rows = items.map { o -> PickRow(o.item.id, itemTitle(o), itemWhen(o)) { vm.showItem(o) } },
                    onDismiss = { picking = null },
                )
            }
            null -> Unit
        }

        if (panel) {
            LotusPanel(
                calls = calls,
                upcoming = upcoming,
                working = streaming || calls.any { it.state == CallState.Running },
                onRespond = vm::respond,
                onAcceptAll = vm::acceptAll,
                onStop = vm::stop,
                onEdit = { panel = false; editCall(it) },
                onOpenDay = { panel = false; onOpenDay(it) },
                onAboutMe = { panel = false; onAboutMe() },
                onDismiss = { panel = false },
            )
        }
    }

    openCitation?.let { c ->
        CitationSheet(c, onOpen = { id, p -> openCitation = null; onOpenSource(id, p) }, onDismiss = { openCitation = null })
    }
}

/**
 * Floating back and history buttons around the agent's avatar, with its name
 * below. A badge counts changes waiting for the user; tapping 蓮寶 opens the panel.
 */
@Composable
private fun ChatTopBar(
    agent: Agent,
    onBack: () -> Unit,
    onHistory: () -> Unit,
    pending: Int,
    mood: LotusMood,
    onAvatar: (() -> Unit)?,
) {
    Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        FloatingCircle(onClick = onBack, Modifier.align(Alignment.TopStart)) {
            Icon(LotusIcons.ArrowLeft, stringResource(R.string.back), modifier = Modifier.size(22.dp))
        }
        Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            val panelLabel = if (pending > 0) stringResource(R.string.panel_open_pending, pending) else stringResource(R.string.panel_open)
            Box {
                // Only 蓮寶 has a face; a book agent shows its book.
                if (agent == Agent.Lotus) {
                    LotusAvatar(
                        mood = mood,
                        disc = true,
                        modifier = Modifier
                            .size(48.dp)
                            .shadow(3.dp, CircleShape)
                            .clip(CircleShape)
                            .then(
                                if (onAvatar != null) Modifier.clickable(onClick = onAvatar).semantics { contentDescription = panelLabel } else Modifier,
                            ),
                    )
                } else {
                    Box(
                        Modifier.size(48.dp).shadow(3.dp, CircleShape).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(LotusIcons.Book, null, modifier = Modifier.size(24.dp))
                    }
                }
                if (pending > 0) {
                    Text(
                        pending.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = Lotus.colors.paper,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 4.dp, y = (-2).dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Lotus.colors.accent)
                            .wrapContentHeight(),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                agent.label(),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .shadow(2.dp, CircleShape)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .heightIn(min = 28.dp)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
            // One quiet line under the name when something waits for a yes; thinking shows in the answer.
            val status = if (pending > 0) stringResource(R.string.panel_status_pending, pending) else null
            AnimatedContent(status, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) }, label = "status") { s ->
                if (s != null) {
                    Text(
                        s,
                        style = MaterialTheme.typography.labelMedium,
                        color = Lotus.colors.inkFaint,
                        modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }
        FloatingCircle(onClick = onHistory, Modifier.align(Alignment.TopEnd)) {
            Icon(LotusIcons.History, stringResource(R.string.chat_history), modifier = Modifier.size(22.dp))
        }
    }
}

/** One quiet line above the input when today's free allowance is nearly or wholly used. */
@Composable
private fun QuotaNotice(quota: Quota, onSettings: () -> Unit, onDismiss: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (quota.usedUp) stringResource(R.string.quota_used_up) else pluralStringResource(R.plurals.quota_left, quota.left, quota.left),
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.inkSoft,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onSettings) { Text(stringResource(R.string.quota_own_key), color = Lotus.colors.accent) }
        IconButton(onClick = onDismiss) {
            Icon(LotusIcons.Close, stringResource(R.string.quota_dismiss), tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun EmptyChat(agent: Agent, onSuggest: (String) -> Unit) {
    // As in Muse, an empty conversation is nearly empty: the agent is already at the top.
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom,
    ) {
        Text(agent.hint(), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint, textAlign = TextAlign.Center)
        Spacer(Modifier.size(16.dp))
        Suggestions(agent, onSuggest)
    }
}

/** A few questions to start with, each put into the input with a tap. */
@Composable
internal fun Suggestions(agent: Agent, onSuggest: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val suggestions = if (agent == Agent.Lotus) {
            listOf(R.string.chat_suggest_lotus_1, R.string.chat_suggest_lotus_2, R.string.chat_suggest_lotus_3)
        } else {
            listOf(R.string.chat_suggest_1, R.string.chat_suggest_2, R.string.chat_suggest_3)
        }
        suggestions.forEach { res ->
            val s = stringResource(res)
            Text(
                s,
                style = MaterialTheme.typography.bodyMedium,
                color = Lotus.colors.inkSoft,
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, Lotus.colors.hairline, RoundedCornerShape(18.dp))
                    .clickable { onSuggest(s) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun UserMessage(m: MessageUi, onReply: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        m.quote?.let { q ->
            Text(
                "《${q.title}》" + q.text.replace('\n', ' ').take(60) + "…",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = ReadingFont,
                color = Lotus.colors.inkFaint,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 300.dp).padding(bottom = 4.dp).drawLeftRule(Lotus.colors.accent).padding(start = 8.dp),
            )
        }
        MessageActions(enabled = m.text.isNotBlank(), plain = { m.text }, shared = { m.text }, onReply = onReply) {
            Text(
                m.text,
                style = MaterialTheme.typography.bodyLarge,
                color = Lotus.colors.paper,
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    // The user's words in ink, as Muse tints them, so the two sides never blur.
                    .clip(RoundedCornerShape(22.dp))
                    .background(Lotus.colors.accent)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

/** A quiet centred line of when the talk began again: 今天 21:19, 昨天 08:05, 10月29日 週四 21:19. */
@Composable
private fun TimeLine(at: Long) {
    val now = LocalAppContainer.current.time.now()
    val t = Instant.ofEpochMilli(at).atZone(now.zone)
    val hm = clock(t.hour * 60 + t.minute)
    val text = when (t.toLocalDate()) {
        now.toLocalDate() -> stringResource(R.string.chat_time_today, hm)
        now.toLocalDate().minusDays(1) -> stringResource(R.string.chat_time_yesterday, hm)
        else -> "${dayTitle(t.toLocalDate())} $hm"
    }
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = Lotus.colors.inkFaint,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
    )
}

@Composable
private fun AnswerMessage(
    m: MessageUi,
    agent: Agent,
    onCite: (Int) -> Unit,
    onRetry: () -> Unit,
    onSettings: () -> Unit,
    onRespond: (callId: String, accept: Boolean) -> Unit,
    onAcceptAll: () -> Unit,
    onOpenDay: (String) -> Unit,
    onEdit: (CallUi) -> Unit,
    onReply: (String) -> Unit,
    answered: String?,
    onChoose: ((String) -> Unit)?,
    speaking: Boolean,
    onReadAloud: () -> Unit,
    onSaveNote: (onSaved: () -> Unit) -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    // No name over an answer, as in Muse: who is speaking is the one at the top of the page.
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val style = TextStyle(fontFamily = ReadingFont, fontSize = 17.sp, lineHeight = 29.sp, color = Lotus.colors.ink)
        val choices = m.calls.filter { it.name == RecordTools.CHOICES }
        val thinking = m.text.isEmpty() && m.status == MessageStatus.Streaming
        // As in Muse: the words, and the choices that answer them, in one grey bubble.
        if (thinking || m.text.isNotEmpty() || choices.isNotEmpty()) AnswerBubble {
            if (thinking) {
                Thinking(agent.thinking())
            } else if (m.text.isNotEmpty()) {
                // Shared outside the app, an answer says who gave it and that it may be wrong.
                val from = stringResource(R.string.chat_shared_from, agent.label())
                MessageActions(
                    enabled = m.status != MessageStatus.Streaming,
                    plain = { AnswerFormat.plain(m.text, m.citations) },
                    shared = { AnswerFormat.plain(m.text, m.citations) + "\n\n" + from },
                    onReply = onReply,
                ) {
                    AnswerText(m.text, style, Lotus.colors.accent, onCite, citations = m.citations)
                }
            }
            choices.forEach { call -> ChoiceCard(call, showQuestion = m.text.isBlank(), answered = answered, onChoose = onChoose) }
        }
        // What was looked up, and the cards asking for a yes, below the bubble on their own.
        m.calls.filter { it.name != RecordTools.CHOICES }.forEach { call ->
            ToolCard(call, onRespond = { accept -> onRespond(call.id, accept) }, onOpenDay = onOpenDay, onEdit = { onEdit(call) })
        }
        // Several things said at once: one yes for all of them, as in 蓮寶's panel.
        val pending = m.calls.count { it.state == CallState.Pending }
        if (pending >= 2) {
            FilledTonalButton(onClick = onAcceptAll) { Text(stringResource(R.string.panel_accept_all, pending)) }
        }

        // In 蓮寶's tool rounds the sources belong to the final answer, not to every step.
        if (m.citations.isNotEmpty() && (agent != Agent.Lotus || (m.calls.isEmpty() && m.text.isNotEmpty()))) SourcesRow(m.citations, onCite)
        if (m.faithful == false) Caption(stringResource(R.string.chat_unfaithful), Lotus.colors.fault)

        when (m.status) {
            MessageStatus.Failed -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Caption(m.failureText?.takeIf { m.failure == AskFailure.Kind.RateLimited } ?: stringResource(m.failure.messageRes(agent)), Lotus.colors.fault)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Out of today's allowance, asking again will not help; a key of one's own will.
                    val toSettings = m.failure == AskFailure.Kind.NeedsKey || m.failure == AskFailure.Kind.Unauthorized ||
                        (m.failure == AskFailure.Kind.RateLimited && agent == Agent.Lotus)
                    if (toSettings) {
                        FilledTonalButton(onClick = onSettings) { Text(stringResource(R.string.chat_go_settings)) }
                    } else {
                        FilledTonalButton(onClick = onRetry) {
                            Icon(LotusIcons.Refresh, null, Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(stringResource(R.string.chat_retry))
                        }
                    }
                }
            }
            MessageStatus.Stopped -> Row(verticalAlignment = Alignment.CenterVertically) {
                Caption(stringResource(R.string.chat_stopped), Lotus.colors.inkFaint)
                TipIconButton(LotusIcons.Refresh, stringResource(R.string.chat_retry), onRetry, tint = Lotus.colors.inkSoft)
            }
            MessageStatus.Done -> if (m.text.isNotBlank() && m.calls.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                AnswerAction(LotusIcons.Copy, stringResource(R.string.copy)) {
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("answer", AnswerFormat.plain(m.text, m.citations)))) }
                }
                AnswerAction(
                    if (speaking) LotusIcons.StopFilled else LotusIcons.Volume,
                    stringResource(if (speaking) R.string.chat_stop_reading else R.string.chat_read_aloud),
                    onClick = onReadAloud,
                )
                // An answer from the books can be kept as a reading note, linked to its passage.
                if (m.citations.isNotEmpty()) {
                    var saved by rememberSaveable(m.id) { mutableStateOf(false) }
                    AnswerAction(
                        if (saved) LotusIcons.Check else LotusIcons.Bookmark,
                        stringResource(if (saved) R.string.chat_note_saved else R.string.chat_save_note),
                        enabled = !saved,
                    ) { onSaveNote { saved = true } }
                }
                Text(
                    stringResource(if (agent == Agent.Lotus) R.string.chat_disclaimer_lotus else R.string.chat_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    modifier = Modifier.weight(1f),
                )
            }
            MessageStatus.Streaming -> Unit
        }
    }
}

/** An answer's bubble, as in Muse: light grey, round, leaving a little room on the right. */
@Composable
private fun AnswerBubble(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .padding(end = 28.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun Caption(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}

@Composable
private fun Thinking(label: String) {
    val t = rememberInfiniteTransition(label = "thinking")
    val a by t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "alpha")
    Text(label, style = MaterialTheme.typography.bodyLarge, color = Lotus.colors.inkSoft, modifier = Modifier.alpha(a))
}

/** A small icon under an answer that names itself on a long press. */
@Composable
private fun AnswerAction(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Tip(label) {
        IconButton(onClick = onClick, enabled = enabled) {
            Icon(icon, label, tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp))
        }
    }
}

/** 「依 N 篇原文」: the articles an answer rests on, folded until asked for. */
@Composable
private fun SourcesRow(citations: List<Citation>, onCite: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    // Several passages often come from one article; list each article once.
    val articles = citations.distinctBy { it.articleId ?: it.title }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = stringResource(if (open) R.string.chat_sources_hide else R.string.chat_sources_show)) { open = !open }
                .heightIn(min = 48.dp)
                .padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Scripture and web pages are counted apart: a web page is not 原文.
            val pages = articles.count { it.url != null }
            Text(
                listOfNotNull(
                    (articles.size - pages).takeIf { it > 0 }?.let { stringResource(R.string.chat_sources_count, it) },
                    pages.takeIf { it > 0 }?.let { stringResource(R.string.chat_sources_web, it) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = Lotus.colors.inkFaint,
            )
            Icon(
                LotusIcons.ChevronDown,
                null,
                tint = Lotus.colors.inkFaint,
                modifier = Modifier.padding(start = 2.dp).size(16.dp).rotate(if (open) 180f else 0f),
            )
        }
        if (open) articles.forEach { c ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .clickable { onCite(c.n) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${c.n}", style = MaterialTheme.typography.labelMedium, color = Lotus.colors.accent, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.title, style = MaterialTheme.typography.bodyMedium, fontFamily = if (c.url == null) ReadingFont else null, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(c.bookTitle, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Composer(
    draft: String,
    onDraft: (String) -> Unit,
    quote: Quote?,
    onClearQuote: () -> Unit,
    item: Occurrence?,
    onClearItem: () -> Unit,
    streaming: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    autoFocus: Boolean,
    focusKey: Int,
    onVoice: (() -> Unit)?,
    onShow: ((Pick) -> Unit)?,
    listening: Boolean = false,
    onTalk: (() -> Unit)? = null,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (autoFocus) focus.requestFocus() }
    val keyboard = LocalSoftwareKeyboardController.current
    // The field may still hold focus with the keyboard put away; bring the keyboard back too.
    LaunchedEffect(focusKey) { if (focusKey > 0) { focus.requestFocus(); keyboard?.show() } }
    // A grey pill lying flat on the page, as in Muse.
    val shape = RoundedCornerShape(28.dp)
    Column(
        Modifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .navigationBarsPadding()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(start = if (onShow != null) 6.dp else 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    ) {
        quote?.let { q ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                Icon(LotusIcons.Quote, null, tint = Lotus.colors.accent, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.chat_quote_about) + "：" + q.text.replace('\n', ' '),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = ReadingFont,
                    color = Lotus.colors.inkSoft,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                )
                IconButton(onClick = onClearQuote, modifier = Modifier.size(32.dp)) {
                    Icon(LotusIcons.Close, stringResource(R.string.close), tint = Lotus.colors.inkFaint, modifier = Modifier.size(16.dp))
                }
            }
        }
        item?.let { o ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp, bottom = 6.dp)) {
                Icon(LotusIcons.Calendar, null, tint = Lotus.colors.accent, modifier = Modifier.size(18.dp))
                Text(
                    itemTitle(o) + " · " + itemWhen(o),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                )
                IconButton(onClick = onClearItem, modifier = Modifier.size(32.dp)) {
                    Icon(LotusIcons.Close, stringResource(R.string.close), tint = Lotus.colors.inkFaint, modifier = Modifier.size(16.dp))
                }
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            // Muse keeps its 「＋」 on the left of the input, for showing the assistant something.
            if (onShow != null) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(44.dp)) {
                        Icon(LotusIcons.Plus, stringResource(R.string.chat_show), tint = Lotus.colors.inkSoft)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chat_show_passage_short)) },
                            leadingIcon = { Icon(LotusIcons.Book, null) },
                            onClick = { menu = false; onShow(Pick.Passage) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chat_show_item_short)) },
                            leadingIcon = { Icon(LotusIcons.Calendar, null) },
                            onClick = { menu = false; onShow(Pick.Item) },
                        )
                    }
                }
            }
            // Text put in from outside (a suggestion, voice, another app) lands with the caret after it.
            var field by remember { mutableStateOf(TextFieldValue(draft, TextRange(draft.length))) }
            LaunchedEffect(draft) {
                if (draft != field.text) field = TextFieldValue(draft, TextRange(draft.length))
            }
            BasicTextField(
                value = field,
                onValueChange = { field = it; onDraft(it.text) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Lotus.colors.ink),
                cursorBrush = SolidColor(Lotus.colors.accent),
                maxLines = 6,
                modifier = Modifier.weight(1f).heightIn(min = 40.dp).padding(vertical = 8.dp).focusRequester(focus),
                decorationBox = { inner ->
                    if (draft.isEmpty()) Text(stringResource(if (listening) R.string.voice_listening else R.string.chat_input_hint), color = Lotus.colors.inkFaint, style = MaterialTheme.typography.bodyLarge)
                    inner()
                },
            )
            val canSend = draft.isNotBlank() || quote != null || item != null
            // One place on the right, as in Muse: the microphone while there is nothing to send,
            // the send arrow once there is, the stop square while 蓮寶 answers.
            if (listening && onVoice != null) {
                // Listening: the microphone stands out, and a tap says the words are done.
                IconButton(onClick = onVoice, modifier = Modifier.size(44.dp).clip(CircleShape).background(Lotus.colors.accent)) {
                    Icon(LotusIcons.Microphone, stringResource(R.string.voice_stop_listening), tint = Lotus.colors.paper)
                }
            } else if (!streaming && !canSend && onVoice != null) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .combinedClickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.voice_input),
                            onLongClickLabel = onTalk?.let { stringResource(R.string.voice_talk) },
                            onLongClick = onTalk,
                            onClick = onVoice,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(LotusIcons.Microphone, stringResource(R.string.voice_input), tint = Lotus.colors.inkSoft)
                }
            } else {
                Box(
                    Modifier
                        .padding(start = 8.dp)
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (streaming || canSend) Lotus.colors.accent else Lotus.colors.accentSoft)
                        .clickable(enabled = streaming || canSend, role = Role.Button) { if (streaming) onStop() else onSend() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (streaming) LotusIcons.StopFilled else LotusIcons.ArrowUp,
                        contentDescription = stringResource(if (streaming) R.string.chat_stop else R.string.chat_send),
                        tint = if (streaming || canSend) Lotus.colors.paper else Lotus.colors.inkFaint,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CitationSheet(c: Citation, onOpen: (String, Int?) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (c.url != null) {
                WebSource(c)
                return@Column
            }
            Text("[${c.n}] ${c.title}", style = MaterialTheme.typography.titleMedium, fontFamily = ReadingFont)
            Text(c.bookTitle, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            Text(
                c.excerpt,
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = ReadingFont,
                color = Lotus.colors.inkSoft,
                modifier = Modifier.drawLeftRule(Lotus.colors.accent).padding(start = 12.dp),
            )
            val status = when {
                c.articleId == null -> R.string.chat_source_missing
                c.exact -> R.string.chat_source_located
                else -> R.string.chat_source_article_only
            }
            Text(stringResource(status), style = MaterialTheme.typography.bodySmall, color = if (c.exact) Lotus.colors.good else Lotus.colors.inkFaint)
            if (c.articleId != null) {
                FilledTonalButton(onClick = { onOpen(c.articleId, c.paragraph) }) {
                    Icon(LotusIcons.ExternalLink, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.chat_open_source))
                }
            }
        }
    }
}

/** What the composer's 「＋」 can show 蓮寶. */
enum class Pick { Passage, Item }

private class PickRow(val key: String, val title: String, val detail: String, val reading: Boolean = false, val onPick: () -> Unit)

/** A short list to choose one thing from; choosing closes it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickSheet(title: String, empty: String, rows: List<PickRow>, onDismiss: () -> Unit, @DrawableRes art: Int? = null) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        if (rows.isEmpty()) {
            if (art != null) Spot(art, empty)
            else Text(empty, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint, modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp))
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            items(rows, key = { it.key }) { r ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { r.onPick(); onDismiss() }
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                ) {
                    Text(
                        if (r.reading) LocalScript.current(r.title) else r.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontFamily = if (r.reading) ReadingFont else null,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (r.detail.isNotBlank()) Text(r.detail, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1)
                }
            }
        }
    }
}

private fun itemTitle(o: Occurrence): String = o.item.title.ifBlank { o.item.body.lineSequence().firstOrNull().orEmpty() }

@Composable
private fun itemWhen(o: Occurrence): String = dayTitle(o.day) + (o.item.time?.let { " " + clock(it) } ?: "")

/** A web page 蓮寶 searched: its site and summary in plain type, said to be unchecked, opened in the browser. */
@Composable
private fun WebSource(c: Citation) {
    val uri = LocalUriHandler.current
    Text("[${c.n}] ${c.title}", style = MaterialTheme.typography.titleMedium)
    Text(c.bookTitle, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    if (c.excerpt.isNotBlank()) Text(c.excerpt, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
    Text(stringResource(R.string.chat_source_web), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    FilledTonalButton(onClick = { runCatching { uri.openUri(c.url!!) } }) {
        Icon(LotusIcons.ExternalLink, null, Modifier.size(18.dp))
        Spacer(Modifier.size(8.dp))
        Text(stringResource(R.string.chat_open_web))
    }
}

/** The agent's name, as its registry entry gives it. */
@Composable
fun Agent.label(): String = LocalAppContainer.current.agents.of(this).name.text()

@Composable
private fun Agent.hint(): String = LocalAppContainer.current.agents.of(this).hint.text()

@Composable
private fun Agent.thinking(): String = LocalAppContainer.current.agents.of(this).thinking.text()

private fun AskFailure.Kind?.messageRes(agent: Agent): Int = when (this) {
    AskFailure.Kind.NeedsKey -> if (agent == Agent.Lotus) R.string.chat_err_needs_model_key else R.string.chat_err_needs_key
    AskFailure.Kind.Unauthorized -> R.string.chat_err_unauthorized
    AskFailure.Kind.RateLimited -> R.string.chat_err_rate
    AskFailure.Kind.Unavailable -> R.string.chat_err_unavailable
    AskFailure.Kind.Network -> R.string.chat_err_network
    AskFailure.Kind.Protocol, null -> R.string.chat_err_protocol
}

/** As far into the last item as there is to scroll; the list stops at its end. */
private const val END = Int.MAX_VALUE / 2

/** The end of the conversation in view: the bottom of its last message, not only its top. */
private suspend fun toEnd(list: LazyListState, last: Int) = list.scrollToItem(last, END)
