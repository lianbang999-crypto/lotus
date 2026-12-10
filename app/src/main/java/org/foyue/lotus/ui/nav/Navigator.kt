package org.foyue.lotus.ui.nav

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.Flow
import org.foyue.lotus.assistant.OpenPage
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.ask.Quote
import org.foyue.lotus.assistant.AssistantDraft
import org.foyue.lotus.assistant.Preview
import java.util.UUID

enum class Tab { Home, Read, Nianfo, Journal, Listen }

sealed interface Route {
    val tab: Tab

    data object Home : Route { override val tab = Tab.Home }
    data object Shelf : Route { override val tab = Tab.Read }
    data class Book(val bookId: String) : Route { override val tab = Tab.Read }
    data object Search : Route { override val tab = Tab.Read }
    /** The 功課 tab's page; the counter opens from it. */
    data object Nianfo : Route { override val tab = Tab.Nianfo }
    data class Counter(override val tab: Tab = Tab.Nianfo) : Route
    /** Every 功課 by month: what was counted each day and which 定課 were done. */
    /** 功課記錄, on [month] (yyyy-MM) when a day asked for it, else this month. */
    data class PracticeRecords(val month: String? = null) : Route { override val tab = Tab.Nianfo }
    data object Journal : Route { override val tab = Tab.Journal }
    /** A day to show: the journal opens with its drawer on it (`LotusRoot` turns it into that); never a page. */
    data class JournalDay(val date: String) : Route { override val tab = Tab.Journal }
    /**
     * [draft] pre-fills the editor from one of 蓮寶's cards; saving answers that card.
     * A draft opens on the chat's tab, so saving returns to the conversation.
     */
    data class JournalItem(
        val itemId: String?,
        val date: String,
        val draft: AssistantDraft? = null,
        override val tab: Tab = Tab.Journal,
        /** Values for a new item, e.g. from the quick-add sheet. */
        val preset: Preview? = null,
    ) : Route
    data class Reflection(val date: String, override val tab: Tab = Tab.Journal) : Route
    /** A diary entry, or with [note] a free reading note (one not tied to a passage). */
    data class Diary(
        val recordId: String?,
        val date: String,
        val draft: AssistantDraft? = null,
        val note: Boolean = false,
        override val tab: Tab = Tab.Journal,
        /** Words to start a new page with, brought from quick add when 日記 was chosen there. */
        val text: String? = null,
    ) : Route
    /** The books one may download, opened from the 閱讀 shelf. */
    data object Library : Route { override val tab = Tab.Read }
    data object Categories : Route { override val tab = Tab.Journal }
    data object JournalSearch : Route { override val tab = Tab.Journal }
    data object JournalTodos : Route { override val tab = Tab.Journal }

    /** The 聽 tab's page: the series, by kind. */
    data object Listen : Route { override val tab = Tab.Listen }
    data class ListenSeries(val seriesId: String) : Route { override val tab = Tab.Listen }
    /** The whole player, opened from the small bar or the playing note. */
    data object ListenPlayer : Route { override val tab = Tab.Listen }

