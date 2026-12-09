package org.foyue.lotus.feature.journal

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.data.CounterSettings
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.corpus.CorpusStore
import org.foyue.lotus.data.LotusDatabase
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordDone
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.RecitationSession
import org.foyue.lotus.data.RecordSkip
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.data.Virtue
import org.foyue.lotus.data.VirtueState
import org.foyue.lotus.reminder.Reminders
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** The journal's queries and writes against a real (in-memory) Room database. */
@RunWith(AndroidJUnit4::class)
class AgendaTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val zone = ZoneId.of("Asia/Shanghai")
    private val time = TimeSource { ZonedDateTime.of(2026, 10, 25, 6, 0, 0, 0, zone) }
    private lateinit var db: LotusDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(context, LotusDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    private fun TestScope.agenda() = Agenda(db, CorpusStore(context), Reminders(context, db.records(), time), time, backgroundScope)

    private fun d(s: String) = LocalDate.parse(s)

    private fun todo(id: String, date: String, repeat: Repeat = Repeat.None, until: String? = null, time: Int? = null) =
        Record(id = id, type = RecordType.Todo.id, title = id, date = date, time = time, repeat = repeat, repeatUntil = until, createdAt = 0, updatedAt = 0)

    @Test
    fun rangeQueryFindsOneOffsInRangeAndRepeatsThatOverlap() = runTest {
        val r = db.records()
        r.save(todo("inside", "2026-10-10"))
        r.save(todo("before", "2026-09-30"))
        r.save(todo("after", "2026-11-01"))
        r.save(todo("weekly", "2026-09-02", Repeat.Weekly)) // Wednesdays
        r.save(todo("ended", "2026-01-01", Repeat.Daily, until = "2026-09-30"))
        r.save(todo("ends-mid", "2026-10-01", Repeat.Daily, until = "2026-10-03"))
        // Not scheduled: never shows as an occurrence, however it is dated.
        r.save(Record(id = "diary", type = RecordType.Diary.id, body = "今日", date = "2026-10-10", createdAt = 0, updatedAt = 0))

        val occ = agenda().occurrences(d("2026-10-01"), d("2026-10-31")).first()
        val byItem = occ.groupBy { it.item.id }.mapValues { (_, v) -> v.map { it.day.dayOfMonth } }
        assertEquals(listOf(10), byItem["inside"])
        assertEquals(listOf(7, 14, 21, 28), byItem["weekly"])
        assertEquals(listOf(1, 2, 3), byItem["ends-mid"])
        assertNull(byItem["before"])
        assertNull(byItem["after"])
        assertNull(byItem["ended"])
        assertNull(byItem["diary"])
    }

    @Test
    fun completionIsPerOccurrence() = runTest {
        db.records().save(todo("daily", "2026-10-20", Repeat.Daily))
        db.records().markDone(RecordDone("daily", "2026-10-24", 1))
        val occ = agenda().occurrences(d("2026-10-24"), d("2026-10-25")).first()
        assertEquals(listOf(true, false), occ.map { it.done })
    }

    @Test
    fun occurrencesAreOrderedByDayThenTime() = runTest {
        db.records().save(todo("late", "2026-10-25", time = 20 * 60))
        db.records().save(todo("early", "2026-10-25", time = 5 * 60))
        db.records().save(todo("untimed", "2026-10-25"))
        val occ = agenda().occurrences(d("2026-10-25"), d("2026-10-25")).first()
        assertEquals(listOf("untimed", "early", "late"), occ.map { it.item.id })
    }

    @Test
    fun deletingFromADayKeepsEarlierOccurrencesAndTheirHistory() = runTest {
        val daily = todo("daily", "2026-10-20", Repeat.Daily)
        db.records().save(daily)
        db.records().markDone(RecordDone("daily", "2026-10-21", 1))
        agenda().delete(daily, DeleteScope.FromDay, d("2026-10-23"))

        assertEquals("2026-10-22", db.records().get("daily")!!.repeatUntil)
        assertEquals(listOf("2026-10-21"), db.records().doneDays("daily"))
        val occ = agenda().occurrences(d("2026-10-20"), d("2026-10-31")).first()
        assertEquals((20..22).toList(), occ.map { it.day.dayOfMonth })
    }

    @Test
    fun deletingAllRemovesTheRecordWithItsTagsAndHistory() = runTest {
        val a = agenda()
        val daily = todo("daily", "2026-10-20", Repeat.Daily)
        a.save(daily, listOf("定課"))
        db.records().markDone(RecordDone("daily", "2026-10-21", 1))
        a.delete(daily, DeleteScope.All, d("2026-10-23"))
        assertNull(db.records().get("daily"))
        assertTrue(db.records().doneDays("daily").isEmpty())
        assertTrue(db.records().tagsOf("daily").isEmpty())
    }

    @Test
    fun tagsAreNormalisedAndReplaced() = runTest {
        val a = agenda()
        val r = todo("t", "2026-10-25")
        a.save(r, listOf(" #念佛 ", "定課", "念佛", ""))
        assertEquals(listOf("定課", "念佛"), db.records().tagsOf("t"))
        a.save(r, listOf("放生"))
        assertEquals(listOf("放生"), db.records().tagsOf("t"))
        // Saving without tags leaves them alone.
        a.save(r.copy(title = "改名"))
        assertEquals(listOf("放生"), db.records().tagsOf("t"))
    }

    @Test
    fun oneReflectionPerDayKeepsMarksAndWords() = runTest {
        val a = agenda()
        val day = d("2026-10-25")
        // Taps arriving together must not overwrite each other.
        Virtue.entries.map { v -> async { a.setMark(day, v, VirtueState.Kept) } }.awaitAll()
        a.setReflectionText(day, "發願明日早起念佛")
        a.setMark(day, Virtue.NoAnger, VirtueState.Slipped)

        val list = db.records().ofTypeOnNow(RecordType.Reflection.id, day.toString())
        assertEquals(1, list.size)
        val marks = Agenda.marksOf(list.single())
        assertEquals(10, marks.size)
        assertEquals(VirtueState.Slipped, marks[Virtue.NoAnger])
        assertEquals("發願明日早起念佛", list.single().body)
        // No kind of record is closed to 蓮寶 any more: one switch decides it (the user, 12-09).
        assertTrue("Reflections are readable like anything else", list.single().aiReadable)
    }

    @Test
    fun anEmptiedReflectionIsRemoved() = runTest {
        val a = agenda()
        val day = d("2026-10-25")
        a.setMark(day, Virtue.NoKilling, VirtueState.Kept)
        a.setMark(day, Virtue.NoKilling, null)
        assertNull(a.reflectionNow(day))
    }

    @Test
    fun theAssistantSeesEveryKindTheUserWritesButNeverTheBeans() = runTest {
        val a = agenda()
        a.save(a.create(RecordType.Diary, d("2026-10-25")).copy(body = "今天的日記：放生"))
        a.save(a.create(RecordType.Note, d("2026-10-25")).copy(body = "讀到放生一段"))
        a.save(todo("t", "2026-10-26").copy(title = "週六放生"), listOf("護生"))
        // The user's own reckoning of themselves stays theirs (AGENTS.md): a bean is left out by
        // type, not by a flag on the row, so taking `aiReadable` out cannot open it again.
        a.addDeed(d("2026-10-25"), RecordType.Merit, "放生")
        a.addDeed(d("2026-10-25"), RecordType.Fault, "放生那天說了重話")

        val found = db.records().readable(null, null, null, "%放生%", 20)
        assertEquals(setOf("diary", "note", "todo"), found.map { it.type }.toSet())
        val byTag = db.records().readable(null, null, null, "%護生%", 20)
        assertEquals(listOf("t"), byTag.map { it.id })
        // Asked for by name, a bean is still not there; the jars themselves see both.
        assertTrue(db.records().readable(RecordType.Merit.id, null, null, null, 20).isEmpty())
        assertTrue(db.records().readable(RecordType.Fault.id, null, null, null, 20).isEmpty())
        assertEquals(2, db.records().beans().first().size)
    }

    @Test
    fun theMonthCountsOnlyNamesRecitedInSheng() = runTest {
        val units = CounterSettings(own = listOf("大悲咒"), units = mapOf("大悲咒" to PracticeUnit.Bian))
        val a = Agenda(db, CorpusStore(context), Reminders(context, db.records(), time), time, backgroundScope, flowOf(units))
        db.recitation().insert(RecitationSession("s1", "2026-10-25", "南無阿彌陀佛", 1080, 1, 2))
        db.recitation().insert(RecitationSession("s2", "2026-10-25", "大悲咒", 7, 3, 4))
        db.recitation().insert(RecitationSession("s3", "2026-10-24", "大悲咒", 21, 5, 6))
        val s = a.summaries(d("2026-10-19"), d("2026-10-25")).first()
        // 遍 of a mantra is not added to 聲 of a name; a day of only 遍 has no count in the cell.
        assertEquals(1080, s[d("2026-10-25")]!!.recited)
        assertEquals(0, s[d("2026-10-24")]?.recited ?: 0)
    }

    @Test
    fun summariesGatherEachKindOfRecord() = runTest {
        val a = agenda()
        db.recitation().insert(RecitationSession("s", "2026-10-25", "南無阿彌陀佛", 1080, 1, 2))
        db.reading().logRead("2026-10-25", "jx-001", 10)
        db.reading().logRead("2026-10-25", "jx-002", 20)
        a.save(a.create(RecordType.Note, d("2026-10-24")).copy(body = "體會"))
        a.save(a.create(RecordType.Diary, d("2026-10-24")).copy(body = "日記"))
        a.addDeed(d("2026-10-23"), RecordType.Merit, "放生")
        a.save(todo("todo", "2026-10-25"))

        val s = a.summaries(d("2026-10-19"), d("2026-10-25")).first()
        assertEquals(1080, s[d("2026-10-25")]!!.recited)
        assertEquals(2, s[d("2026-10-25")]!!.read)
        assertEquals(1, s[d("2026-10-25")]!!.occurrences.size)
        assertEquals(1, s[d("2026-10-24")]!!.notes)
        assertEquals(1, s[d("2026-10-24")]!!.diaries)
        assertTrue(s[d("2026-10-23")]!!.reflected)
        assertFalse(s.containsKey(d("2026-10-22")))
    }

    @Test
    fun beansAreTheWritersAloneAndCanBeTakenBack() = runTest {
        val a = agenda()
        a.addDeed(d("2026-10-31"), RecordType.Merit, "")
        a.addDeed(d("2026-10-31"), RecordType.Fault, "說了重話")
        val beans = a.deeds(d("2026-10-31")).first()
        assertEquals(setOf(RecordType.Merit, RecordType.Fault), beans.map { it.kind }.toSet())
        // The beans stay out of 蓮寶's reach, but by its tools (no 功過格 among them) and its own
        // instructions, not by a flag on the row (the user, 12-09).
        assertTrue(beans.all { it.aiReadable })
        a.delete(beans.first { it.kind == RecordType.Merit })
        assertEquals(listOf("說了重話"), a.deeds(d("2026-10-31")).first().map { it.title })
    }

    @Test
    fun readingLogKeepsTheFirstOpening() = runTest {
        db.reading().logRead("2026-10-25", "jx-001", 10)
        db.reading().logRead("2026-10-25", "jx-001", 99)
        val entry = db.reading().readOn("2026-10-25").first().single()
        assertEquals(10, entry.firstAt)
        assertEquals(99, entry.lastAt)
    }

    @Test
    fun aChangeFromOneDayOnTakesWhatWasDoneFromThenWithIt() = runTest {
        val a = agenda()
        val daily = a.create(RecordType.Todo, LocalDate.of(2026, 10, 1)).copy(title = "早課", repeat = Repeat.Daily)
        a.save(daily)
        val before = LocalDate.of(2026, 10, 19)
        val cut = LocalDate.of(2026, 10, 20)
        a.setDoneNow(daily, before, true)
        a.setDoneNow(daily, cut, true)

        val fresh = a.create(RecordType.Todo, cut).copy(title = "晚課", repeat = Repeat.Daily)
        a.split(daily, fresh, emptyList(), cut)

        val earlier = a.occurrences(before, before).first().single()
        assertEquals("早課", earlier.item.title)
        assertTrue(earlier.done)
        val later = a.occurrences(cut, cut).first().single()
        assertEquals("晚課", later.item.title)
        assertTrue(later.done)
    }

    /**
     * Moved from one day to a later one, a repeating item leaves the days between empty: the
     * change holds from the day it was made on, not from the day it was moved to.
     */
    @Test
    fun movedOnToALaterDayItDoesNotStayOnTheDaysItLeft() = runTest {
        val a = agenda()
        val daily = a.create(RecordType.Todo, LocalDate.of(2026, 10, 1)).copy(title = "早課", repeat = Repeat.Daily)
        a.save(daily)
        val from = LocalDate.of(2026, 10, 6)
        val moved = LocalDate.of(2026, 10, 8)
        val fresh = a.create(RecordType.Todo, moved).copy(title = "早課 改", repeat = Repeat.Daily)
        a.split(daily, fresh, emptyList(), from)

        // Up to the day before the change, it stands as it was.
        assertEquals("早課", a.occurrences(from.minusDays(1), from.minusDays(1)).first().single().item.title)
        // The days it was moved off hold nothing.
        assertEquals(emptyList<String>(), a.occurrences(from, moved.minusDays(1)).first().map { it.item.title })
        assertEquals("早課 改", a.occurrences(moved, moved).first().single().item.title)
    }

    @Test
    fun aDoneToDoMovedToAnotherDayIsStillDone() = runTest {
        val agenda = agenda()
        val item = todo("once", "2026-11-07")
        agenda.save(item)
        agenda.setDoneNow(item, d("2026-11-07"), true)
        agenda.save(item.copy(date = "2026-11-08"))
        assertEquals(listOf("2026-11-08"), db.records().doneDays("once"))
        assertTrue(agenda.occurrences(d("2026-11-08"), d("2026-11-08")).first().single().done)

        // A mark left behind by an earlier version goes when the to-do is unticked on its day.
        db.records().markDone(RecordDone("once", "2026-11-01", 5))
        agenda.setDoneNow(item.copy(date = "2026-11-08"), d("2026-11-08"), false)
        assertTrue(db.records().doneDays("once").isEmpty())
        assertEquals(listOf("once"), agenda.undoneTodos().first().map { it.item.id })
    }

    /**
     * 待辦 holds a repeating to-do as its next day still to do, and only that one: not every day it
     * ever missed, and nothing once the repeat has run out.
     */
    @Test
    fun repeatingTodoIsNextDayStillToDo() = runTest {
        val agenda = agenda()
        // Today is Sunday 2026-10-25; this one repeats weekly from Wednesday the 21st.
        val weekly = todo("rubbish", "2026-10-21", repeat = Repeat.Weekly)
        agenda.save(weekly)
        assertEquals(listOf("2026-10-28"), agenda.undoneTodos().first().map { it.day.toString() })

        // Ticked on that day, the one after it takes its place; the days it missed never show.
        agenda.setDoneNow(weekly, d("2026-10-28"), true)
        assertEquals(listOf("2026-11-04"), agenda.undoneTodos().first().map { it.day.toString() })

        // One occurrence skipped is passed over in the same way.
        db.records().skip(RecordSkip("rubbish", "2026-11-04"))
        assertEquals(listOf("2026-11-11"), agenda.undoneTodos().first().map { it.day.toString() })

        // Its last day gone by, it is not in 待辦 at all.
        agenda.save(weekly.copy(repeatUntil = "2026-10-28"))
        assertTrue(agenda.undoneTodos().first().isEmpty())
    }

    @Test
    fun aRepeatingToDoKeepsEachDaysMarkWhenItIsSaved() = runTest {
        val agenda = agenda()
        val item = todo("daily", "2026-11-01", Repeat.Daily)
        agenda.save(item)
        agenda.setDoneNow(item, d("2026-11-03"), true)
        agenda.save(item.copy(title = "renamed"))
        assertEquals(listOf("2026-11-03"), db.records().doneDays("daily"))
    }

    @Test
    fun aRecordStaysStoredWhenItsReminderCannotBeSet() = runTest {
        val failing = object : Reminders(context, db.records(), time) {
            override suspend fun update(item: Record) = error("too many alarms")
        }
        val a = Agenda(db, CorpusStore(context), failing, time, backgroundScope)
        val item = a.create(RecordType.Event, LocalDate.of(2026, 10, 26)).copy(title = "共修", time = 8 * 60, remindBefore = 0)
        assertFalse(a.save(item))
        assertEquals("共修", a.get(item.id)?.title)
        // Saved once more it stays one record.
        assertFalse(a.save(item))
        assertEquals(1, a.occurrences(LocalDate.of(2026, 10, 26), LocalDate.of(2026, 10, 26)).first().size)
    }
}
