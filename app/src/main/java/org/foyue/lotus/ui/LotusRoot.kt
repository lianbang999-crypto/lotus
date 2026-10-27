package org.foyue.lotus.ui

import androidx.activity.compose.BackHandler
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
import org.foyue.lotus.feature.reader.BookScreen
import org.foyue.lotus.feature.reader.ReaderScreen
import org.foyue.lotus.feature.reader.SearchScreen
import org.foyue.lotus.feature.reader.ShelfScreen
import org.foyue.lotus.feature.settings.AboutMeScreen
import org.foyue.lotus.feature.settings.SettingsScreen
import org.foyue.lotus.ui.components.Hairline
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
            nav.openFresh(Route.Chat(null, Agent.Lotus, shared = askText))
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
    var stickerRequest by remember { mutableStateOf(false) }
    CompositionLocalProvider(LocalScript provides script) {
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
                            Screen(e, nav, stickerRequest, onStickersOpened = { stickerRequest = false }, onAdd = { quickAdd = true })
                        }
                    }
                }
            }
            if (entry.route.showsTabBar) {
                TabBar(nav.tab, nav::select)
            }
        }
        if (quickAdd) {
            QuickAddSheet(
                onOpen = nav::push,
                onAsk = { nav.push(Route.Chat(null, Agent.Lotus, tab = nav.tab)) },
                onStickers = { nav.openFresh(Route.Journal); stickerRequest = true },
                onDismiss = { quickAdd = false },
            )
        }
    }
}

private val Route.showsTabBar: Boolean
    get() = this is Route.Home || this is Route.Shelf || this is Route.Book || this is Route.Nianfo ||
        this is Route.Journal || this is Route.JournalDay

@Composable
private fun Screen(entry: NavEntry, nav: Navigator, stickerRequest: Boolean, onStickersOpened: () -> Unit, onAdd: () -> Unit) {
    when (val r = entry.route) {
        Route.Home -> HomeScreen(onOpen = nav::push, onSelectTab = nav::select, onEditDraft = { nav.push(draftRoute(it, Tab.Home)) }, onAdd = onAdd)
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
            onAdd = onAdd,
        )
        is Route.ChatHistory -> ChatHistoryScreen(
            onOpen = { id, agent -> nav.replace(Route.Chat(id, agent, tab = r.tab)) },
            onBack = { nav.back() },
        )
        is Route.Settings -> SettingsScreen(onBack = { nav.back() }, onAboutMe = { nav.push(Route.AboutMe(r.tab)) })
        is Route.AboutMe -> AboutMeScreen(onBack = { nav.back() })
        Route.Search -> SearchScreen(onOpen = nav::push, onBack = { nav.back() })
        Route.Nianfo -> NianfoScreen()
        Route.Journal -> JournalScreen(onOpen = nav::push, onSelectTab = nav::select, onAdd = onAdd, openStickers = stickerRequest, onStickersOpened = onStickersOpened)
        is Route.JournalDay -> DayScreen(
            date = r.date,
            onBack = { nav.back() },
            onOpen = nav::push,
            onGoToDay = { nav.replace(Route.JournalDay(it.toString())) },
            onSelectTab = nav::select,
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
 * Four icons and no words, as in Muse: 蓮寶, 念佛, 手帳, 經藏. Each says its name to TalkBack and
 * shows it on a long press. Adding anything moved to the 「＋」 in the composer and the journal header.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    Column {
        Hairline()
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding()
                .height(56.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (tab in TabOrder) {
                val (icon, filled, labelRes) = tab.look()
                val on = tab == selected
                val label = stringResource(labelRes)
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
                            Icon(if (on) filled else icon, null, tint = if (on) Lotus.colors.ink else Lotus.colors.inkFaint, modifier = Modifier.size(26.dp))
                        }
                    }
                }
            }
        }
    }
}

/** The bar's order: the conversation first, then what 蓮寶 keeps for you. */
private val TabOrder = listOf(Tab.Home, Tab.Nianfo, Tab.Journal, Tab.Read)

private fun Tab.look(): Triple<ImageVector, ImageVector, Int> = when (this) {
    Tab.Home -> Triple(LotusIcons.Lotus, LotusIcons.LotusSelected, R.string.tab_home)
    Tab.Read -> Triple(LotusIcons.Book, LotusIcons.BookSelected, R.string.tab_read)
    Tab.Nianfo -> Triple(LotusIcons.Mala, LotusIcons.MalaSelected, R.string.tab_nianfo)
    Tab.Journal -> Triple(LotusIcons.Notebook, LotusIcons.NotebookSelected, R.string.tab_journal)
}

/** Where a change 蓮寶 proposed is opened to be adjusted: the diary or note editor, or the item editor. */
private fun draftRoute(d: AssistantDraft, tab: Tab): Route {
    val date = d.preview.date ?: java.time.LocalDate.now().toString()
    return when (RecordType.of(d.preview.type.orEmpty())) {
        RecordType.Diary, RecordType.Note -> Route.Diary(d.preview.id, date, d, note = d.preview.type == RecordType.Note.id, tab = tab)
        else -> Route.JournalItem(d.preview.id, date, d, tab = tab)
    }
}
