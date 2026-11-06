package org.foyue.lotus.ui.nav

import androidx.compose.runtime.Stable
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

enum class Tab { Home, Read, Nianfo, Journal }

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
    data object PracticeRecords : Route { override val tab = Tab.Nianfo }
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
    ) : Route
    /** The books one may download, opened from the 閱讀 shelf. */
    data object Library : Route { override val tab = Tab.Read }
    data object Categories : Route { override val tab = Tab.Journal }
    data object JournalSearch : Route { override val tab = Tab.Journal }

    // Screens reachable from several tabs open on the tab they were opened from,
    // so Back returns to where the user was.
    data class Reader(val articleId: String, val paragraph: Int? = null, override val tab: Tab = Tab.Read) : Route
    data class Chat(
        val threadId: String?,
        val agent: Agent,
        val quote: Quote? = null,
        override val tab: Tab = Tab.Home,
        /** Text chosen or shared in another app, put in the input to ask about. */
        val shared: String? = null,
    ) : Route
    data class Settings(override val tab: Tab = Tab.Home) : Route
    data class AboutMe(override val tab: Tab = Tab.Home) : Route

    companion object {
        fun root(tab: Tab): Route = when (tab) {
            Tab.Home -> Home
            Tab.Read -> Shelf
            Tab.Nianfo -> Nianfo
            Tab.Journal -> Journal
        }
    }
}

/** Editors rise from the foot of the screen, as Lifebear's do; every other page comes in from the side. */
val Route.rises: Boolean get() = this is Route.JournalItem || this is Route.Diary || this is Route.Reflection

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
@Stable
class Navigator : ViewModel() {
    private val stacks: Map<Tab, MutableList<NavEntry>> =
        Tab.entries.associateWith { mutableStateListOf(NavEntry(Route.root(it))) }

    var tab by mutableStateOf(Tab.Home)
        private set

    val current: NavEntry get() = stacks.getValue(tab).last()

    /** Entries of every tab that are still alive, for state holders that must outlive tab switches. */
    val liveKeys: Set<String> get() = stacks.values.flatten().mapTo(HashSet()) { it.key }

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
