package org.foyue.lotus.ui

import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.padding
import java.time.LocalDate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import org.foyue.lotus.feature.chat.SidePanel
import org.foyue.lotus.ui.components.LocalShell
import org.foyue.lotus.ui.components.Shell
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.selected
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.PlainTooltip
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.assistant.AssistantDraft
import org.foyue.lotus.feature.journal.QuickAddSheet
import org.foyue.lotus.ui.components.LotusIcons
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.core.ScriptDisplay
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.ScriptMode
import org.foyue.lotus.feature.chat.ChatHistoryScreen
import org.foyue.lotus.feature.chat.ChatScreen
import org.foyue.lotus.feature.home.HomeScreen
import org.foyue.lotus.feature.journal.CategoriesScreen
import org.foyue.lotus.feature.journal.DayScreen
import org.foyue.lotus.feature.journal.DiaryEditorScreen
import org.foyue.lotus.feature.journal.ItemEditorScreen
import org.foyue.lotus.feature.journal.JournalScreen
import org.foyue.lotus.feature.journal.JournalSearchScreen
import org.foyue.lotus.feature.journal.NotesScreen
import org.foyue.lotus.feature.journal.ReflectionScreen
import org.foyue.lotus.feature.nianfo.NianfoScreen
import org.foyue.lotus.feature.nianfo.PracticeScreen
import org.foyue.lotus.feature.reader.BookScreen
import org.foyue.lotus.feature.reader.ReaderScreen
import org.foyue.lotus.feature.reader.SearchScreen
import org.foyue.lotus.feature.reader.ShelfScreen
import org.foyue.lotus.feature.settings.AboutMeScreen
import org.foyue.lotus.feature.settings.SettingsScreen
import org.foyue.lotus.ui.nav.NavEntry
import org.foyue.lotus.ui.nav.Navigator
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.Lotus

