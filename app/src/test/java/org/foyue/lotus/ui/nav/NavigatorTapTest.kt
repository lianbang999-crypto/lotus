package org.foyue.lotus.ui.nav

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NavigatorTapTest {
    @Test
    fun anotherTabOpensWithoutMovingItsPage() = runTest(UnconfinedTestDispatcher()) {
        val nav = Navigator()
        val heard = mutableListOf<Tab>()
        backgroundScope.launch { nav.reselected.collect { heard += it } }
        nav.tap(Tab.Read)
        assertEquals(Tab.Read, nav.tab)
        assertEquals(emptyList<Tab>(), heard)
    }

    @Test
    fun aDeepTabGoesToItsFirstPageThenToItsStart() = runTest(UnconfinedTestDispatcher()) {
        val nav = Navigator()
        val heard = mutableListOf<Tab>()
        backgroundScope.launch { nav.reselected.collect { heard += it } }
        nav.tap(Tab.Read)
        nav.push(Route.Search)
        nav.tap(Tab.Read)
        assertEquals(Route.Shelf, nav.current.route)
        assertEquals(emptyList<Tab>(), heard)
        nav.tap(Tab.Read)
        assertEquals(listOf(Tab.Read), heard)
    }
}
