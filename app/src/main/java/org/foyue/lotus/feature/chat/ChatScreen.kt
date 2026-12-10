package org.foyue.lotus.feature.chat

import org.foyue.lotus.ui.theme.ground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.foyue.lotus.ui.components.HoldToTalk
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.first
import org.foyue.lotus.assistant.Attachment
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import org.foyue.lotus.core.FastDays
import org.foyue.lotus.core.HolyDays
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.feature.home.isPractice
import org.foyue.lotus.core.Clip
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.core.ScriptDisplay
import org.foyue.lotus.feature.journal.dayTitle
import org.foyue.lotus.feature.journal.clock
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberMenuPress
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import java.time.Instant
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.ui.nav.OnTabReselected
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.nav.glideTo
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.layout.layout
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.LocalDate
import org.foyue.lotus.core.dates
import org.foyue.lotus.ui.components.LotusFigureButton
import org.foyue.lotus.ui.lotus.LotusFrom
import org.foyue.lotus.ui.lotus.flightOf
import org.foyue.lotus.ui.lotus.LotusAt
import org.foyue.lotus.ui.lotus.LotusFlight
import org.foyue.lotus.ui.lotus.LotusHeroHeight
import org.foyue.lotus.ui.lotus.LotusHeroWidth
import org.foyue.lotus.ui.components.LotusSlotAbove
import org.foyue.lotus.ui.components.LotusSlotBelow
import org.foyue.lotus.ui.components.LotusSlotSize
import org.foyue.lotus.ui.components.TabBarHeight
import org.foyue.lotus.ui.components.TabBarSide
import org.foyue.lotus.ui.components.TabBarTop
import org.foyue.lotus.ui.components.lotusSlot
import org.foyue.lotus.ui.components.fadeBelow
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import java.time.YearMonth
import org.foyue.lotus.feature.reader.BookCover
import org.foyue.lotus.R
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.ask.Citation
import org.foyue.lotus.ask.Quote
import org.foyue.lotus.assistant.AssistantDraft
import org.foyue.lotus.assistant.OpenPage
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
import org.foyue.lotus.core.caretAfter
import org.foyue.lotus.ui.components.Dictation
import org.foyue.lotus.ui.components.rememberDictation
import org.foyue.lotus.ui.components.LocalShell
import org.foyue.lotus.ui.components.rememberMicrophone
import org.foyue.lotus.ui.components.drawLeftRule
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.text
import org.foyue.lotus.ui.components.AnswerEnd
import org.foyue.lotus.ui.components.LotusAvatar
import org.foyue.lotus.ui.components.LotusMood
import org.foyue.lotus.ui.components.rememberLotusMood
import org.foyue.lotus.ui.components.rememberLotusMoment
import org.foyue.lotus.ui.components.moodWith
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
    /** 下載經書: a source from a book not on the phone is checked once it is downloaded. */
    onLibrary: () -> Unit = {},
    onSettings: () -> Unit,
    /** 商店: where credits are bought, for the one case where they have run out. */
    onShop: () -> Unit = {},
    onOpenDay: (String) -> Unit = {},
    /** A door 蓮寶 left under an answer, tapped by the user ([OpenPage]). */
    onOpenPage: (OpenPage) -> Unit = {},
    onEditDraft: (AssistantDraft) -> Unit = {},
    onAboutMe: () -> Unit = {},
    /** Open 蓮寶's panel on arrival: its avatar was tapped on another tab. */
    openPanel: Boolean = false,
    onPanelOpened: () -> Unit = {},
    main: Boolean = false,
    startAtTop: Boolean = false,
    /** Whether the day's page holds the big 蓮寶 (the day's first open); otherwise it stays small in the bar. */
    hero: Boolean = true,
    headerItems: Int = 0,
    /** 蓮寶's small bow on the first open of a day. */
    greeting: Boolean = false,
    /** The page's own items above today's words; [tapLotus] is what a tap on 蓮寶 does, [holdLotus] its long press. */
    header: (LazyListScope.(mood: LotusMood, tapLotus: () -> Unit, holdLotus: () -> Unit) -> Unit)? = null,
) {
    // [main]: the 蓮寶 tab itself, one long conversation (Muse's main chat). Each day is a new page: [header] puts
    // the page's own items ([headerItems] of them) above today's words, and the days before it lie folded above that.
    val vm = lotusViewModel(key = if (main) "chat-main" else "chat-$threadId-${agent.id}-${quote?.articleId}-${quote?.paragraph}") {
        ChatViewModel(it, threadId, agent, quote, main)
    }
    val messages by vm.messages.collectAsStateWithLifecycle()
    val currentAgent by vm.agent.collectAsStateWithLifecycle()
    val pendingQuote by vm.quote.collectAsStateWithLifecycle()
    // The 「＋」: pictures and files to show 蓮寶 with the next message.
    val staged by vm.staged.collectAsStateWithLifecycle()
    val attachNotice by vm.attachNotice.collectAsStateWithLifecycle()
    val container = LocalAppContainer.current
    val attach = rememberAttach(remember { container.attachments.cameraFile() }, vm::attach)
    val toastContext = LocalContext.current
    LaunchedEffect(attachNotice) {
        attachNotice?.let { android.widget.Toast.makeText(toastContext, it, android.widget.Toast.LENGTH_SHORT).show(); vm.clearAttachNotice() }
    }
    val quotaNotice by vm.quotaNotice.collectAsStateWithLifecycle()
    val outOfCredits by vm.outOfCredits.collectAsStateWithLifecycle()
    // A key of one's own, filled in over the conversation rather than in 設定.
    val thread by vm.thread.collectAsStateWithLifecycle()
    val speaking by vm.speaking.collectAsStateWithLifecycle()
    // Reading aloud ends when the conversation is left.
    DisposableEffect(vm) { onDispose { vm.stopReading() } }
    // Text from another app starts the input, quoted, for the user to ask about; otherwise what was left unsent here.
    val draftKey = remember(main, threadId, agent) { ChatDrafts.keyOf(main, threadId, agent.id, agent == Agent.Lotus) }
    var draft by rememberSaveable { mutableStateOf(shared?.let { "「$it」\n" } ?: container.chatDrafts.read(draftKey).orEmpty()) }
    // The user's own line taken up again to be put right, by its id: sent, it and what came after it are asked afresh.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    // What stood in the box before, given back when the change is sent or let go.
    var heldDraft by rememberSaveable { mutableStateOf("") }
    // Kept on the phone as it is written; not a line being put right, which the conversation holds already.
    LaunchedEffect(draft, editing) {
        if (editing != null) return@LaunchedEffect
        delay(DRAFT_SAVE_MS)
        withContext(Dispatchers.IO) { container.chatDrafts.write(draftKey, draft) }
    }
    // Replying to a message quotes it at the start of the input and brings up the keyboard.
    var focusKey by remember { mutableStateOf(0) }
    val reply = { quoted: String -> draft = quoted + draft; focusKey += 1 }
    var follow by remember { mutableStateOf(false) }
    var openCitation by remember { mutableStateOf<Citation?>(null) }
    // 蓮寶's one page ([LotusPanel]), and where the 蓮寶 tapped was, for it to grow out of and go back into.
    var home by rememberSaveable { mutableStateOf(false) }
    var homeFrom by remember { mutableStateOf<LotusFrom>(LotusFrom.Bar) }
    LaunchedEffect(openPanel) {
        if (openPanel) {
            homeFrom = LotusFrom.Bar
            home = true
            onPanelOpened()
        }
    }
    val categories by vm.categories.collectAsStateWithLifecycle()
    val streaming = messages.any { it.status == MessageStatus.Streaming }
    val defaultQuestion = stringResource(R.string.chat_quote_default_question)
    // A tapped choice is sent as the user's own words.
    val choose = { option: String -> follow = true; vm.send(option, defaultQuestion) }
    val calls = messages.flatMap { it.calls }
    val pendingCalls = calls.count { it.state == CallState.Pending }
    // 蓮寶 is at work while it writes and while a lookup runs: the end of the box is then stop, not send.
    val working = streaming || calls.any { it.state == CallState.Running }
    val lastAnswer by rememberUpdatedState(messages.lastOrNull { !it.fromUser })
    val settled = rememberLotusMood(
        pendingCalls,
        working = working,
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
    // Speaking instead of typing: a tap on the microphone is dictation into the box, the same as in
    // the journal's quick add; a long press is the voice conversation, which takes the box's place.
    val dictation = rememberDictation(text = { draft }, onText = { draft = it })
    // Only the newest line, once answered, and only while nothing it led to was written into the journal.
    val editable = remember(messages) { editableLine(messages) }
    val cancelEdit = {
        editing = null
        draft = heldDraft
        heldDraft = ""
        vm.cancelEdit()
    }
    // Something else said meanwhile (a choice, the voice conversation): the line is no longer the one to put right.
    LaunchedEffect(editable) { if (editing != null && editing != editable) cancelEdit() }
    val edit = { m: MessageUi ->
        if (editing == null) heldDraft = draft
        dictation.cancel()
        editing = m.id
        draft = m.text
        vm.beginEdit(m)
        focusKey += 1
    }
    // What the user is doing this moment lies over it: 阿彌陀佛 or thanks is met at once, and words spoken into the box are listened to.
    val lastSaid by rememberUpdatedState(messages.lastOrNull { it.fromUser })
    val moment = rememberLotusMoment(lastSaid?.id, lastSaid?.at ?: 0L, now = { container.time.now().toInstant().toEpochMilli() }) { lastSaid?.text.orEmpty() }
    val mood = moodWith(settled, moment, dictation.listening)
    val microphone = rememberMicrophone()
    var talking by remember { mutableStateOf(false) }
    val talk = { microphone { talking = true } }
    val editCall = { call: CallUi -> thread?.let { t -> call.preview?.let { onEditDraft(AssistantDraft(t, call.id, it)) } }; Unit }
    // Every 蓮寶 opens the same page, as Muse's profile: the small one in the bar and the big one on the day's page alike,
    // each growing out of where it is.
    val heroPlace = remember { HeroPlace() }
    val tapLotus = { homeFrom = LotusFrom.Bar; home = true }
    val tapHero = { homeFrom = heroPlace.now() ?: LotusFrom.Bar; home = true }

    // The long conversations lie a day to a page: 蓮寶's main one and each book's one. A side chat is short and stays whole.
    val time = container.time
    val day by remember(time) { time.dates() }.collectAsStateWithLifecycle(time.now().toLocalDate())
    var cameBack by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        cameBack += 1
        onPauseOrDispose {}
    }
    val folds = main || currentAgent != Agent.Lotus
    val pages = remember(messages, day, cameBack, folds) {
        if (!folds) UNFOLDED
        else talkPages(messages.map { it.at }, time.now().toInstant().toEpochMilli(), time.now().zone).let { if (main) it else it.lastDayOpen(messages.size) }
    }
    // Kept across a page opened over this one and back (the reader, settings, another tab), so the place read stays where it was.
    val openDays = rememberSaveable(saver = openSaver(LocalDate::parse)) { mutableStateListOf<LocalDate>() }
    val openMonths = rememberSaveable(saver = openSaver(YearMonth::parse)) { mutableStateListOf<YearMonth>() }
    val chain = remember(pages, day) { timeChain(pages.earlier, day) }
    // An earlier day unfolded reads its own cited passages: only the newest are read at the start.
    val openDay = { d: TalkDay ->
        openDays += d.date
        vm.lookUp(messages.part(d.from, d.until).flatMap { it.citations })
    }
    val offerSaying = main && pages.current >= messages.size && draft.isEmpty()
    // Where things are in the list: the days folded above, then the page's own items, then the words in hand.
    val dayItems = { d: TalkDay -> 1 + if (d.date in openDays) d.until - d.from else 0 }
    val foldedItems = chain.sumOf { r ->
        when (r) {
            is ChainRow.Day -> dayItems(r.day)
            is ChainRow.Month -> 1 + if (r.month in openMonths) r.days.sumOf(dayItems) else 0
        }
    }
    val pageItem = foldedItems
    val wordsItem = pageItem + (if (main) headerItems else 0) + (if (offerSaying) 1 else 0)
    val lastItem = wordsItem + (messages.size - pages.current) - 1
    val itemOf = { i: Int ->
        var n = 0
        var found = -1
        val walk = { d: TalkDay ->
            if (d.date in openDays && i in d.from until d.until) found = n + 1 + i - d.from
            n += dayItems(d)
        }
        for (r in chain) {
            when (r) {
                is ChainRow.Day -> walk(r.day)
                is ChainRow.Month -> {
                    n += 1
                    if (r.month in openMonths) r.days.forEach(walk)
                }
            }
        }
        if (found >= 0) found else wordsItem + i - pages.current
    }

    CompositionLocalProvider(LocalCategories provides categories) {
        Column(Modifier.fillMaxSize().ground(Lotus.colors.ground).imePadding()) {
            val list = rememberLazyListState()
            // 蓮寶 itself is drawn once, over the bar and the words, one child all the way from the day's page into the bar.
            var listTop by remember { mutableFloatStateOf(0f) }
            val toPageItem by rememberUpdatedState(pageItem)
            val hiddenBelow by remember {
                derivedStateOf {
                    val l = list.layoutInfo
                    hero && l.totalItemsCount > 0 && l.visibleItemsInfo.none { it.key == "lotus" } && list.firstVisibleItemIndex < toPageItem
                }
            }
            val goingFromBelow by animateFloatAsState(if (hiddenBelow) 1f else 0f, tween(200), label = "below")
            val density = LocalDensity.current
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.fillMaxSize()) {
                    if (main) {
                        // The big 蓮寶 at the top of the day's page scrolls away, either way; then a small one appears in the bar.
                        val collapsed by remember {
                            derivedStateOf { list.layoutInfo.let { l -> l.totalItemsCount > 0 && (!hero || l.visibleItemsInfo.none { it.key == "lotus" }) } }
                        }
                        TabTopBar(
                            mood = mood,
                            lotus = true,
                            lotusShown = collapsed,
                            // The child itself is drawn by the flight, under this bar.
                            lotusDrawn = false,
                            pending = pendingCalls,
                            onLotus = tapLotus,
                            onLotusHold = talk,
                            ground = Lotus.colors.ground,
                            // Settings are at the foot of the side panel, the one way there.
                        )
                    } else {
                        ChatTopBar(
                            agent = currentAgent,
                            onBack = onBack,
                            pending = pendingCalls,
                            mood = mood,
                            onLotus = tapLotus,
                            onLotusHold = talk,
                            // While its page is open the child is there, not here.
                            lotusDrawn = !home,
                        )
                    }

                    // Whether the newest words stay in view: the reader leaves the end only by scrolling up
                    // themself, and comes back by scrolling down to it. A card or a longer answer appearing
                    // below never counts as leaving. The main page opened at its top is not at the end.
                    var stick by rememberSaveable { mutableStateOf(!(main && startAtTop)) }
                    // The tab tapped again: back to the day's page; 到最新 returns to the words.
                    if (main) {
                        val toPage by rememberUpdatedState(pageItem)
                        OnTabReselected(Tab.Home) {
                            stick = false
                            list.glideTo(toPage)
                        }
                    }
                    LaunchedEffect(list) {
                        snapshotFlow { list.isScrollInProgress to list.canScrollForward }
                            .collect { (moving, more) -> if (moving) stick = !more }
                    }
                    // Text, a card or its state changing: anything that makes the last message grow.
                    val growth = messages.lastOrNull()?.let { m -> m.text.length to m.calls.map { it.state } }
                    // What the conversation was when last looked at: coming back to the page with nothing new is no reason to move.
                    var seen by rememberSaveable { mutableStateOf<String?>(null) }
                    // After the user sends, follow the answer even from the top of the page.
                    LaunchedEffect(messages.size, growth) {
                        val now = "${messages.size}:$growth"
                        val back = seen == now
                        seen = now
                        if (back) return@LaunchedEffect
                        if (messages.isNotEmpty() && (follow || stick || list.layoutInfo.totalItemsCount <= 2)) {
                            toEnd(list, lastItem)
                            stick = true
                            follow = false
                        }
                    }
                    // The main conversation opens on today's page the first time each day, else on the latest words.
                    var placed by rememberSaveable { mutableStateOf(false) }
                    LaunchedEffect(messages.isNotEmpty()) {
                        if (main && !placed && messages.isNotEmpty()) {
                            placed = true
                            if (startAtTop) list.scrollToItem(pageItem) else toEnd(list, lastItem)
                        }
                    }
                    // A message found by the side panel's search: its day opens, and it comes to the top.
                    val sought by container.chatJump.sought.collectAsStateWithLifecycle()
                    // The message found stands out for a moment, so the eye lands on it.
                    var flashed by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(flashed) {
                        if (flashed != null) {
                            delay(FLASH_MS)
                            flashed = null
                        }
                    }
                    LaunchedEffect(sought, thread, messages.isNotEmpty()) {
                        val s = sought ?: return@LaunchedEffect
                        if (s.thread != thread || messages.isEmpty()) return@LaunchedEffect
                        container.chatJump.clear()
                        val i = messages.indexOfFirst { it.id == s.message }
                        if (i < 0) return@LaunchedEffect
                        placed = true
                        stick = false
                        pages.earlier.firstOrNull { i in it.from until it.until }?.let { d ->
                            if (d.date !in openDays) openDay(d)
                            val month = YearMonth.from(d.date)
                            if (chain.any { it is ChainRow.Month && it.month == month } && month !in openMonths) openMonths += month
                        }
                        val at = itemOf(i)
                        snapshotFlow { list.layoutInfo.totalItemsCount }.first { it > at }
                        list.scrollToItem(at)
                        flashed = s.message
                    }
                    val scope = rememberCoroutineScope()
                    Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { listTop = it.positionInParent().y }) {
                        if (!main && messages.isEmpty()) {
                            // Inside a Box: the plain AnimatedVisibility, not the Column one.
                            androidx.compose.animation.AnimatedVisibility(draft.isEmpty(), enter = fadeIn(tween(250)), exit = fadeOut(tween(150))) {
                                EmptyChat(currentAgent, quoted = pendingQuote != null, onSuggest = { draft = it })
                            }
                        } else {
                            val zone = LocalAppContainer.current.time.now().zone
                            // One message, wherever in the list it lies; what comes after it is the whole conversation's.
                            val said: @Composable (Int, MessageUi) -> Unit = { i, m -> Flash(m.id == flashed) {
                                // What the user said next answers any choices in this message.
                                val next = if (m.fromUser) null else messages.part(i + 1, messages.size).firstOrNull { it.fromUser }?.text
                                // Taken back by the user, never while an answer is still being written.
                                val delete = if (working) null else { { vm.delete(m) } }
                                if (m.fromUser) {
                                    // After hours of quiet, or on a new day, the talk shows when it began again.
                                    Column {
                                        if (opensTalk(messages.getOrNull(i - 1)?.at, m.at, zone) && pages.earlier.none { it.from == i }) TimeLine(m.at)
                                        UserMessage(m, onReply = reply, onDelete = delete, onEdit = if (m.id == editable) ({ edit(m) }) else null)
                                    }
                                } else AnswerMessage(
                                    onDelete = delete,
                                    m = m,
                                    agent = currentAgent,
                                    onCite = { n -> openCitation = m.citations.firstOrNull { it.n == n } },
                                    onRetry = { vm.retry(m.id) },
                                    onCarryOn = { vm.carryOn(m.id) },
                                    onSettings = onSettings,
                                    onShop = onShop.takeIf { outOfCredits },
                                    onRespond = vm::respond,
                                    onOpenDay = onOpenDay,
                                    onOpenPage = onOpenPage,
                                    onEdit = editCall,
                                    onReply = reply,
                                    answered = next,
                                    onChoose = if (next == null && !working) choose else null,
                                    speaking = speaking == m.id,
                                    onReadAloud = { vm.readAloud(m) },
                                    onSaveNote = { done -> vm.saveNote(m, done) },
                                    onReport = { note -> vm.report(m, note) },
                                    latest = i == messages.lastIndex,
                                )
                            } }
                            LazyColumn(
                                state = list,
                                modifier = Modifier.fillMaxSize(),
                                // A side chat's first words start clear of what hangs below its bar, and scroll up under it.
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp + if (main) 0.dp else topClear(currentAgent), bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                fun LazyListScope.dayRow(d: TalkDay) {
                                    val opened = d.date in openDays
                                    item(key = "day-${d.date}") {
                                        ChainLine("${d.date.monthValue}/${d.date.dayOfMonth}", dayTitle(d.date), dayWords(messages.part(d.from, d.until)), opened) {
                                            if (opened) openDays -= d.date else openDay(d)
                                        }
                                    }
                                    if (opened) words(messages, d.from, d.until, said)
                                }
                                chain.forEach { r ->
                                    when (r) {
                                        is ChainRow.Day -> dayRow(r.day)
                                        is ChainRow.Month -> {
                                            val opened = r.month in openMonths
                                            item(key = "month-${r.month}") {
                                                val name = if (r.month.year == day.year) stringArrayResource(R.array.month_names)[r.month.monthValue - 1]
                                                else stringResource(R.string.chat_year_month, r.month.year, r.month.monthValue)
                                                // What the month began with, so that it is not only a name.
                                                val first = r.days.firstNotNullOfOrNull { d -> dayWords(messages.part(d.from, d.until)).takeIf { it.isNotEmpty() } }.orEmpty()
                                                ChainLine(name, name, first, opened) {
                                                    if (opened) openMonths -= r.month else openMonths += r.month
                                                }
                                            }
                                            if (opened) r.days.forEach { dayRow(it) }
                                        }
                                    }
                                }
                                header?.invoke(this, mood, tapHero, talk)
                                if (offerSaying) {
                                    item(key = "suggestions") {
                                        // No introduction: a few things one might say, a tap puts one in the box. A new page each day has them again.
                                        Suggestions(currentAgent, onSuggest = { draft = it }, quoted = pendingQuote != null)
                                    }
                                }
                                words(messages, pages.current, messages.size, said)
                            }
                            // Reading back through a conversation: a way down to the newest without losing the place by accident.
                            // With nothing said yet today and the day's page in view, there are no newer words to go down to.
                            val behind by remember { derivedStateOf { list.canScrollForward } }
                            val pageInView by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.any { it.key == "lotus" } } }
                            val wordsBelow = messages.size > pages.current || !pageInView
                            if (behind && !stick && messages.isNotEmpty() && wordsBelow) {
                                // Centred above the input, as in Muse; the same white circle as the bar's, not a tinted FAB.
                                FloatingCircle(
                                    onClick = { scope.launch { stick = true; list.animateScrollToItem(lastItem); toEnd(list, lastItem) } },
                                    modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                                ) { Icon(LotusIcons.ChevronDown, stringResource(R.string.chat_to_latest), tint = Lotus.colors.ink, modifier = Modifier.size(22.dp)) }
                            }
                        }
                    }
                }
                // Drawn over the words and the fade under the bar, so the bust hangs whole as Muse's does; it takes no touch.
                val lotusAt = {
                    val l = list.layoutInfo
                    val item = l.visibleItemsInfo.firstOrNull { it.key == "lotus" }
                    when {
                        l.totalItemsCount == 0 -> null
                        !hero -> LotusAt(listTop, listTop, 1f)
                        item != null -> LotusAt(listTop + item.offset - l.viewportStartOffset, listTop, goingFromBelow)
                        hiddenBelow -> LotusAt(listTop + l.viewportSize.height, listTop, goingFromBelow)
                        else -> LotusAt(listTop, listTop, 1f)
                    }
                }
                heroPlace.now = {
                    val heroWidth = with(density) { LotusHeroWidth.toPx() }
                    val heroHeight = with(density) { LotusHeroHeight.toPx() }
                    lotusAt()?.let { a ->
                        // Mostly gone into the bar already, it opens from there.
                        if (maxOf(flightOf(a.heroTop, a.listTop, heroHeight), a.atLeast) > .5f) LotusFrom.Bar
                        else LotusFrom.Hero(heroPlace.top + a.heroTop, heroWidth, heroHeight)
                    }
                }
                if (main) {
                    LotusFlight(
                        if (greeting) LotusMood.Greeting else mood,
                        barTop = { listTop - with(density) { LotusSlotAbove.toPx() } },
                        barSize = with(density) { LotusSlotSize.toPx() },
                        heroWidth = with(density) { LotusHeroWidth.toPx() },
                        heroHeight = with(density) { LotusHeroHeight.toPx() },
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds()
                            .onGloballyPositioned { heroPlace.top = it.positionInWindow().y }
                            // While its page is open the child is there, not here.
                            .graphicsLayer { alpha = if (home) 0f else 1f },
                        at = lotusAt,
                    )
                }
            }

            // After each answer, see how much of today's allowance is left.
            LaunchedEffect(streaming) { if (!streaming) vm.refreshQuota() }
            quotaNotice?.let { q ->
                // Out of credits, the shop is a way on; merely running low is not a reason to mention it.
                QuotaNotice(q, onShop = onShop.takeIf { q.usedUp }, onDismiss = vm::dismissQuotaNotice)
            }

            if (talking) {
                VoiceBar(
                    speaker = LocalAppContainer.current.speaker,
                    mood = mood,
                    messages = messages,
                    answering = working,
                    onSay = { said -> follow = true; vm.send(said, defaultQuestion) },
                    onStopAnswer = vm::stop,
                    onEnd = { talking = false },
                )
            } else Composer(
                draft = draft,
                onDraft = { draft = it },
                quote = pendingQuote,
                onClearQuote = vm::clearQuote,
                attachments = staged,
                onUnattach = vm::unattach,
                working = working,
                onSend = {
                    follow = true
                    // Sent as it stands: no words of this take come after it into the empty box.
                    dictation.cancel()
                    // Nothing sent after all (an answer ended in that very moment): the words come back.
                    vm.send(draft, defaultQuestion, replacing = editing) { back ->
                        if (draft.isBlank()) draft = back
                    }
                    if (editing == null) container.appScope.launch(Dispatchers.IO) { container.chatDrafts.write(draftKey, "") }
                    editing = null
                    draft = heldDraft
                    heldDraft = ""
                },
                editing = editing != null,
                onCancelEdit = cancelEdit,
                onStop = vm::stop,
                // The 蓮寶 tab is a page to look at first; the keyboard waits for a tap.
                autoFocus = !main && threadId == null && quote == null,
                focusKey = focusKey,
                dictation = dictation,
                // As in Muse, 「＋」 attaches a picture or a file for 蓮寶 to look at; a thing to keep is simply said.
                onAttach = if (currentAgent == Agent.Lotus) attach else null,
                idleHint = if (currentAgent == Agent.Lotus) R.string.chat_input_hint else R.string.chat_input_hint_book,
            )
        }

        if (home) {
            LotusPanel(
                calls = calls,
                working = working,
                from = homeFrom,
                mood = mood,
                onRespond = vm::respond,
                onStop = vm::stop,
                onEdit = { home = false; editCall(it) },
                onOpenDay = { home = false; onOpenDay(it) },
                onAboutMe = { home = false; onAboutMe() },
                // 蓮寶's own box takes it, unsent. A book's conversation answers for its own book,
                // so there the panel offers nothing to say.
                onIdea = if (currentAgent == Agent.Lotus) ({ line -> home = false; draft = line }) else null,
                onDismiss = { home = false },
            )
        }
    }

    openCitation?.let { c ->
        // Looked up again as the card opens: the book it stands in may have been downloaded since,
        // and the card then follows the conversation's own citation as the lookup fills it in.
        LaunchedEffect(c.n, c.key) { vm.recheck(c) }
        // Matched on what a lookup never changes: a found citation is the same source, now placed.
        val shown = messages.firstNotNullOfOrNull { m ->
            m.citations.firstOrNull { it.n == c.n && it.ref == c.ref && it.title == c.title }
        } ?: c
        CitationSheet(
            shown,
            onOpen = { id, p -> openCitation = null; onOpenSource(id, p) },
            onLibrary = { openCitation = null; onLibrary() },
            onDismiss = { openCitation = null },
        )
    }
}