@Composable
fun LotusRoot(
    onExit: () -> Unit,
    openDay: String? = null,
    onDayOpened: () -> Unit = {},
    askText: String? = null,
    onAskOpened: () -> Unit = {},
) {
    val nav: Navigator = viewModel()
    val saveable = rememberSaveableStateHolder()
    BackHandler { if (!nav.back()) onExit() }

    // Text brought from another app opens a new conversation with 蓮寶, ready to ask about it.
    LaunchedEffect(askText) {
        if (askText != null) {
            // Empty when called up as the phone's assistant: a fresh chat, the keyboard ready.
            nav.openFresh(Route.Chat(null, Agent.Lotus, shared = askText.ifEmpty { null }))
            onAskOpened()
        }
    }
    LaunchedEffect(openDay) {
        if (openDay != null) {
            nav.openFresh(Route.JournalDay(openDay))
            onDayOpened()
        }
    }

    // Scripture lettering (source / traditional / simplified), applied wherever corpus text is shown.
    val container = LocalAppContainer.current
    val scriptMode by container.settings.script.collectAsStateWithLifecycle(ScriptMode.Source)
    val script by produceState(ScriptDisplay.Source, scriptMode) { value = container.script.display(scriptMode) }

    // Forget the saved UI state of screens that have been popped for good.
    val live = nav.liveKeys
    val known = remember { mutableSetOf<String>() }
    LaunchedEffect(live) {
        (known - live).forEach(saveable::removeState)
        known.retainAll(live)
        known.addAll(live)
    }

    val entry = nav.current
    var quickAdd by rememberSaveable { mutableStateOf(false) }
    // The day the sheet starts on: the journal's open or pressed day; null for today.
    var quickAddDay by rememberSaveable { mutableStateOf<String?>(null) }
    // And a title to start from: a sticker's name when 「記一筆」 is chosen on it.
    var quickAddTitle by rememberSaveable { mutableStateOf<String?>(null) }
    val add: (LocalDate?, String?) -> Unit = { day, title -> quickAddDay = day?.toString(); quickAddTitle = title; quickAdd = true }
    // A day the journal should open to show what was just added there.
    var reveal by remember { mutableStateOf<LocalDate?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var stickerRequest by remember { mutableStateOf(false) }
    // 蓮寶's panel asked for from another tab: the 蓮寶 page opens with it.
    var lotusRequest by remember { mutableStateOf(false) }

    // The side panel, as in Muse: the page slides aside to show it beneath.
    var sideOpen by rememberSaveable { mutableStateOf(false) }
    val side = remember { Animatable(if (sideOpen) 1f else 0f) }
    val scope = rememberCoroutineScope()
    val settle = { open: Boolean ->
        sideOpen = open
        scope.launch { side.animateTo(if (open) 1f else 0f, tween(if (open) 280 else 220, easing = FastOutSlowInEasing)) }
        Unit
    }
    BackHandler(sideOpen) { settle(false) }
    var tabBarHidden by remember { mutableStateOf(false) }
    val shell = remember {
        Shell(openSidePanel = { settle(true) }, openLotus = { nav.openFresh(Route.Home); lotusRequest = true }, hideTabBar = { tabBarHidden = it })
    }

    CompositionLocalProvider(LocalScript provides script, LocalShell provides shell) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Lotus.colors.ground)) {
            val panelWidth = (maxWidth * 0.84f).coerceAtMost(360.dp)
            val panelPx = with(LocalDensity.current) { panelWidth.toPx() }
            if (side.value > 0f) {
                SidePanel(
                    current = nav.tab,
                    onTab = { settle(false); nav.select(it) },
                    onOpen = { id, agent -> settle(false); nav.push(Route.Chat(id, agent, tab = nav.tab)) },
                    onSettings = { settle(false); nav.push(Route.Settings(nav.tab)) },
                    modifier = Modifier
                        .width(panelWidth)
                        // It comes out from a little behind the page, not from the screen's edge.
                        .graphicsLayer { translationX = -(1f - side.value) * panelPx * 0.25f },
                )
            }
            val corner = 28.dp * side.value
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = side.value * panelPx
                        if (side.value > 0f) {
                            shape = RoundedCornerShape(corner)
                            clip = true
                            shadowElevation = 8.dp.toPx() * side.value
                        }
                    },
            ) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        AnimatedContent(
                            targetState = entry,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                            contentKey = { it.key },
                            label = "screen",
                        ) { e ->
                            saveable.SaveableStateProvider(e.key) {
                                CompositionLocalProvider(LocalViewModelStoreOwner provides e) {
                                    Screen(
                                        e, nav, stickerRequest, onStickersOpened = { stickerRequest = false }, onAdd = add,
                                        lotusRequest = lotusRequest, onLotusOpened = { lotusRequest = false },
                                        reveal = reveal, onRevealed = { reveal = null },
                                    )
                                }
                            }
                        }
                        // Above the composer where a page has one, so the note never hides where one types.
                        val composer = entry.route is Route.Home || entry.route is Route.Chat
                        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = if (composer) 76.dp else 8.dp))
                    }
                    AnimatedVisibility(
                        entry.route.showsTabBar && !tabBarHidden,
                        enter = expandVertically(tween(200), expandFrom = Alignment.Top),
                        exit = shrinkVertically(tween(160), shrinkTowards = Alignment.Top),
                    ) {
                        TabBar(nav.tab, nav::select)
                    }
                }
                // While the panel is out the page only takes it back: a tap, or a swipe to the left.
                if (side.value > 0f) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.06f * side.value))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { settle(false) }
                            .draggable(
                                rememberDraggableState { dx -> scope.launch { side.snapTo((side.value + dx / panelPx).coerceIn(0f, 1f)) } },
                                Orientation.Horizontal,
                                onDragStopped = { v -> settle(v > 0f || (v == 0f && side.value > 0.6f)) },
                            ),
                    )
                }
            }
        }
        if (quickAdd) {
            QuickAddSheet(
                onOpen = nav::push,
                onAsk = { nav.push(Route.Chat(null, Agent.Lotus, tab = nav.tab)) },
                onStickers = { nav.openFresh(Route.Journal); stickerRequest = true },
                onDismiss = { quickAdd = false },
                initialDate = quickAddDay?.let(LocalDate::parse),
                initialTitle = quickAddTitle,
                onSaved = { day, name ->
                    // Show where it went: the journal opens that day, the day's own page already lists it,
                    // anywhere else a short note names the day, with a way there.
                    val route = nav.current.route
                    when {
                        route == Route.Journal -> reveal = day
                        route is Route.JournalDay && route.date == day.toString() -> Unit
                        else -> scope.launch {
                            val result = snackbar.showSnackbar(
                                context.getString(R.string.quick_saved, name),
                                context.getString(R.string.quick_saved_open),
                                // It carries a way there, so it stays long enough to reach.
                                duration = SnackbarDuration.Long,
                            )
                            if (result == SnackbarResult.ActionPerformed) nav.push(Route.JournalDay(day.toString()))
                        }
                    }
                },
            )
        }
    }
}

