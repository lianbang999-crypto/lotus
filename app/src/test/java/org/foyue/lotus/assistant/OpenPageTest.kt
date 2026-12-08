package org.foyue.lotus.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** The doors 蓮寶 may leave under an answer: a short closed list, and a day only for the journal. */
class OpenPageTest {
    @Test
    fun aPageOnTheListOpens() {
        assertEquals(OpenPage(OpenPage.Page.Todos), OpenPage.of("""{"page":"todos"}"""))
        assertEquals(OpenPage(OpenPage.Page.Counter), OpenPage.of("""{"page":" counter "}"""))
        assertEquals(OpenPage(OpenPage.Page.AboutMe), OpenPage.of("""{"page":"about_me"}"""))
    }

    @Test
    fun aPageThatIsNotOnTheListIsNoDoor() {
        assertNull(OpenPage.of("""{"page":"ledger"}"""))
        assertNull(OpenPage.of("""{"page":""}"""))
        assertNull(OpenPage.of("{}"))
        assertNull(OpenPage.of("不是 JSON"))
    }

    @Test
    fun aDayBelongsToTheJournalAlone() {
        assertEquals(
            OpenPage(OpenPage.Page.JournalDay, LocalDate.of(2026, 12, 15)),
            OpenPage.of("""{"page":"journal_day","date":"2026-12-15"}"""),
        )
        // On any other page a day says nothing, so it is dropped rather than carried about.
        assertEquals(OpenPage(OpenPage.Page.Todos), OpenPage.of("""{"page":"todos","date":"2026-12-15"}"""))
        // A day that is not a day is no reason to shut the door: the journal opens on today.
        assertEquals(OpenPage(OpenPage.Page.JournalDay), OpenPage.of("""{"page":"journal_day","date":"下週一"}"""))
    }
}
