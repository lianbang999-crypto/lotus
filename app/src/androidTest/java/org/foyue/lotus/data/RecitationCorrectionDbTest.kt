package org.foyue.lotus.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Setting a day's count right, against a real (in-memory) Room database. */
@RunWith(AndroidJUnit4::class)
class RecitationCorrectionDbTest {
    private lateinit var db: LotusDatabase
    private val dao get() = db.recitation()
    private val day = "2026-10-28"
    private val amitabha = "南無阿彌陀佛"

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), LotusDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    private suspend fun total() = dao.dayByPractice(day).first().firstOrNull { it.practice == amitabha }?.total ?: 0L

    @Test
    fun moreBecomesASittingAndLessComesOffTheLatestFirst() = runBlocking {
        dao.insert(RecitationSession("a", day, amitabha, 500, startedAt = 1, updatedAt = 1))
        dao.insert(RecitationSession("b", day, amitabha, 200, startedAt = 2, updatedAt = 2))
        dao.insert(RecitationSession("c", day, "南無觀世音菩薩", 50, startedAt = 3, updatedAt = 3))

        assertEquals(listOf("n1" to 300), dao.setDayTotal(day, amitabha, 1_000, now = 10, newId = "n1"))
        assertEquals(1_000L, total())

        val down = dao.setDayTotal(day, amitabha, 400, now = 20, newId = "n2")
        assertEquals(listOf("n1" to -300, "b" to -200, "a" to -100), down)
        assertEquals(400L, total())

        dao.shift(down.map { (id, amount) -> id to -amount }, now = 30)
        assertEquals(1_000L, total())
        assertEquals(50L, dao.dayByPractice(day).first().single { it.practice != amitabha }.total)
    }

    @Test
    fun aTieInTimeTakesTheLaterSittingFirst() = runBlocking {
        dao.insert(RecitationSession("a", day, amitabha, 500, startedAt = 1, updatedAt = 5))
        dao.insert(RecitationSession("b", day, amitabha, 200, startedAt = 1, updatedAt = 5))
        assertEquals(listOf("b" to -200, "a" to -100), dao.setDayTotal(day, amitabha, 400, now = 9, newId = "x"))
    }
}
