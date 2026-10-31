package org.foyue.lotus.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DefaultCategoriesTest {
    private lateinit var db: LotusDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), LotusDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    @Test
    fun anEarlierDefaultGoesOnlyWhileUnusedAndUnrenamed() = runTest {
        val c = db.categories()
        c.save(Category("family", "家人", "c46", 0, 0))
        c.save(Category("work", "工作", "c34", 2, 0))
        c.save(Category("health", "身體", "c20", 3, 0)) // renamed by the user
        c.save(Category("practice", "修行", "c39", 1, 0))
        db.records().save(Record(id = "r1", type = RecordType.Todo.id, title = "報稅", date = "2026-10-30", category = "work", createdAt = 0, updatedAt = 0))

        DefaultCategories.tidy(c)

        // 家人 had nothing: gone. 工作 holds a record and 身體 is the user's name: both stay. 生活 is added.
        assertEquals(setOf("practice", "life", "work", "health"), c.allNow().map { it.id }.toSet())
        assertEquals("work", db.records().get("r1")?.category)
    }
}
