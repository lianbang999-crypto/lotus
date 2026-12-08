package org.foyue.lotus.feature.journal

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.LotusApp
import org.foyue.lotus.core.today
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Ends, stretches of days, a skipped day and the way back from a delete, in the real database; what it stored is taken away again. */
@RunWith(AndroidJUnit4::class)
class StretchAndUndoTest {
    private val c = ApplicationProvider.getApplicationContext<LotusApp>().container
    private val from: LocalDate = c.time.today().plusDays(40)
    private val made = mutableListOf<Record>()

    @After
    fun cleanUp() = runBlocking { made.forEach { c.agenda.delete(it) } }

    private fun stored(type: RecordType, title: String, change: (Record) -> Record = { it }): Record = runBlocking {
        change(c.agenda.create(type, from).copy(title = title)).also {
            c.agenda.save(it)
            made += it
        }
    }

    private fun on(day: LocalDate, title: String): Occurrence? = runBlocking {
        c.agenda.occurrences(day, day).first().firstOrNull { it.item.title == title }
    }

    @Test
    fun anEndIsKept() = runBlocking {
        stored(RecordType.Event, "EndOne") { it.copy(time = 14 * 60, endTime = 16 * 60) }
        assertEquals(16 * 60, on(from, "EndOne")?.item?.endTime)
    }

    @Test
    fun aStretchIsOnEachOfItsDaysAndNoOther() = runBlocking {
        val last = from.plusDays(6)
        stored(RecordType.Event, "StretchOne") { it.copy(endDate = last.toString()) }
        assertEquals(null, on(from.minusDays(1), "StretchOne"))
        assertEquals(from, on(from, "StretchOne")?.day)
        assertEquals(from.plusDays(3), on(from.plusDays(3), "StretchOne")?.day)
        assertEquals(last, on(last, "StretchOne")?.day)
        assertEquals(null, on(last.plusDays(1), "StretchOne"))
        // Asked only about days inside it, it is still found.
        val inside = c.agenda.occurrences(from.plusDays(2), from.plusDays(3)).first().filter { it.item.title == "StretchOne" }
        assertEquals(listOf(from.plusDays(2), from.plusDays(3)), inside.map { it.day })
    }

    @Test
    fun oneDayOfARepeatCanBeSkippedAndComeBack() = runBlocking {
        val item = stored(RecordType.Event, "SkipOne") { it.copy(repeat = Repeat.Weekly) }
        val next = from.plusWeeks(1)
        val back = c.agenda.delete(item, DeleteScope.Only, next)
        assertEquals(null, on(next, "SkipOne"))
        // The rule goes on either side of it.
        assertEquals(from, on(from, "SkipOne")?.day)
        assertEquals(next.plusWeeks(1), on(next.plusWeeks(1), "SkipOne")?.day)
        back()
        assertEquals(next, on(next, "SkipOne")?.day)
    }

    @Test
    fun aDeleteComesBackWhole() = runBlocking {
        val item = stored(RecordType.Todo, "RemoveOne")
        c.agenda.save(item, listOf("甲", "乙"))
        c.agenda.setDoneNow(item, from, true)
        val back = c.agenda.delete(item)
        assertEquals(null, on(from, "RemoveOne"))
        back()
        assertTrue(on(from, "RemoveOne")!!.done)
        assertEquals(setOf("甲", "乙"), c.agenda.tags(item.id).toSet())
    }

    @Test
    fun aDeleteFromADayComesBackToo() = runBlocking {
        val item = stored(RecordType.Event, "RemoveTwo") { it.copy(repeat = Repeat.Daily) }
        val cut = from.plusDays(2)
        val back = c.agenda.delete(item, DeleteScope.FromDay, cut)
        assertEquals(from.plusDays(1), on(from.plusDays(1), "RemoveTwo")?.day)
        assertEquals(null, on(cut, "RemoveTwo"))
        back()
        assertEquals(cut, on(cut, "RemoveTwo")?.day)
    }

    @Test
    fun theListHoldsWhatIsNotDoneAndARepeatOnlyOnItsNextDay() = runBlocking {
        val open = stored(RecordType.Todo, "ListOne")
        val every = stored(RecordType.Todo, "ListTwo") { it.copy(repeat = Repeat.Daily) }
        val listed = { runBlocking { c.agenda.undoneTodos().first() } }
        val titles = { listed().map { it.item.title } }
        assertTrue("ListOne" in titles())
        // A daily to-do is here once, on its first day still to do, not on every day it will ever fall.
        assertEquals(listOf(from), listed().filter { it.item.title == "ListTwo" }.map { it.day })
        c.agenda.setDoneNow(every, from, true)
        assertEquals(listOf(from.plusDays(1)), listed().filter { it.item.title == "ListTwo" }.map { it.day })
        c.agenda.setDoneNow(open, from, true)
        assertFalse("ListOne" in titles())
    }

    @Test
    fun aToDoForNoDayIsOnNoDayButInTheList() = runBlocking {
        val none = stored(RecordType.Todo, "NoDayOne") { it.copy(undated = true) }
        assertEquals(null, on(from, "NoDayOne"))
        val listed = c.agenda.undoneTodos().first()
        assertTrue(listed.any { it.item.id == none.id })
        // Ticked, it leaves the list.
        c.agenda.setDoneNow(none, from, true)
        assertFalse(c.agenda.undoneTodos().first().any { it.item.id == none.id })
    }
}