    // Screens reachable from several tabs open on the tab they were opened from,
    // so Back returns to where the user was.
    /**
     * [recite]: opened for 讀誦, the original alone, large, a page at a time.
     * [paired]: opened from a citation, where the quote is 文言 and its 白話 stands beside it (文白對照),
     * for this opening only; the switch at the top is the reader's own as ever.
     */
    data class Reader(
        val articleId: String,
        val paragraph: Int? = null,
        override val tab: Tab = Tab.Read,
        val recite: Boolean = false,
        val paired: Boolean = false,
    ) : Route
    data class Chat(
        val threadId: String?,
        val agent: Agent,
        val quote: Quote? = null,
        override val tab: Tab = Tab.Home,
        /** Text chosen or shared in another app, put in the input to ask about. */
        val shared: String? = null,
    ) : Route
    /** Settings; [feedback] opens it at 意見回饋, as after a crash. */
    data class Settings(override val tab: Tab = Tab.Home, val feedback: Boolean = false) : Route
    /**
     * 商店, a section of its own: the credits held, what they are exchanged for, the packs, a redeem code and the record.
     * [market]: opened from the 放生池's market, so that once credits have come it leads back there.
     */
    data class Shop(override val tab: Tab = Tab.Home, val market: Boolean = false) : Route
    /** The 放生池, opened from the 功課 page or the shop: one picture to be touched, full-screen as the counter is. */
    data class Pond(override val tab: Tab = Tab.Home) : Route
    /** The 放生池's market: a stall to buy one more pail or handful from, and its creatures told of. */
    data class PondMarket(override val tab: Tab = Tab.Home) : Route
    /** The 放生池's places as a map, opening in turn as creatures are let go. */
    data class PondMap(override val tab: Tab = Tab.Home) : Route
    data class AboutMe(override val tab: Tab = Tab.Home) : Route

    companion object {
        fun root(tab: Tab): Route = when (tab) {
            Tab.Home -> Home
            Tab.Read -> Shelf
            Tab.Nianfo -> Nianfo
            Tab.Journal -> Journal
            Tab.Listen -> Listen
        }
    }
}

/**
 * Where a door 蓮寶 left under an answer goes ([OpenPage]). The page is one of a short closed list,
 * so a door always leads somewhere that exists; it opens inside [tab], the tab the talk is on.
 */
fun routeOf(door: OpenPage, tab: Tab, today: java.time.LocalDate): Route = when (door.page) {
    OpenPage.Page.JournalDay -> Route.JournalDay((door.date ?: today).toString())
    OpenPage.Page.Todos -> Route.JournalTodos
    OpenPage.Page.Counter -> Route.Counter(tab)
    OpenPage.Page.PracticeRecords -> Route.PracticeRecords()
    OpenPage.Page.Library -> Route.Library
    OpenPage.Page.AboutMe -> Route.AboutMe(tab)
    OpenPage.Page.Listen -> Route.Listen
}

/** Editors rise from the foot of the screen, as Lifebear's do; every other page comes in from the side. */
/** Where on the screen the 功課 tab's window last tapped lies: its page opens out of there and goes back into it. */
object StageOrigin {
    var value: androidx.compose.ui.graphics.TransformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
}

/** Where in the 放生池 its market and its map were opened from (the pail or the jar; the boat; the map's stall). */
object SceneOrigin {
    var market: androidx.compose.ui.graphics.TransformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
    var map: androidx.compose.ui.graphics.TransformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
}

/** A place of the 放生池 reached by walking: it opens out of what was touched, at a breath (`BREATH_MS`). */
val Route.opensInScene: Boolean get() = this is Route.PondMarket || this is Route.PondMap

val Route.sceneOrigin: androidx.compose.ui.graphics.TransformOrigin
    get() = if (this is Route.PondMap) SceneOrigin.map else SceneOrigin.market

/** A page that opens out of a window on the 功課 tab. */
val Route.opensFromWindow: Boolean get() = this is Route.Counter || (this is Route.Reflection && tab == Tab.Nianfo)

val Route.rises: Boolean get() = this is Route.JournalItem || this is Route.Diary || this is Route.Reflection || this is Route.ListenPlayer

/**
 * One screen on a back stack. Owns the ViewModels created inside it; they are cleared when it is popped.
 * [depth] is its place on the stack, so a move between two entries knows whether it went forward or back.
 */
class NavEntry(val route: Route, val depth: Int = 0) : ViewModelStoreOwner {
    val key: String = UUID.randomUUID().toString()
    override val viewModelStore = ViewModelStore()
}

/**
 * Per-tab back stacks, like a phone's bottom-navigation apps: switching tabs keeps
 * each tab's place; Back pops within the tab, then returns to Home.
 */
/** Tabs tapped again while already on their first page; the page on show goes back to its start. */
val LocalTabReselected = staticCompositionLocalOf<Flow<Tab>> { emptyFlow() }

