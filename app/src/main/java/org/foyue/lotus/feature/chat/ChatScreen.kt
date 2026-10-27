package org.foyue.lotus.feature.chat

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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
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
    onOpenThread: (threadId: String?, agent: Agent) -> Unit = { _, _ -> },
    /** The composer's 「＋」: add a to-do, event, diary or sticker without asking. */
    onAdd: (() -> Unit)? = null,
    main: Boolean = false,
    startAtTop: Boolean = false,
    headerItems: Int = 0,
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
    val quotaNotice by vm.quotaNotice.collectAsStateWithLifecycle()
    val thread by vm.thread.collectAsStateWithLifecycle()
    // Text from another app starts the input, quoted, for the user to ask about.
    var draft by rememberSaveable { mutableStateOf(shared?.let { "「$it」\n" } ?: "") }
    // Replying to a message quotes it at the start of the input and brings up the keyboard.
    var focusKey by remember { mutableStateOf(0) }
    val reply = { quoted: String -> draft = quoted + draft; focusKey += 1 }
    var follow by remember { mutableStateOf(false) }
    var openCitation by remember { mutableStateOf<Citation?>(null) }
    var panel by rememberSaveable { mutableStateOf(false) }
    var sidePanel by rememberSaveable { mutableStateOf(false) }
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
    val voice = rememberVoiceInput { spoken -> draft = if (draft.isBlank()) spoken else draft + spoken }
    val editCall = { call: CallUi -> thread?.let { t -> call.preview?.let { onEditDraft(AssistantDraft(t, call.id, it)) } }; Unit }

    CompositionLocalProvider(LocalCategories provides categories) {
        Column(Modifier.fillMaxSize().background(Lotus.colors.ground).imePadding()) {
            val list = rememberLazyListState()
            // Where the messages begin in the list, after the page's own items.
            val first = if (main) headerItems else 0
            if (main) {
                // The big 蓮寶 at the top of the page scrolls away; then a small one appears in the bar.
                val collapsed by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
                MainTopBar(
                    collapsed = collapsed,
                    pending = pendingCalls,
                    working = streaming,
                    mood = mood,
                    // In the main chat the side chats live in a side panel, as in Muse.
                    onSidePanel = { sidePanel = true },
                    onSettings = onSettings,
                    onAvatar = { panel = true },
                )
            } else {
                ChatTopBar(
                    agent = currentAgent,
                    canSwitch = thread == null,
                    onSwitch = vm::chooseAgent,
                    onBack = onBack,
                    onHistory = onHistory,
                    pending = pendingCalls,
                    working = streaming,
                    mood = mood,
                    onAvatar = if (currentAgent == Agent.Lotus) ({ panel = true }) else null,
                )
            }

            // After the user sends, follow the answer even from the top of the page.
            LaunchedEffect(messages.size, messages.lastOrNull()?.text?.length) {
                // Follow the newest text only while the reader is already at the bottom.
                if (messages.isNotEmpty() && (follow || !list.canScrollForward || list.layoutInfo.totalItemsCount <= 2)) {
                    list.scrollToItem(first + messages.lastIndex)
                    follow = false
                }
            }
            // The main conversation opens on today's page the first time each day, else on the latest words.
            var placed by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(messages.isNotEmpty()) {
                if (main && !placed && messages.isNotEmpty()) {
                    placed = true
                    if (!startAtTop) list.scrollToItem(first + messages.lastIndex)
                }
            }
            val scope = rememberCoroutineScope()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (!main && messages.isEmpty()) {
                    // Inside a Box: the plain AnimatedVisibility, not the Column one.
                    androidx.compose.animation.AnimatedVisibility(draft.isEmpty(), enter = fadeIn(tween(250)), exit = fadeOut(tween(150))) {
                        EmptyChat(currentAgent, onSuggest = { draft = it })
                    }
                } else {
                    LazyColumn(
                        state = list,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        header?.invoke(this, mood) { panel = true }
                        if (main && messages.isEmpty() && draft.isEmpty()) {
                            item(key = "suggestions") { Suggestions(currentAgent, onSuggest = { draft = it }) }
                        }
                        itemsIndexed(messages, key = { _, m -> m.id }) { i, m ->
                            // What the user said next answers any choices in this message.
                            val next = if (m.fromUser) null else messages.subList(i + 1, messages.size).firstOrNull { it.fromUser }?.text
                            if (m.fromUser) UserMessage(m, onReply = reply) else AnswerMessage(
                                m = m,
                                agent = currentAgent,
                                // One header per run of answers, not one per tool round.
                                showHeader = i == 0 || messages[i - 1].fromUser,
                                onCite = { n -> openCitation = m.citations.firstOrNull { it.n == n } },
                                onRetry = { vm.retry(m.id) },
                                onSettings = onSettings,
                                onRespond = vm::respond,
                                onOpenDay = onOpenDay,
                                onEdit = editCall,
                                onReply = reply,
                                answered = next,
                                onChoose = if (next == null && !streaming) choose else null,
                            )
                        }
                    }
                    // Reading back through a conversation: a way down to the newest without losing the place by accident.
                    val behind by remember { derivedStateOf { list.canScrollForward } }
                    if (behind && messages.isNotEmpty()) {
                        SmallFloatingActionButton(
                            onClick = { scope.launch { list.animateScrollToItem(first + messages.lastIndex) } },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = Lotus.colors.inkSoft,
                            // Centred above the input, as in Muse.
                            modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                        ) { Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.chat_to_latest)) }
                    }
                }
            }

            // After each answer, see how much of today's allowance is left.
            LaunchedEffect(streaming) { if (!streaming) vm.refreshQuota() }
            quotaNotice?.let { q -> QuotaNotice(q, onSettings = onSettings, onDismiss = vm::dismissQuotaNotice) }

            Composer(
                draft = draft,
                onDraft = { draft = it },
                quote = pendingQuote,
                onClearQuote = vm::clearQuote,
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
                onVoice = voice,
                onAdd = onAdd,
            )
        }

        if (sidePanel) {
            SidePanel(onDismiss = { sidePanel = false }, onOpen = onOpenThread, onSettings = onSettings)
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
 * The 蓮寶 tab's bar: the side panel on the left, settings on the right. While the page's big
 * 蓮寶 is in view the middle stays empty; once it scrolls away a small one takes its place
 * (Muse's collapsing avatar), and opens the panel when tapped. What 蓮寶 is doing shows below.
 */
@Composable
private fun MainTopBar(
    collapsed: Boolean,
    pending: Int,
    working: Boolean,
    mood: LotusMood,
    onSidePanel: () -> Unit,
    onSettings: () -> Unit,
    onAvatar: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        FloatingCircle(onClick = onSidePanel, Modifier.align(Alignment.TopStart)) {
            Icon(LotusIcons.Menu, stringResource(R.string.panel_side_open), modifier = Modifier.size(22.dp))
        }
        Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.animation.AnimatedVisibility(collapsed, enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
                val panelLabel = if (pending > 0) stringResource(R.string.panel_open_pending, pending) else stringResource(R.string.panel_open)
                LotusAvatar(
                    mood = mood,
                    disc = true,
                    modifier = Modifier
                        .size(48.dp)
                        .shadow(3.dp, CircleShape)
                        .clip(CircleShape)
                        .clickable(onClick = onAvatar)
                        .semantics { contentDescription = panelLabel },
                )
            }
            val status = when {
                pending > 0 -> stringResource(R.string.panel_status_pending, pending)
                working -> stringResource(R.string.chat_thinking_lotus)
                else -> null
            }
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
        FloatingCircle(onClick = onSettings, Modifier.align(Alignment.TopEnd)) {
            Icon(Icons.Outlined.Settings, stringResource(R.string.settings_title), modifier = Modifier.size(22.dp))
        }
    }
}

/**
 * Floating back and history buttons around the agent's avatar, with its name
 * below. A badge counts changes waiting for the user; tapping 蓮寶 opens the panel.
 */
@Composable
private fun ChatTopBar(
    agent: Agent,
    canSwitch: Boolean,
    onSwitch: (Agent) -> Unit,
    onBack: () -> Unit,
    onHistory: () -> Unit,
    pending: Int,
    working: Boolean,
    mood: LotusMood,
    onAvatar: (() -> Unit)?,
) {
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        FloatingCircle(onClick = onBack, Modifier.align(Alignment.TopStart)) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), modifier = Modifier.size(22.dp))
        }
        Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            val panelLabel = if (pending > 0) stringResource(R.string.panel_open_pending, pending) else stringResource(R.string.panel_open)
            Box {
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
            Box {
                Row(
                    Modifier
                        .shadow(2.dp, CircleShape)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(enabled = canSwitch) { menu = true }
                        .heightIn(min = 28.dp)
                        .padding(horizontal = 12.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(agent.label(), style = MaterialTheme.typography.labelLarge)
                    if (canSwitch) Icon(Icons.Outlined.ExpandMore, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(16.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    val agents by LocalAppContainer.current.agents.all.collectAsStateWithLifecycle()
                    agents.map { it.agent }.forEach { a ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(a.label())
                                    Text(a.hint(), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                                }
                            },
                            onClick = { onSwitch(a); menu = false },
                        )
                    }
                }
            }
            // One quiet line under the name: what the agent is doing now, as in Muse.
            val status = when {
                pending > 0 -> stringResource(R.string.panel_status_pending, pending)
                working -> agent.thinking()
                else -> null
            }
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
            Icon(Icons.Outlined.Close, stringResource(R.string.quota_dismiss), tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp))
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
private fun Suggestions(agent: Agent, onSuggest: (String) -> Unit) {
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
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                    .background(Lotus.colors.accentSoft)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun AnswerMessage(
    m: MessageUi,
    agent: Agent,
    showHeader: Boolean,
    onCite: (Int) -> Unit,
    onRetry: () -> Unit,
    onSettings: () -> Unit,
    onRespond: (callId: String, accept: Boolean) -> Unit,
    onOpenDay: (String) -> Unit,
    onEdit: (CallUi) -> Unit,
    onReply: (String) -> Unit,
    answered: String?,
    onChoose: ((String) -> Unit)?,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showHeader) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.lotus_idle), null, Modifier.size(26.dp))
                Spacer(Modifier.size(6.dp))
                Text(agent.label(), style = MaterialTheme.typography.labelLarge, color = Lotus.colors.inkFaint)
            }
        }
        val style = TextStyle(fontFamily = ReadingFont, fontSize = 17.sp, lineHeight = 29.sp, color = Lotus.colors.ink)
        if (m.text.isEmpty() && m.status == MessageStatus.Streaming) {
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
                AnswerText(m.text, style, Lotus.colors.accent, onCite)
            }
        }
        m.calls.forEach { call ->
            if (call.name == RecordTools.CHOICES) {
                ChoiceCard(call, showQuestion = m.text.isBlank(), answered = answered, onChoose = onChoose)
            } else {
                ToolCard(call, onRespond = { accept -> onRespond(call.id, accept) }, onOpenDay = onOpenDay, onEdit = { onEdit(call) })
            }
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
                            Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(stringResource(R.string.chat_retry))
                        }
                    }
                }
            }
            MessageStatus.Stopped -> Row(verticalAlignment = Alignment.CenterVertically) {
                Caption(stringResource(R.string.chat_stopped), Lotus.colors.inkFaint)
                TextButton(onClick = onRetry) { Text(stringResource(R.string.chat_retry)) }
            }
            MessageStatus.Done -> if (m.text.isNotBlank() && m.calls.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("answer", AnswerFormat.plain(m.text, m.citations)))) }
                }) { Icon(Icons.Outlined.ContentCopy, stringResource(R.string.copy), tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp)) }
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

