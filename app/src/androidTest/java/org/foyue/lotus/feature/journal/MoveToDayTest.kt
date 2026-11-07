package org.foyue.lotus.feature.journal

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.LotusApp
import org.foyue.lotus.core.today
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** A row carried to another day, in the real database; what it stored is taken away again. */
@RunWith(AndroidJUnit4::class)
class MoveToDayTest {
    private val c = ApplicationProvider.getApplicationContext<LotusApp>().container
    private val from: LocalDate = c.time.today().plusDays(40)
    private val to: LocalDate = from.plusDays(3)
    private val made = mutableListOf<Record>()

    @After
    fun cleanUp() = runBlocking { made.forEach { c.agenda.delete(it) } }

    private fun stored(type: RecordType, title: String): Record = runBlocking {
        c.agenda.create(type, from).copy(title = title).also {
            c.agenda.save(it)
            made += it
        }
    }

    private fun on(day: LocalDate, title: String): Occurrence? = runBlocking {
        c.agenda.occurrences(day, day).first().firstOrNull { it.item.title == title }
    }

    @Test
    fun itLeavesItsDayAndStandsOnTheOther() = runBlocking {
        val item = stored(RecordType.Event, "MoveOne")
        val moved = c.agenda.moveToDay(item, to, done = false)
        assertEquals(to.toString(), moved.date)
        assertEquals(null, on(from, "MoveOne"))
        assertEquals(to, on(to, "MoveOne")?.day)
    }

    @Test
    fun aDoneMarkGoesWithIt() = runBlocking {
        val item = stored(RecordType.Todo, "MoveTwo")
        c.agenda.setDoneNow(item, from, true)
        assertTrue(on(from, "MoveTwo")!!.done)
        val moved = c.agenda.moveToDay(item, to, done = true)
        assertTrue(on(to, "MoveTwo")!!.done)
        // Carried back, the mark comes too, and none is left where it was.
        val back = c.agenda.moveToDay(moved, from, done = true)
        assertEquals(from.toString(), back.date)
        assertTrue(on(from, "MoveTwo")!!.done)
        assertEquals(null, on(to, "MoveTwo"))
    }

    @Test
    fun anUndoneOneStaysUndone() = runBlocking {
        val item = stored(RecordType.Todo, "MoveThree")
        c.agenda.moveToDay(item, to, done = false)
        assertFalse(on(to, "MoveThree")!!.done)
    }
}