/** Runs [action] when [tab] is tapped again, as Muse's tab rail does; a newer tap replaces one still moving. */
@Composable
fun OnTabReselected(tab: Tab, action: suspend () -> Unit) {
    val taps = LocalTabReselected.current
    val current = rememberUpdatedState(action)
    LaunchedEffect(taps, tab) { taps.filter { it == tab }.collectLatest { current.value() } }
}

/** Back to the top of a list: a glide from close by, however far down it was. */
suspend fun LazyListState.glideToTop() = glideTo(0)

/** To item [index], however far: the last stretch moves, and whatever lies beyond it is simply skipped. */
suspend fun LazyListState.glideTo(index: Int) {
    if (firstVisibleItemIndex > index + GLIDE_ITEMS) scrollToItem(index + GLIDE_ITEMS)
    else if (firstVisibleItemIndex < index - GLIDE_ITEMS) scrollToItem(index - GLIDE_ITEMS)
    animateScrollToItem(index)
}

private const val GLIDE_ITEMS = 6

@Stable
class Navigator : ViewModel() {
    private val stacks: Map<Tab, MutableList<NavEntry>> =
        Tab.entries.associateWith { mutableStateListOf(NavEntry(Route.root(it))) }

    var tab by mutableStateOf(Tab.Home)
        private set

    val current: NavEntry get() = stacks.getValue(tab).last()

    /** The page under this one on its tab, which a back gesture uncovers; none on a tab's first page. */
    val beneath: NavEntry? get() = stacks.getValue(tab).let { if (it.size > 1) it[it.lastIndex - 1] else null }

    /** Entries of every tab that are still alive, for state holders that must outlive tab switches. */
    val liveKeys: Set<String> get() = stacks.values.flatten().mapTo(HashSet()) { it.key }

    private val reselects = MutableSharedFlow<Tab>(extraBufferCapacity = 1)

    /** See [LocalTabReselected]. */
    val reselected: Flow<Tab> = reselects.asSharedFlow()

    /**
     * A tap on the tab bar: another tab opens where it was left; the tab on show goes back to its
     * first page; already there, that page goes back to its start.
     */
    fun tap(target: Tab) {
        when {
            target != tab -> tab = target
            stacks.getValue(target).size > 1 -> popToRoot(target)
            else -> reselects.tryEmit(target)
        }
    }

    fun select(target: Tab) {
        if (target == tab) {
            popToRoot(target)
        } else {
            tab = target
        }
    }

    fun push(route: Route) {
        if (route.tab != tab) tab = route.tab
        val stack = stacks.getValue(route.tab)
        if (stack.last().route == route) return
        stack.add(NavEntry(route, stack.size))
    }

    /** Opens [route] on its tab's root, e.g. a day from a reminder, so Back leads to the calendar. */
    fun openFresh(route: Route) {
        tab = route.tab
        popToRoot(route.tab)
        push(route)
    }

    /** Replaces the top entry, e.g. moving to the next article without growing the stack. */
    fun replace(route: Route) {
        val stack = stacks.getValue(tab)
        if (stack.size == 1) return push(route)
        stack.removeAt(stack.lastIndex).viewModelStore.clear()
        stack.add(NavEntry(route, stack.size))
    }

    /** Returns false when there is nothing left to go back to and the app should close. */
    fun back(): Boolean {
        val stack = stacks.getValue(tab)
        return when {
            stack.size > 1 -> {
                stack.removeAt(stack.lastIndex).viewModelStore.clear()
                true
            }
            tab != Tab.Home -> {
                tab = Tab.Home
                true
            }
            else -> false
        }
    }

    private fun popToRoot(target: Tab) {
        val stack = stacks.getValue(target)
        while (stack.size > 1) stack.removeAt(stack.lastIndex).viewModelStore.clear()
    }

    override fun onCleared() {
        stacks.values.flatten().forEach { it.viewModelStore.clear() }
    }
}