@Composable
private fun SourcesRow(citations: List<Citation>, onCite: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.chat_sources), style = MaterialTheme.typography.labelMedium, color = Lotus.colors.inkFaint)
        // Several passages often come from one article; list each article once.
        citations.distinctBy { it.articleId ?: it.title }.forEach { c ->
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
                    Text(c.title, style = MaterialTheme.typography.bodyMedium, fontFamily = ReadingFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    streaming: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    autoFocus: Boolean,
    focusKey: Int,
    onVoice: (() -> Unit)?,
    onAdd: (() -> Unit)?,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (autoFocus) focus.requestFocus() }
    val keyboard = LocalSoftwareKeyboardController.current
    // The field may still hold focus with the keyboard put away; bring the keyboard back too.
    LaunchedEffect(focusKey) { if (focusKey > 0) { focus.requestFocus(); keyboard?.show() } }
    val shape = RoundedCornerShape(28.dp)
    Column(
        Modifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .navigationBarsPadding()
            .shadow(6.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = if (onAdd != null) 6.dp else 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    ) {
        quote?.let { q ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                Icon(Icons.Outlined.FormatQuote, null, tint = Lotus.colors.accent, modifier = Modifier.size(18.dp))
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
                    Icon(Icons.Outlined.Close, stringResource(R.string.close), tint = Lotus.colors.inkFaint, modifier = Modifier.size(16.dp))
                }
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            // Muse keeps its 「＋」 on the left of the input; ours adds to the journal.
            if (onAdd != null) {
                IconButton(onClick = onAdd, modifier = Modifier.size(44.dp)) {
                    Icon(LotusIcons.Plus, stringResource(R.string.quick_add), tint = Lotus.colors.inkSoft)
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
                    if (draft.isEmpty()) Text(stringResource(R.string.chat_input_hint), color = Lotus.colors.inkFaint, style = MaterialTheme.typography.bodyLarge)
                    inner()
                },
            )
            val canSend = draft.isNotBlank() || quote != null
            // One place on the right, as in Muse: the microphone while there is nothing to send,
            // the send arrow once there is, the stop square while 蓮寶 answers.
            if (!streaming && !canSend && onVoice != null) {
                IconButton(onClick = onVoice, modifier = Modifier.size(44.dp)) {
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
                        if (streaming) Icons.Outlined.Stop else LotusIcons.ArrowUp,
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
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.chat_open_source))
                }
            }
        }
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
