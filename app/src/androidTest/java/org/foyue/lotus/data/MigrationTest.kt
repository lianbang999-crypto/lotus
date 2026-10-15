package org.foyue.lotus.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Every schema version must open on top of the previous one without losing the user's practice record. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val name = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), LotusDatabase::class.java)

    @Test
    fun v1ToV2KeepsRecitationsAndReadingPositions() {
        helper.createDatabase(name, 1).use { db ->
            db.execSQL(
                "INSERT INTO recitation_session (id, day, phrase, count, startedAt, updatedAt) " +
                    "VALUES ('s1', '2026-10-15', '南無阿彌陀佛', 1080, 1, 2)",
            )
            db.execSQL(
                "INSERT INTO reading_position (articleId, paragraph, offset, contentHash, updatedAt) " +
                    "VALUES ('jx-002', 3, 40, 'abc', 5)",
            )
        }

        helper.runMigrationsAndValidate(name, 2, true).use { db ->
            db.query("SELECT count FROM recitation_session WHERE id = 's1'").use {
                it.moveToFirst()
                assertEquals(1080, it.getInt(0))
            }
            db.query("SELECT paragraph FROM reading_position WHERE articleId = 'jx-002'").use {
                it.moveToFirst()
                assertEquals(3, it.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM chat_thread").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        }
    }
}