private val Route.showsTabBar: Boolean
    get() = this is Route.Home || this is Route.Shelf || this is Route.Book || this is Route.Nianfo || this is Route.Counter ||
        this is Route.Journal || this is Route.JournalDay

@Composable
private fun Screen(
    entry: NavEntry,
    nav: Navigator,
    stickerRequest: Boolean,
    onStickersOpened: () -> Unit,
    onAdd: (LocalDate?, String?) -> Unit,
    lotusRequest: Boolean,
    onLotusOpened: () -> Unit,
    reveal: LocalDate?,
    onRevealed: () -> Unit,
) {
    when (val r = entry.route) {
        Route.Home -> HomeScreen(
            onOpen = nav::push,
            onSelectTab = nav::select,
            onEditDraft = { nav.push(draftRoute(it, Tab.Home)) },
            onAdd = { onAdd(null, null) },
            openPanel = lotusRequest,
            onPanelOpened = onLotusOpened,
        )
        Route.Shelf -> ShelfScreen(onOpen = nav::push)
        is Route.Book -> BookScreen(r.bookId, onOpen = nav::push, onBack = { nav.back() })
        is Route.Reader -> ReaderScreen(
            articleId = r.articleId,
            jumpTo = r.paragraph,
            onBack = { nav.back() },
            onOpenArticle = { nav.replace(Route.Reader(it, tab = r.tab)) },
            onAsk = { quote, agent -> nav.push(Route.Chat(null, agent, quote, tab = r.tab)) },
        )
        is Route.Chat -> ChatScreen(
            threadId = r.threadId,
            agent = r.agent,
            quote = r.quote,
            shared = r.shared,
            onBack = { nav.back() },
            onOpenSource = { id, p -> nav.push(Route.Reader(id, p, tab = r.tab)) },
            onHistory = { nav.push(Route.ChatHistory(r.tab)) },
            onSettings = { nav.push(Route.Settings(r.tab)) },
            onAboutMe = { nav.push(Route.AboutMe(r.tab)) },
            onOpenDay = { nav.push(Route.JournalDay(it)) },
            onEditDraft = { nav.push(draftRoute(it, r.tab)) },
            onAdd = { onAdd(null, null) },
        )
        is Route.ChatHistory -> ChatHistoryScreen(
            onOpen = { id, agent -> nav.replace(Route.Chat(id, agent, tab = r.tab)) },
            onBack = { nav.back() },
        )
        is Route.Settings -> SettingsScreen(onBack = { nav.back() }, onAboutMe = { nav.push(Route.AboutMe(r.tab)) })
        is Route.AboutMe -> AboutMeScreen(onBack = { nav.back() })
        Route.Search -> SearchScreen(onOpen = nav::push, onBack = { nav.back() })
        Route.Nianfo -> PracticeScreen(onOpen = nav::push)
        Route.Counter -> NianfoScreen(onBack = { nav.back() })
        Route.Journal -> JournalScreen(
            onOpen = nav::push,
            onSelectTab = nav::select,
            onAdd = onAdd,
            openStickers = stickerRequest,
            onStickersOpened = onStickersOpened,
            reveal = reveal,
            onRevealed = onRevealed,
        )
        is Route.JournalDay -> DayScreen(
            date = r.date,
            onBack = { nav.back() },
            onOpen = nav::push,
            onGoToDay = { nav.replace(Route.JournalDay(it.toString())) },
            onSelectTab = nav::select,
            onAdd = { onAdd(LocalDate.parse(r.date), null) },
            onNote = { onAdd(LocalDate.parse(r.date), it) },
        )
        is Route.JournalItem -> ItemEditorScreen(r.itemId, r.date, onDone = { nav.back() }, draft = r.draft, preset = r.preset)
        is Route.Reflection -> ReflectionScreen(r.date, onBack = { nav.back() })
        is Route.Diary -> DiaryEditorScreen(r.recordId, r.date, onDone = { nav.back() }, draft = r.draft, note = r.note)
        Route.Notes -> NotesScreen(onOpen = nav::push, onBack = { nav.back() })
        Route.Categories -> CategoriesScreen(onBack = { nav.back() })
        Route.JournalSearch -> JournalSearchScreen(onOpen = nav::push, onBack = { nav.back() })
    }
}

