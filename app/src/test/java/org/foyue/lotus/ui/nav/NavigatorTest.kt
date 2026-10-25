package org.foyue.lotus.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigatorTest {
    @Test
    fun backPopsWithinATabThenReturnsHomeThenExits() {
        val nav = Navigator()
        nav.select(Tab.Read)
        nav.push(Route.Book("jx"))
        nav.push(Route.Reader("jx-001"))

        assertTrue(nav.back())
        assertEquals(Route.Book("jx"), nav.current.route)
        assertTrue(nav.back())
        assertEquals(Route.Shelf, nav.current.route)
        assertTrue(nav.back())
        assertEquals(Tab.Home, nav.tab)
        assertFalse(nav.back())
    }

    @Test
    fun eachTabKeepsItsPlace() {
        val nav = Navigator()
        nav.push(Route.Reader("jx-001"))
        nav.select(Tab.Nianfo)
        nav.select(Tab.Read)
        assertEquals(Route.Reader("jx-001"), nav.current.route)
    }

    @Test
    fun reselectingATabReturnsToItsRoot() {
        val nav = Navigator()
        nav.push(Route.Book("jx"))
        nav.push(Route.Reader("jx-001"))
        nav.select(Tab.Read)
        assertEquals(Route.Shelf, nav.current.route)
    }

    @Test
    fun replaceSwapsTheTopWithoutGrowingTheStack() {
        val nav = Navigator()
        nav.push(Route.Book("jx"))
        nav.push(Route.Reader("jx-001"))
        nav.replace(Route.Reader("jx-002"))
        assertEquals(Route.Reader("jx-002"), nav.current.route)
        nav.back()
        assertEquals(Route.Book("jx"), nav.current.route)
    }

    @Test
    fun openFreshLandsOnTheTabRootThenTheRoute() {
        val nav = Navigator()
        nav.push(Route.Notes)
        nav.select(Tab.Read)
        nav.openFresh(Route.JournalDay("2026-10-25"))
        assertEquals(Tab.Journal, nav.tab)
        assertEquals(Route.JournalDay("2026-10-25"), nav.current.route)
        nav.back()
        assertEquals(Route.Journal, nav.current.route)
    }

    @Test
    fun pushingTheSameRouteTwiceIsIgnored() {
        val nav = Navigator()
        nav.push(Route.Book("jx"))
        nav.push(Route.Book("jx"))
        nav.back()
        assertEquals(Route.Shelf, nav.current.route)
    }
}