/**
 * Floating back and history buttons round who is being talked to. 蓮寶 stands there whole and needs no name;
 * a book agent shows its book with its name below. A badge counts changes waiting for the user.
 */
@Composable
private fun ChatTopBar(
    agent: Agent,
    onBack: () -> Unit,
    pending: Int,
    mood: LotusMood,
    onLotus: () -> Unit,
    onLotusHold: () -> Unit,
    lotusDrawn: Boolean = true,
) {
    // As every tab's bar, for 蓮寶 and a book alike: one round place of the same size hangs below its foot over the
    // words, as each of Muse's characters stands in the same place; a book's name laps the foot of its place.
    Box(
        Modifier
            .fillMaxWidth()
            .zIndex(1f)
            .statusBarsPadding()
            .height(TabBarHeight)
            .fadeBelow(Lotus.colors.ground)
            .padding(horizontal = TabBarSide),
    ) {
        FloatingCircle(onClick = onBack, Modifier.align(Alignment.TopStart).padding(top = TabBarTop)) {
            Icon(LotusIcons.ArrowLeft, stringResource(R.string.back), modifier = Modifier.size(24.dp))
        }
        if (agent == Agent.Lotus) {
            LotusFigureButton(mood, pending, onLotus, onLotusHold, Modifier.align(Alignment.TopCenter).lotusSlot(), drawn = lotusDrawn)
        } else {
            Column(
                Modifier.align(Alignment.TopCenter).wrapContentHeight(Alignment.Top, unbounded = true),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val info = LocalAppContainer.current.agents.of(agent)
                val collection = info.collections.firstOrNull()
                // Only 蓮寶 has a face; a book agent shows its book, the one that stands on the shelf, standing whole
                // in the same white round place. A long press is the voice conversation, as on 蓮寶.
                Box(
                    Modifier
                        .padding(top = TabBarTop)
                        .size(LotusSlotSize)
                        .padding(1.dp)
                        .shadow(2.dp, CircleShape)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .combinedClickable(
                            interactionSource = null,
                            indication = null,
                            onLongClickLabel = stringResource(R.string.voice_talk),
                            onLongClick = onLotusHold,
                            onClick = {},
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (collection != null) BookCover(collection, agent.label(), Modifier.width(BookInBar))
                    else Icon(LotusIcons.Book, null, modifier = Modifier.size(32.dp))
                }
                // As Muse's name under its own: the pill laps over the foot of the round place.
                Text(
                    agent.label(),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .offset(y = (-BookNameLap))
                        .shadow(2.dp, CircleShape)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .heightIn(min = 28.dp)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
        // The other conversations are in the side panel, as in Muse; there is no list of its own.
        val shell = LocalShell.current
        // The same ≡ as every tab's bar, for the same panel.
        FloatingCircle(onClick = shell.openSidePanel, Modifier.align(Alignment.TopEnd).padding(top = TabBarTop)) {
            Icon(LotusIcons.Menu, stringResource(R.string.panel_side_open), modifier = Modifier.size(24.dp))
        }
    }
}

/** A book agent's book in its round place: standing whole, its corners well inside the circle. */
private val BookInBar = 44.dp

/** How far a book's name laps over the foot of its round place. */
private val BookNameLap = 8.dp

/** What a side chat's words leave clear at the top for what hangs below the bar: the round place, and a book's name. */
internal fun topClear(agent: Agent) = LotusSlotBelow + if (agent == Agent.Lotus) 0.dp else 28.dp - BookNameLap

/** One quiet line above the input when today's free allowance is nearly or wholly used. */
@Composable
private fun QuotaNotice(quota: Quota, onShop: (() -> Unit)?, onDismiss: () -> Unit) {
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
        onShop?.let { shop -> TextButton(onClick = shop) { Text(stringResource(R.string.quota_shop), color = Lotus.colors.accent) } }
        IconButton(onClick = onDismiss) {
            Icon(LotusIcons.Close, stringResource(R.string.quota_dismiss), tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun EmptyChat(agent: Agent, quoted: Boolean, onSuggest: (String) -> Unit) {
    // As in Muse, an empty conversation is nearly empty: the agent is already at the top.
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom,
    ) {
        Text(agent.hint(), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint, textAlign = TextAlign.Center)
        Spacer(Modifier.size(16.dp))
        Suggestions(agent, onSuggest, quoted = quoted)
    }
}

/**
 * What 蓮寶's empty conversation offers to say at this [hour]: one thing for the journal, one about
 * practice, one for the books, fitting the time of day. Never a question to examine oneself by,
 * nor a push to do more; a tap only puts the words in the box.
 */
internal fun lotusSuggestions(hour: Int, day: Long = 0, today: TodaySuggestion? = null): List<Int> {
    val all = when (hour) {
        in 5..10 -> listOf(R.string.chat_suggest_morning_1, R.string.chat_suggest_morning_2, R.string.chat_suggest_morning_3, R.string.chat_suggest_morning_4, R.string.chat_suggest_morning_5)
        in 11..17 -> listOf(R.string.chat_suggest_day_1, R.string.chat_suggest_day_2, R.string.chat_suggest_day_3, R.string.chat_suggest_day_4, R.string.chat_suggest_day_5)
        in 18..22 -> listOf(R.string.chat_suggest_evening_1, R.string.chat_suggest_evening_2, R.string.chat_suggest_evening_3, R.string.chat_suggest_evening_4, R.string.chat_suggest_evening_5)
        else -> listOf(R.string.chat_suggest_night_1, R.string.chat_suggest_night_2, R.string.chat_suggest_night_3, R.string.chat_suggest_night_4)
    }
    // When today's own question already asks what the day holds, the hour's way of asking it is left out,
    // so that 「今天還有什麼事？」 never stands over 「今天有什麼安排？」.
    val pool = if (today == TodaySuggestion.Open || today == TodaySuggestion.Events) all - R.string.chat_suggest_morning_1 else all
    // A different three each day, in turn, so that the same page does not offer the same words for a month.
    val from = Math.floorMod(day, pool.size.toLong()).toInt()
    return List(3) { pool[(from + it) % pool.size] }
}

/**
 * What a book's empty conversation offers to ask: questions its own pages answer, a different three each day in turn.
 * A book the index adds later, with no list of its own, offers the plain three.
 */
internal fun bookSuggestions(agent: Agent, day: Long): List<Int> {
    val pool = when (agent) {
        Agent.Wenchao -> listOf(
            R.string.chat_suggest_wenchao_1, R.string.chat_suggest_wenchao_2, R.string.chat_suggest_wenchao_3,
            R.string.chat_suggest_wenchao_4, R.string.chat_suggest_wenchao_5, R.string.chat_suggest_wenchao_6,
            R.string.chat_suggest_wenchao_7,
        )
        Agent.Daan -> listOf(
            R.string.chat_suggest_daan_1, R.string.chat_suggest_daan_2, R.string.chat_suggest_daan_3,
            R.string.chat_suggest_daan_4, R.string.chat_suggest_daan_5, R.string.chat_suggest_daan_6,
            R.string.chat_suggest_daan_7,
        )
        else -> return listOf(R.string.chat_suggest_1, R.string.chat_suggest_2, R.string.chat_suggest_3)
    }
    val from = Math.floorMod(day, pool.size.toLong()).toInt()
    return List(3) { pool[(from + it) % pool.size] }
}

/** The one thing today itself gives to ask about, if any. */
internal sealed interface TodaySuggestion {
    data class Holy(val name: String) : TodaySuggestion
    data object Fast : TodaySuggestion
    data object Open : TodaySuggestion
    data object Events : TodaySuggestion
}

/**
 * Worked out on the phone from what the user keeps: the holy day (when the lunar calendar is on),
 * the fast day (when 齋日提醒 is on), then to-dos still open, then the day's events.
 */
internal fun todaySuggestion(holyDay: String?, fastDay: Boolean, openTodos: Int, events: Int): TodaySuggestion? = when {
    holyDay != null -> TodaySuggestion.Holy(holyDay)
    fastDay -> TodaySuggestion.Fast
    openTodos > 0 -> TodaySuggestion.Open
    events > 0 -> TodaySuggestion.Events
    else -> null
}

/** What 蓮寶's empty conversation offers: first what today holds, then what suits the hour; three, none twice. */
@Composable
private fun lotusSaid(hour: Int): List<String> {
    val c = LocalAppContainer.current
    val day = remember(hour) { c.time.now().toLocalDate() }
    val agenda by remember(day) { c.agenda.occurrences(day, day) }.collectAsStateWithLifecycle(emptyList())
    val lunarOn by c.settings.calendarLunar.collectAsStateWithLifecycle(false)
    val fastEve by c.settings.fastEveAt.collectAsStateWithLifecycle(null)
    val fastKind by c.settings.fastDays.collectAsStateWithLifecycle(FastDays.None)
    val others = agenda.filterNot { isPractice(it.item) }
    val today = todaySuggestion(
        holyDay = if (lunarOn) HolyDays.on(day)?.name else null,
        fastDay = fastEve != null && HolyDays.isFastDay(day, fastKind),
        openTodos = others.count { it.item.kind == RecordType.Todo && !it.done },
        events = others.count { it.item.kind == RecordType.Event },
    )
    val first = when (today) {
        is TodaySuggestion.Holy -> stringResource(R.string.chat_suggest_holy, LocalInterfaceScript.current(today.name))
        TodaySuggestion.Fast -> stringResource(R.string.chat_suggest_fast)
        TodaySuggestion.Open -> stringResource(R.string.chat_suggest_open)
        TodaySuggestion.Events -> stringResource(R.string.chat_suggest_morning_1)
        null -> null
    }
    return (listOfNotNull(first) + lotusSuggestions(hour, day.toEpochDay(), today).map { stringResource(it) }).distinct().take(3)
}

/** A few questions to start with, each put into the input with a tap. */
@Composable
internal fun Suggestions(
    agent: Agent,
    onSuggest: (String) -> Unit,
    hour: Int = LocalAppContainer.current.time.now().hour,
    /** A passage is held over the box: what one asks of that, as the day's questions would go out with it. */
    quoted: Boolean = false,
) {
    // On the page's one left edge, soft grey pills with no outline, as Muse's chips are.
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val suggestions = if (quoted) {
            listOf(R.string.chat_suggest_quote_1, R.string.chat_suggest_quote_2, R.string.chat_suggest_quote_3).map { stringResource(it) }
        } else if (agent == Agent.Lotus) {
            lotusSaid(hour)
        } else {
            val time = LocalAppContainer.current.time
            val day = remember(time) { time.now().toLocalDate().toEpochDay() }
            bookSuggestions(agent, day).map { stringResource(it) }
        }
        suggestions.forEach { s ->
            Text(
                s,
                style = MaterialTheme.typography.bodyMedium,
                color = Lotus.colors.inkSoft,
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(Lotus.colors.accentSoft)
                    .clickable { onSuggest(s) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

/** How round a bubble's corners are: a one-line one is a pill. */
private val BUBBLE_CORNER = 22.dp

/**
 * An answer's own bubble, as Muse's: white on the conversation's off-white ground, lifted a breath, set in from the
 * page's edge; what was looked up and the cards asking for a yes stay below it on their own.
 */
@Composable
private fun AnswerBubble(content: @Composable () -> Unit) {
    Box(
        Modifier
            .widthIn(max = LocalConfiguration.current.screenWidthDp.dp * 0.88f)
            .shadow(1.dp, RoundedCornerShape(BUBBLE_CORNER))
            .clip(RoundedCornerShape(BUBBLE_CORNER))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) { content() }
}

/** A message the side panel's search led to, on a soft ground that fades. */
@Composable
private fun Flash(on: Boolean, content: @Composable () -> Unit) {
    val ground by animateColorAsState(if (on) Lotus.colors.accentSoft else Color.Transparent, tween(400), label = "found")
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(ground)) { content() }
}

/** How long a message found stands out. */
private const val FLASH_MS = 2_400L

@Composable
private fun UserMessage(m: MessageUi, onReply: (String) -> Unit, onDelete: (() -> Unit)?, onEdit: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        m.quote?.let { q ->
            Text(
                LocalScript.current("《${q.title}》" + q.text.replace('\n', ' ').take(60)) + "…",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = ReadingFont,
                color = Lotus.colors.inkFaint,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 300.dp).padding(bottom = 4.dp).drawLeftRule(Lotus.colors.accent).padding(start = 8.dp),
            )
        }
        if (m.attachments.isNotEmpty()) AttachedRow(m.attachments, Modifier.padding(bottom = 4.dp))
        if (m.text.isNotBlank()) MessageActions(enabled = true, plain = { m.text }, shared = { m.text }, onReply = onReply, onDelete = onDelete, onEdit = onEdit) {
            Text(
                m.text,
                style = MaterialTheme.typography.bodyLarge,
                color = Lotus.colors.ink,
                modifier = Modifier
                    .widthIn(max = LocalConfiguration.current.screenWidthDp.dp * 0.8f)
                    // The user's words on a soft grey, as Muse's: a pill for a line, rounder corners for more.
                    .clip(RoundedCornerShape(BUBBLE_CORNER))
                    .background(Lotus.colors.accentSoft)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
            )
        }
    }
}

/** Messages `from until until` of a conversation, keyed by their ids. */
private fun LazyListScope.words(messages: List<MessageUi>, from: Int, until: Int, one: @Composable (Int, MessageUi) -> Unit) {
    // The list is laid out from the newest messages while the pages may still be those of a moment ago (a conversation
    // just deleted, or a message taken back): only what is there is laid out, and the next pass has it right.
    val end = until.coerceIn(0, messages.size)
    val start = from.coerceIn(0, end)
    items(end - start, key = { messages[start + it].id }) { k -> one(start + k, messages[start + k]) }
}

/** Messages `from until until`, or as much of them as there still is. */
internal fun <T> List<T>.part(from: Int, until: Int): List<T> {
    val end = until.coerceIn(0, size)
    return subList(from.coerceIn(0, end), end)
}

/** A line of the time chain: a short date, the first thing said; a tap opens it where it lies, and only an open one has a mark to close by. */
@Composable
private fun ChainLine(date: String, spoken: String, words: String, open: Boolean, onToggle: () -> Unit) {
    val dateWidth = with(LocalDensity.current) { 44.sp.toDp() }
    Row(
        Modifier
            // The list's space between items is taken back, so closed lines lie close, each still 48dp to a finger.
            .layout { measurable, constraints ->
                val p = measurable.measure(constraints)
                layout(p.width, (p.height - if (open) 0 else FOLD_TUCK.roundToPx()).coerceAtLeast(0)) { p.place(0, 0) }
            }
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = stringResource(if (open) R.string.home_today_fold else R.string.home_today_unfold), onClick = onToggle)
            .semantics(mergeDescendants = true) { contentDescription = "$spoken $words" }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(date, style = MaterialTheme.typography.labelMedium, color = Lotus.colors.inkFaint, modifier = Modifier.widthIn(min = dateWidth))
        Text(words, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (open) Icon(LotusIcons.ChevronDown, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp).rotate(180f))
    }
}

/** The list's space between items, which closed days take back. */
private val FOLD_TUCK = 18.dp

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
    /** 繼續 under an answer the length ceiling cut off. */
    onCarryOn: () -> Unit,
    onSettings: () -> Unit,
    /** 商店, only where today's credits have actually run out; null otherwise. */
    onShop: (() -> Unit)?,
    onRespond: (callId: String, accept: Boolean) -> Unit,
    onOpenDay: (String) -> Unit,
    onOpenPage: (OpenPage) -> Unit,
    onEdit: (CallUi) -> Unit,
    onReply: (String) -> Unit,
    answered: String?,
    onChoose: ((String) -> Unit)?,
    speaking: Boolean,
    onReadAloud: () -> Unit,
    onSaveNote: (onSaved: () -> Unit) -> Unit,
    latest: Boolean,
    onDelete: (() -> Unit)?,
    onReport: (suspend (note: String) -> Boolean)? = null,
) {
    // No name over an answer, as in Muse: who is speaking is the one at the top of the page.
    // The answer lies on the page, at the page's own margin; only a verified quote is set in the reading face.
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp, color = Lotus.colors.ink)
        val choices = m.calls.filter { it.name == RecordTools.CHOICES }
        val thinking = m.text.isEmpty() && m.status == MessageStatus.Streaming
        // The words, and the choices that answer them, together.
        if (thinking || m.text.isNotEmpty() || choices.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (thinking) {
                AnswerBubble { Thinking(m.after?.let { readingOf(it) } ?: agent.thinking()) }
            } else if (m.text.isNotEmpty()) {
                // Shared outside the app, an answer says who gave it and that it may be wrong.
                val from = stringResource(R.string.chat_shared_from, agent.label())
                // A book's answer is mostly its words: lettered as the user reads scripture, copies too.
                // 蓮寶 answers in the user's own script by itself.
                val text = when {
                    // Fixed words held in code, lettered as the interface is.
                    m.byPhone -> LocalInterfaceScript.current(m.text)
                    agent == Agent.Lotus -> m.text
                    else -> LocalScript.current(m.text)
                }
                MessageActions(
                    enabled = m.status != MessageStatus.Streaming,
                    plain = { AnswerFormat.plain(text, m.citations) },
                    shared = { AnswerFormat.plain(text, m.citations) + "\n\n" + from },
                    onReply = onReply,
                    pictured = { AnswerFormat.pictured(text, m.citations, from) },
                    onDelete = onDelete,
                    onReadAloud = onReadAloud.takeIf { !m.byPhone },
                    speaking = speaking,
                    onSaveNote = if (m.citations.isNotEmpty()) ({ onSaveNote {} }) else null,
                    // What the AI wrote can be sent to us as wrong; fixed words held on the phone are not AI's.
                    onReport = onReport.takeIf { !m.byPhone },
                ) {
                    AnswerBubble { AnswerText(text, style, Lotus.colors.accent, onCite, citations = m.citations) }
                }
            }
            choices.forEach { call -> ChoiceCard(call, showQuestion = m.text.isBlank(), answered = answered, onChoose = onChoose) }
        }
        // What was looked up, and the cards asking for a yes, below the bubble on their own.
        // Several things said at once are one card with one yes (`ChangeGroup`); one alone keeps its own card.
        val changes = m.calls.filter { it.isChange() }
        val grouped = changes.size >= 2
        m.calls.filter { it.name != RecordTools.CHOICES && it.name != RecordTools.OPEN && !(grouped && it.isChange()) }.forEach { call ->
            ToolCard(call, onRespond = { accept -> onRespond(call.id, accept) }, onOpenDay = onOpenDay, onEdit = { onEdit(call) })
        }
        if (grouped) ChangeGroup(changes, onRespond, onOpenDay, onEdit)
        // A door 蓮寶 left: the page it goes to is said on the phone, and the tap is the user's.
        m.calls.filter { it.name == RecordTools.OPEN && it.state == CallState.Done }
            .mapNotNull { OpenPage.of(it.arguments) }
            .distinct()
            // One door to an answer, as the service's words say: a row of them would be a menu.
            .take(1)
            .forEach { door -> OpenDoor(door, onOpen = { onOpenPage(door) }) }

        // In 蓮寶's tool rounds the sources belong to the answer that ends the turn, not to a step
        // along the way, and not only to one that ends with no card of its own.
        if (m.citations.isNotEmpty() && (agent != Agent.Lotus || m.turnEnd)) {
            SourcesRow(m.citations, remember(m.text) { AnswerFormat.cited(m.text) }, onCite)
        }
        if (m.faithful == false) Caption(stringResource(R.string.chat_unfaithful), Lotus.colors.fault)

        when (m.status) {
            MessageStatus.Failed -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val why = m.failureText?.takeIf { m.failure == AskFailure.Kind.RateLimited }
                val said = why?.let(::quotaRefusal)
                Caption(
                    when {
                        said != null -> stringResource(said)
                        why != null -> LocalInterfaceScript.current(why)
                        else -> stringResource(m.failure.messageRes(agent))
                    },
                    Lotus.colors.fault,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Out of today's allowance, asking again will not help; the shop is the way on.
                    // NeedsKey is from before keys of one's own (2026-12-08): there is nothing to
                    // set in 設定 any more, so it is retried like any other failure. Neither is the
                    // model service's full minute anything to buy: the credits were paid back, and
                    // offering the shop for the project's own ceiling would be asking the user to
                    // pay for our own busy minute.
                    val ours = m.failure == AskFailure.Kind.RateLimited && m.failureText != UPSTREAM_BUSY
                    val toSettings = m.failure == AskFailure.Kind.Unauthorized || (ours && agent == Agent.Lotus)
                    if (toSettings && agent == Agent.Lotus) {
                        onShop?.let { shop -> FilledTonalButton(onClick = shop) { Text(stringResource(R.string.quota_shop)) } }
                    } else if (toSettings) {
                        FilledTonalButton(onClick = onSettings) { Text(stringResource(R.string.chat_go_settings)) }
                    } else if (latest) {
                        // Only the newest: asking again takes up the thread where it stands, so an
                        // older answer's 重試 would ask the latest question over, not this one.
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
                if (latest) TipIconButton(LotusIcons.Refresh, stringResource(R.string.chat_retry), onRetry, tint = Lotus.colors.inkSoft)
            }
            // "記好了。" after a card made on the phone: nothing to copy or read, and no model to warn of.
            // Only under the newest answer, as in Muse: an earlier one is copied, read or shared from its long press.
            // The icons' own margin hangs out, so the first one lines up with the words above.
            MessageStatus.Done -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Written to the model's length ceiling: the words stop mid-sentence, so say so rather
                // than leave half a thought, and offer to write on where it stopped (the newest only,
                // as the rest of the answer goes under it).
                if (m.cut) {
                    Caption(stringResource(R.string.chat_cut), Lotus.colors.inkFaint)
                    if (latest) FilledTonalButton(onClick = onCarryOn) {
                        Icon(LotusIcons.ChevronRight, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.chat_carry_on))
                    }
                }
                // A lookup stopped or failed under these words: half an answer, so there is a way on.
                if (latest && m.calls.any { it.state == CallState.Failed }) {
                    TipIconButton(LotusIcons.Refresh, stringResource(R.string.chat_retry), onRetry, tint = Lotus.colors.inkSoft)
                }
                AnswerActions(m, agent, latest, speaking, onReadAloud, onSaveNote)
            }
            MessageStatus.Streaming -> Unit
        }
    }
}

/**
 * The few icons under the newest answer, as in Muse: copy, 朗讀, 存成筆記, and the one line saying
 * it is AI's. An earlier answer has them in its long-press menu. An answer that carries a card
 * has them too: the words are the AI's whether or not it asked for something at the end of them.
 * Not while a lookup of its own still runs, as more words come under it (`turnEnd`).
 */
@Composable
private fun AnswerActions(
    m: MessageUi,
    agent: Agent,
    latest: Boolean,
    speaking: Boolean,
    onReadAloud: () -> Unit,
    onSaveNote: (onSaved: () -> Unit) -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val onItsWay = m.calls.any { it.state == CallState.Running } || (agent == Agent.Lotus && !m.turnEnd)
    if (latest && m.text.isNotBlank() && !m.byPhone && !onItsWay) Row(Modifier.offset(x = (-15).dp), verticalAlignment = Alignment.CenterVertically) {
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
        // Said once, under the newest answer, not under every one.
        Text(
            stringResource(if (agent == Agent.Lotus) R.string.chat_disclaimer_lotus else R.string.chat_disclaimer),
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.inkFaint,
            modifier = Modifier.weight(1f),
        )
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

/** A small icon under an answer that names itself on a long press. */
@Composable
private fun AnswerAction(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Tip(label) {
        IconButton(onClick = onClick, enabled = enabled) {
            Icon(icon, label, tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * A door 蓮寶 left under its answer (`open_page`): one row the user taps to go there. Its words are
 * the page's own, written here and never by the model, so a door cannot say it goes somewhere else;
 * and nothing moves until the user taps it, as the page they are reading is theirs.
 */
@Composable
private fun OpenDoor(door: OpenPage, onOpen: () -> Unit) {
    val today = LocalAppContainer.current.time.now().toLocalDate()
    val icon = when (door.page) {
        OpenPage.Page.JournalDay -> LotusIcons.Calendar
        OpenPage.Page.Todos -> LotusIcons.CircleCheck
        OpenPage.Page.Counter -> LotusIcons.Mala
        OpenPage.Page.PracticeRecords -> LotusIcons.History
        OpenPage.Page.Library -> LotusIcons.BookDownload
        OpenPage.Page.AboutMe -> LotusIcons.User
        OpenPage.Page.Listen -> LotusIcons.Headphones
    }
    val words = when (door.page) {
        OpenPage.Page.JournalDay -> when (val day = door.date ?: today) {
            today -> stringResource(R.string.chat_open_today)
            else -> stringResource(R.string.chat_open_day, dayTitle(day))
        }
        OpenPage.Page.Todos -> stringResource(R.string.chat_open_todos)
        OpenPage.Page.Counter -> stringResource(R.string.chat_open_counter)
        OpenPage.Page.PracticeRecords -> stringResource(R.string.chat_open_practice_records)
        OpenPage.Page.Library -> stringResource(R.string.chat_open_library)
        OpenPage.Page.AboutMe -> stringResource(R.string.chat_open_about_me)
        OpenPage.Page.Listen -> stringResource(R.string.chat_open_listen)
    }
    FilledTonalButton(onClick = onOpen) {
        Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.size(6.dp))
        Text(words)
    }
}

/** How many of a passage's first words stand under its book in a source's row. */
private const val LEAD_CHARS = 40

/**
 * 「依 N 篇原文」: what the answer itself points at, folded until asked for. The sources a lookup
 * returned but the answer never cited are not counted here: they would say the answer rests on
 * more than it does. One row to a passage, so every mark in the words has a row of its own; an
 * answer that marks nothing shows what was read for it.
 */
@Composable
private fun SourcesRow(citations: List<Citation>, cited: List<Int>, onCite: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val shown = remember(citations, cited) {
        val pointed = cited.mapNotNull { n -> citations.firstOrNull { it.n == n } }
        (pointed.ifEmpty { citations }).distinctBy { it.url ?: it.at ?: "${it.articleId}/${it.title}" }
    }
    // Counted by article and by page, not by passage: two passages of one letter are one 篇.
    val articles = shown.filter { it.url == null }.distinctBy { it.articleId ?: it.title }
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
            val pages = shown.count { it.url != null }
            Text(
                listOfNotNull(
                    articles.size.takeIf { it > 0 }?.let { stringResource(R.string.chat_sources_count, it) },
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
        if (open) shown.forEach { c ->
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
                    // A web page's title stays as the site wrote it; a book's is lettered as scripture is.
                    val letter = if (c.url == null) LocalScript.current else ScriptDisplay.Source
                    Text(letter(c.title), style = MaterialTheme.typography.bodyMedium, fontFamily = if (c.url == null) ReadingFont else null, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // The passage's own first words under the book, so two passages of one letter are told apart.
                    val lead = (c.passage ?: c.excerpt).replace('\n', ' ').trim()
                    Text(
                        if (lead.isEmpty()) letter(c.bookTitle) else letter(c.bookTitle) + " · " + letter(Clip.to(lead, LEAD_CHARS)),
                        style = MaterialTheme.typography.bodySmall,
                        color = Lotus.colors.inkFaint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
    attachments: List<Attachment>,
    onUnattach: (Attachment) -> Unit,
    working: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    /** A sent line taken up again to be put right: said over the box, with ✕ to let it go. */
    editing: Boolean = false,
    onCancelEdit: () -> Unit = {},
    autoFocus: Boolean,
    focusKey: Int,
    dictation: Dictation,
    onAttach: ((AttachFrom) -> Unit)?,
    /** What the box says while empty: to 蓮寶 anything at all, to a book a question for it. */
    idleHint: Int = R.string.chat_input_hint,
) {
    val listening = dictation.listening
    // A held take, as in the journal's quick add: the words come while the finger is down and go as it lets go.
    var heldTake by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    val words by rememberUpdatedState(draft)
    val send by rememberUpdatedState(onSend)
    LaunchedEffect(listening, holding) {
        if (!listening && !holding && heldTake) {
            heldTake = false
            if (words.isNotBlank()) send()
        }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (autoFocus) focus.requestFocus() }
    val keyboard = LocalSoftwareKeyboardController.current
    // The field may still hold focus with the keyboard put away; bring the keyboard back too.
    LaunchedEffect(focusKey) { if (focusKey > 0) { focus.requestFocus(); keyboard?.show() } }
    // As in Muse: a white pill floating on the page on a soft shadow; in the dark, a lighter grey instead.
    val shape = RoundedCornerShape(28.dp)
    val dark = Lotus.colors.paper.luminance() < 0.5f
    Column(
        Modifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .navigationBarsPadding()
            .shadow(if (dark) 0.dp else 10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.10f))
            .clip(shape)
            .background(if (dark) MaterialTheme.colorScheme.surfaceContainerHighest else Lotus.colors.paper)
            .padding(start = if (onAttach != null) 6.dp else 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    ) {
        quote?.let { q ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                Icon(LotusIcons.Quote, null, tint = Lotus.colors.accent, modifier = Modifier.size(18.dp))
                Text(
                    // Shown in the lettering the page it came from was read in; what is sent keeps the source.
                    stringResource(R.string.chat_quote_about) + "：" + LocalScript.current(q.text.replace('\n', ' ')),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = ReadingFont,
                    color = Lotus.colors.inkSoft,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                )
                IconButton(onClick = onClearQuote, modifier = Modifier.size(48.dp)) {
                    Icon(LotusIcons.Close, stringResource(R.string.close), tint = Lotus.colors.inkFaint, modifier = Modifier.size(16.dp))
                }
            }
        }
        if (editing) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = if (onAttach != null) 12.dp else 0.dp)) {
                Icon(LotusIcons.Pencil, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(16.dp))
                Text(
                    stringResource(R.string.chat_editing),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkSoft,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                )
                IconButton(onClick = onCancelEdit, modifier = Modifier.size(48.dp)) {
                    Icon(LotusIcons.Close, stringResource(R.string.chat_edit_cancel), tint = Lotus.colors.inkFaint, modifier = Modifier.size(16.dp))
                }
            }
        }
        if (attachments.isNotEmpty()) AttachmentStrip(attachments, onUnattach, Modifier.padding(start = 6.dp, top = 4.dp, bottom = 6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            // Muse keeps its 「＋」 on the left of the input, for showing the assistant something.
            if (onAttach != null) {
                var menu by remember { mutableStateOf(false) }
                val press = rememberMenuPress()
                Box(Modifier.menuPress(press) { menu = true }) {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                        Icon(LotusIcons.Plus, stringResource(R.string.chat_attach), tint = Lotus.colors.inkSoft)
                    }
                    // Muse's small floating card by the ＋: rounded, white, on a soft shadow.
                    LotusMenu(expanded = menu, onDismissRequest = { menu = false }, press = press) {
                        listOf(
                            Triple(AttachFrom.Photos, LotusIcons.Photo, R.string.chat_attach_photos),
                            Triple(AttachFrom.Camera, LotusIcons.Camera, R.string.chat_attach_camera),
                            Triple(AttachFrom.Files, LotusIcons.FileText, R.string.chat_attach_files),
                        ).forEach { (from, icon, label) ->
                            LotusMenuItem(
                                text = { Text(stringResource(label)) },
                                leadingIcon = { Icon(icon, null, modifier = Modifier.size(20.dp)) },
                                onClick = { menu = false; onAttach(from) },
                            )
                        }
                    }
                }
            }
            // Text put in from outside (a suggestion, voice, another app) lands with the caret after it.
            var field by remember { mutableStateOf(TextFieldValue(draft, TextRange(draft.length))) }
            LaunchedEffect(draft) {
                if (draft != field.text) field = TextFieldValue(draft, TextRange(caretAfter(field.text, field.selection.end, draft)))
            }
            val style = MaterialTheme.typography.bodyLarge.copy(color = Lotus.colors.ink)
            BasicTextField(
                value = field,
                onValueChange = { field = it; onDraft(it.text) },
                textStyle = style,
                cursorBrush = SolidColor(Lotus.colors.accent),
                maxLines = 6,
                modifier = Modifier.weight(1f).focusRequester(focus),
                // One line is as tall as the buttons beside it (48dp), so its words sit on their centre line;
                // more lines grow upwards while the buttons stay at the foot.
                decorationBox = { inner ->
                    Box(Modifier.heightIn(min = 48.dp).padding(vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                        val hint = when {
                            heldTake && holding -> R.string.voice_let_go
                            dictation.working -> R.string.voice_working
                            listening -> R.string.voice_listening
                            else -> idleHint
                        }
                        if (draft.isEmpty()) Text(stringResource(hint), style = style.copy(color = Lotus.colors.inkFaint), maxLines = 1)
                        inner()
                    }
                },
            )
            val canSend = draft.isNotBlank() || quote != null || attachments.isNotEmpty()
            // As in Muse, one button at the end: the microphone while there is nothing to send (and while it listens),
            // the round ink arrow once there is, the stop square while 蓮寶 answers with nothing waiting to be said.
            // Never a pale button that does nothing.
            // The one microphone of every box: a tap dictates, a hold listens and letting go sends.
            // The voice conversation is a long press on who is being talked to, at the top.
            // Words in the box while it answers: the arrow, as in Claude's own app — sending them stops
            // it where it is rather than making the user stop it by hand first.
            val speak = listening || (!working && !canSend)
            val stopping = working && !canSend
            if (speak) {
                HoldToTalk(
                    listening = listening,
                    level = if (dictation.working) 0f else dictation.level,
                    onTap = dictation.toggle,
                    onHold = {
                        heldTake = true
                        holding = true
                        // Already listening from a tap, the take simply goes on under the finger.
                        if (!listening) dictation.toggle()
                    },
                    onRelease = { keep ->
                        heldTake = heldTake && keep
                        holding = false
                        if (dictation.listening) dictation.toggle()
                    },
                )
            }
            if (!speak) {
                // The whole 48dp is the button; the round mark in it stays as it was.
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { if (stopping) onStop() else onSend() },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Lotus.colors.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (stopping) LotusIcons.StopFilled else LotusIcons.ArrowUp,
                            contentDescription = stringResource(if (stopping) R.string.chat_stop else R.string.chat_send),
                            tint = Lotus.colors.paper,
                            modifier = Modifier.size(if (stopping) 16.dp else 20.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CitationSheet(c: Citation, onOpen: (String, Int?) -> Unit, onLibrary: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (c.url != null) {
                WebSource(c)
                return@Column
            }
            val script = LocalScript.current
            Text("[${c.n}] ${script(c.title)}", style = MaterialTheme.typography.titleMedium, fontFamily = ReadingFont)
            Text(script(c.bookTitle), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            // The paragraph as the book on the phone has it, 文言, whole: 印光大師 answers in 文言 and the
            // 白話 stands beside it in the reader, 對照, which is where 打開原文 opens. Failing that, the
            // service's own excerpt, which says only what it said.
            if (c.exact) Text(
                script(c.passage ?: c.excerpt),
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = ReadingFont,
                color = Lotus.colors.inkSoft,
                modifier = Modifier
                    .heightIn(max = 280.dp)
                    .verticalScroll(rememberScrollState())
                    .drawLeftRule(Lotus.colors.accent)
                    .padding(start = 12.dp),
            ) else Text(script(c.excerpt), style = MaterialTheme.typography.bodyLarge, color = Lotus.colors.inkSoft)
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
            } else {
                FilledTonalButton(onClick = onLibrary) {
                    Icon(LotusIcons.BookDownload, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.library_title))
                }
            }
        }
    }
}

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

/** What 蓮寶 is doing as it begins to answer after a lookup in the same turn: reading what that found. */
@Composable
private fun readingOf(tool: String): String? = when (tool) {
    RecordTools.ASK, RecordTools.SEARCH, RecordTools.READ_PASSAGE -> stringResource(R.string.chat_thinking_after_books)
    RecordTools.WEB_SEARCH, RecordTools.READ_PAGE -> stringResource(R.string.chat_thinking_after_web)
    RecordTools.QUERY, RecordTools.AGENDA, RecordTools.STATS, RecordTools.LUNAR -> stringResource(R.string.chat_thinking_after_journal)
    else -> null
}

/** How long the box rests before what is in it is kept on the phone. */
private const val DRAFT_SAVE_MS = 400L

@Composable
private fun Agent.thinking(): String = LocalAppContainer.current.agents.of(this).thinking.text()

/**
 * Why the service would not answer, as a string of the app's. The service's own words are 繁體 alone, so what is
 * kept on a refused answer is its code; a row kept by a version before this one holds those words there instead,
 * and null leaves them to be shown as they were.
 */
internal fun quotaRefusal(code: String): Int? = when (code) {
    "daily_quota" -> R.string.chat_err_quota_used
    "busy" -> R.string.chat_err_busy
    "too_many_rounds" -> R.string.chat_err_too_many_rounds
    // The model service's own minute is full: ours to deal with, so it is said in our words and the
    // credits are already back. The provider's own message is English and about its own accounting.
    UPSTREAM_BUSY -> R.string.chat_err_upstream_busy
    else -> null
}

/** The service's name for a model service too busy to answer: nothing the user did, and nothing to buy. */
internal const val UPSTREAM_BUSY = "upstream_busy"

private fun AskFailure.Kind?.messageRes(agent: Agent): Int = when (this) {
    AskFailure.Kind.NeedsKey -> if (agent == Agent.Lotus) R.string.chat_err_needs_model_key else R.string.chat_err_needs_key
    AskFailure.Kind.Unauthorized -> R.string.chat_err_unauthorized
    AskFailure.Kind.RateLimited -> R.string.chat_err_rate
    AskFailure.Kind.Unavailable -> R.string.chat_err_unavailable
    AskFailure.Kind.Network -> R.string.chat_err_network
    AskFailure.Kind.Protocol, null -> R.string.chat_err_protocol
}

/** The days or months opened in the time chain, kept as text through a page opened over the conversation. */
private fun <T : Any> openSaver(parse: (String) -> T) = listSaver<SnapshotStateList<T>, String>(
    save = { open -> open.map { it.toString() } },
    restore = { saved -> saved.map(parse).toMutableStateList() },
)

/** As far into the last item as there is to scroll; the list stops at its end. */
private const val END = Int.MAX_VALUE / 2

/** The end of the conversation in view: the bottom of its last message, not only its top. */
private suspend fun toEnd(list: LazyListState, last: Int) = list.scrollToItem(last, END)

/** Where the big 蓮寶 on the day's page is, read only at the tap that opens its page. */
private class HeroPlace {
    /** The top of the layer it is drawn in, in the window. */
    var top = 0f
    var now: () -> LotusFrom? = { null }
}