/**
 * Four icons and no words, as in Muse: 蓮寶, 功課, 手帳, 經藏. The one in view is solid, the others
 * outlined. Each says its name to TalkBack and shows it on a long press. Adding anything moved to
 * the 「＋」 in the composer and the journal header.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding()
                .height(56.dp)
                // As in Muse, the icons gather in from the edges.
                .padding(horizontal = 32.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (tab in TabOrder) {
                val look = tab.look()
                val on = tab == selected
                val label = stringResource(look.label)
                val tip = rememberTooltipState()
                val scope = rememberCoroutineScope()
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                        tooltip = { PlainTooltip { Text(label) } },
                        state = tip,
                        enableUserInput = false,
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .combinedClickable(
                                    role = Role.Tab,
                                    onLongClick = { scope.launch { tip.show() } },
                                    onClick = { onSelect(tab) },
                                )
                                .semantics { contentDescription = label; this.selected = on },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(if (on) look.selected else look.icon, null, tint = if (on) Lotus.colors.ink else Lotus.colors.iconFaint, modifier = Modifier.size(26.dp))
                        }
                    }
                }
            }
        }
    }
}

/** The bar's order, and the side panel's: the conversation first, then what 蓮寶 keeps for you. */
internal val TabOrder = listOf(Tab.Home, Tab.Nianfo, Tab.Journal, Tab.Read)

/** A tab's outlined and solid icons and its name. */
internal class TabLook(val icon: ImageVector, val selected: ImageVector, @StringRes val label: Int)

internal fun Tab.look(): TabLook = when (this) {
    Tab.Home -> TabLook(LotusIcons.Lotus, LotusIcons.LotusSelected, R.string.tab_home)
    Tab.Read -> TabLook(LotusIcons.Book, LotusIcons.BookSelected, R.string.tab_read)
    Tab.Nianfo -> TabLook(LotusIcons.Practice, LotusIcons.PracticeSelected, R.string.tab_practice)
    Tab.Journal -> TabLook(LotusIcons.Journal, LotusIcons.JournalSelected, R.string.tab_journal)
}

/** Where a change 蓮寶 proposed is opened to be adjusted: the diary or note editor, or the item editor. */
private fun draftRoute(d: AssistantDraft, tab: Tab): Route {
    val date = d.preview.date ?: java.time.LocalDate.now().toString()
    return when (RecordType.of(d.preview.type.orEmpty())) {
        RecordType.Diary, RecordType.Note -> Route.Diary(d.preview.id, date, d, note = d.preview.type == RecordType.Note.id, tab = tab)
        else -> Route.JournalItem(d.preview.id, date, d, tab = tab)
    }
}
