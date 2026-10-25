package org.foyue.lotus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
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
import org.foyue.lotus.feature.journal.DayScreen
import org.foyue.lotus.feature.journal.DiaryEditorScreen
import org.foyue.lotus.feature.journal.ItemEditorScreen
import org.foyue.lotus.feature.journal.JournalScreen
import org.foyue.lotus.feature.journal.NotesScreen
import org.foyue.lotus.feature.journal.ReflectionScreen
import org.foyue.lotus.feature.nianfo.NianfoScreen
import org.foyue.lotus.feature.reader.BookScreen
import org.foyue.lotus.feature.reader.ReaderScreen
import org.foyue.lotus.feature.reader.SearchScreen
import org.foyue.lotus.feature.reader.ShelfScreen
import org.foyue.lotus.feature.settings.SettingsScreen
import org.foyue.lotus.ui.components.BeadsIcon
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.nav.NavEntry
import org.foyue.lotus.ui.nav.Navigator
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.Lotus

@Composable
fun LotusRoot(onExit: () -> Unit, openDay: String? = null, onDayOpened: () -> Unit = {}) {
    val nav: Navigator = viewModel()
    val saveable = rememberSaveableStateHolder()
    BackHandler { if (!nav.back()) onExit() }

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
                            Screen(e, nav)
                        }
                    }
                }
            }
            if (entry.route.showsTabBar) {
                TabBar(nav.tab, nav::select)
            }
        }
    }
}

private val Route.showsTabBar: Boolean
    get() = this is Route.Home || this is Route.Shelf || this is Route.Book || this is Route.Nianfo ||
        this is Route.Journal || this is Route.JournalDay

@Composable
private fun Screen(entry: NavEntry, nav: Navigator) {
    when (val r = entry.route) {
        Route.Home -> HomeScreen(onOpen = nav::push, onSelectTab = nav::select)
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
            onBack = { nav.back() },
            onOpenSource = { id, p -> nav.push(Route.Reader(id, p, tab = r.tab)) },
            onHistory = { nav.push(Route.ChatHistory(r.tab)) },
            onSettings = { nav.push(Route.Settings(r.tab)) },
            onOpenDay = { nav.push(Route.JournalDay(it)) },
            onEditDraft = { d ->
                val date = d.preview.date ?: java.time.LocalDate.now().toString()
                when (RecordType.of(d.preview.type.orEmpty())) {
                    RecordType.Diary, RecordType.Note ->
                        nav.push(Route.Diary(d.preview.id, date, d, note = d.preview.type == RecordType.Note.id, tab = r.tab))
                    else -> nav.push(Route.JournalItem(d.preview.id, date, d, tab = r.tab))
                }
            },
        )
        is Route.ChatHistory -> ChatHistoryScreen(
            onOpen = { id, agent -> nav.replace(Route.Chat(id, agent, tab = r.tab)) },
            onBack = { nav.back() },
        )
        is Route.Settings -> SettingsScreen(onBack = { nav.back() })
        Route.Search -> SearchScreen(onOpen = nav::push, onBack = { nav.back() })
        Route.Nianfo -> NianfoScreen()
        Route.Journal -> JournalScreen(onOpen = nav::push)
        is Route.JournalDay -> DayScreen(
            date = r.date,
            onBack = { nav.back() },
            onOpen = nav::push,
            onGoToDay = { nav.replace(Route.JournalDay(it.toString())) },
            onSelectTab = nav::select,
        )
        is Route.JournalItem -> ItemEditorScreen(r.itemId, r.date, onDone = { nav.back() }, draft = r.draft)
        is Route.Reflection -> ReflectionScreen(r.date, onBack = { nav.back() })
        is Route.Diary -> DiaryEditorScreen(r.recordId, r.date, onDone = { nav.back() }, draft = r.draft, note = r.note)
        Route.Notes -> NotesScreen(onOpen = nav::push, onBack = { nav.back() })
    }
}

@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    Column {
        Hairline()
        NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
            Tab.entries.forEach { tab ->
                val (icon, label) = tab.look()
                NavigationBarItem(
                    selected = tab == selected,
                    onClick = { onSelect(tab) },
                    icon = { Icon(icon, contentDescription = null) },
                    label = { Text(stringResource(label), style = MaterialTheme.typography.labelMedium) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Lotus.colors.lotus,
                        selectedTextColor = Lotus.colors.lotus,
                        indicatorColor = Lotus.colors.lotusSoft,
                        unselectedIconColor = Lotus.colors.inkFaint,
                        unselectedTextColor = Lotus.colors.inkFaint,
                    ),
                )
            }
        }
    }
}

private fun Tab.look(): Pair<ImageVector, Int> = when (this) {
    Tab.Home -> Icons.Outlined.Spa to R.string.tab_home
    Tab.Read -> Icons.AutoMirrored.Outlined.MenuBook to R.string.tab_read
    Tab.Nianfo -> BeadsIcon to R.string.tab_nianfo
    Tab.Journal -> Icons.Outlined.CalendarMonth to R.string.tab_journal
}
