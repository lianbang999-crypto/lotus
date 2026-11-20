package org.foyue.lotus.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun v2ToV3KeepsEverythingAndAddsTheJournal() {
        helper.createDatabase(name, 2).use { db ->
            db.execSQL(
                "INSERT INTO recitation_session (id, day, phrase, count, startedAt, updatedAt) " +
                    "VALUES ('s1', '2026-10-15', '南無阿彌陀佛', 3000, 1, 2)",
            )
            db.execSQL(
                "INSERT INTO reading_position (articleId, paragraph, offset, contentHash, updatedAt) " +
                    "VALUES ('jx-002', 3, 40, 'abc', 5)",
            )
            db.execSQL("INSERT INTO chat_thread (id, agent, title, createdAt, updatedAt) VALUES ('t1', 'wenchao', '念佛', 1, 2)")
            db.execSQL(
                "INSERT INTO chat_message (id, threadId, fromUser, text, status, createdAt) " +
                    "VALUES ('m1', 't1', 1, '念佛時妄念很多', 'Done', 1)",
            )
        }

        helper.runMigrationsAndValidate(name, 3, true).use { db ->
            db.query("SELECT count FROM recitation_session WHERE id = 's1'").use {
                it.moveToFirst()
                assertEquals(3000, it.getInt(0))
            }
            db.query("SELECT offset FROM reading_position WHERE articleId = 'jx-002'").use {
                it.moveToFirst()
                assertEquals(40, it.getInt(0))
            }
            db.query("SELECT text FROM chat_message WHERE id = 'm1'").use {
                it.moveToFirst()
                assertEquals("念佛時妄念很多", it.getString(0))
            }
            // The new tables exist and accept rows.
            db.execSQL(
                "INSERT INTO record (id, type, title, body, date, time, repeat, repeatUntil, remindBefore, data, " +
                    "refArticle, refParagraph, refQuote, refTitle, refHash, aiReadable, createdAt, updatedAt) " +
                    "VALUES ('r1', 'todo', '早課', '', '2026-10-25', 330, 'Daily', NULL, 0, NULL, NULL, NULL, NULL, NULL, NULL, 1, 1, 1)",
            )
            db.execSQL("INSERT INTO record_tag (recordId, tag) VALUES ('r1', '定課')")
            db.execSQL("INSERT INTO record_done (recordId, day, doneAt) VALUES ('r1', '2026-10-25', 2)")
            db.execSQL("INSERT INTO reading_day (day, articleId, firstAt, lastAt) VALUES ('2026-10-25', 'jx-002', 1, 1)")
            // Deleting a record takes its tags and completions with it.
            db.execSQL("PRAGMA foreign_keys = ON")
            db.execSQL("DELETE FROM record WHERE id = 'r1'")
            db.query("SELECT (SELECT COUNT(*) FROM record_tag) + (SELECT COUNT(*) FROM record_done)").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        }
    }

    @Test
    fun v1ToV3InOneGo() {
        helper.createDatabase(name, 1).use { db ->
            db.execSQL(
                "INSERT INTO recitation_session (id, day, phrase, count, startedAt, updatedAt) " +
                    "VALUES ('s1', '2026-10-15', '南無阿彌陀佛', 108, 1, 2)",
            )
        }
        helper.runMigrationsAndValidate(name, 3, true).use { db ->
            db.query("SELECT SUM(count) FROM recitation_session").use {
                it.moveToFirst()
                assertEquals(108, it.getInt(0))
            }
        }
    }

    @Test
    fun v3ToV4KeepsChatsAndAddsToolColumns() {
        helper.createDatabase(name, 3).use { db ->
            db.execSQL("INSERT INTO chat_thread (id, agent, title, createdAt, updatedAt) VALUES ('t1', 'wenchao', '念佛', 1, 2)")
            db.execSQL(
                "INSERT INTO chat_message (id, threadId, fromUser, text, status, createdAt) " +
                    "VALUES ('m1', 't1', 0, '依文鈔所說', 'Done', 1)",
            )
            db.execSQL(
                "INSERT INTO record (id, type, title, body, date, repeat, aiReadable, createdAt, updatedAt) " +
                    "VALUES ('r1', 'diary', '', '今日', '2026-10-25', 'None', 0, 1, 1)",
            )
        }
        helper.runMigrationsAndValidate(name, 4, true).use { db ->
            db.query("SELECT text, toolCalls, toolCallId FROM chat_message WHERE id = 'm1'").use {
                it.moveToFirst()
                assertEquals("依文鈔所說", it.getString(0))
                assertTrue(it.isNull(1) && it.isNull(2))
            }
            db.query("SELECT aiReadable FROM record WHERE id = 'r1'").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        }
    }

    @Test
    fun v4ToV5KeepsRecordsUncategorizedAndAddsTheDefaultCategories() {
        helper.createDatabase(name, 4).use { db ->
            db.execSQL(
                "INSERT INTO record (id, type, title, body, date, time, repeat, remindBefore, aiReadable, createdAt, updatedAt) " +
                    "VALUES ('r1', 'event', '陪媽媽看醫生', '帶病歷', '2026-10-27', 900, 'None', 60, 1, 1, 1)",
            )
            db.execSQL("INSERT INTO record_tag (recordId, tag) VALUES ('r1', '家人')")
            db.execSQL("INSERT INTO record_done (recordId, day, doneAt) VALUES ('r1', '2026-10-27', 2)")
        }
        helper.runMigrationsAndValidate(name, 5, true).use { db ->
            db.query("SELECT title, body, time, remindBefore, category FROM record WHERE id = 'r1'").use {
                it.moveToFirst()
                assertEquals("陪媽媽看醫生", it.getString(0))
                assertEquals("帶病歷", it.getString(1))
                assertEquals(900, it.getInt(2))
                assertEquals(60, it.getInt(3))
                assertTrue(it.isNull(4))
            }
            db.query("SELECT (SELECT COUNT(*) FROM record_tag) + (SELECT COUNT(*) FROM record_done)").use {
                it.moveToFirst()
                assertEquals(2, it.getInt(0))
            }
            db.query("SELECT id, name, color FROM category ORDER BY sortOrder").use {
                val rows = buildList { while (it.moveToNext()) add(Triple(it.getString(0), it.getString(1), it.getString(2))) }
                assertEquals(DefaultCategories.all.map { c -> Triple(c.id, c.name, c.color) }, rows)
            }
        }
    }

    @Test
    fun v5ToV6KeepsEverythingAndAddsAboutMe() {
        helper.createDatabase(name, 5).use { db ->
            db.execSQL(
                "INSERT INTO record (id, type, title, body, date, repeat, aiReadable, createdAt, updatedAt, category) " +
                    "VALUES ('r1', 'event', '週六共修', '', '2026-10-31', 'Weekly', 1, 1, 1, 'practice')",
            )
            db.execSQL("INSERT OR IGNORE INTO category (id, name, color, sortOrder, createdAt) VALUES ('practice', '修行', 'purple', 1, 0)")
        }
        helper.runMigrationsAndValidate(name, 6, true).use { db ->
            db.query("SELECT title, category FROM record WHERE id = 'r1'").use {
                it.moveToFirst()
                assertEquals("週六共修", it.getString(0))
                assertEquals("practice", it.getString(1))
            }
            db.execSQL("INSERT INTO memory (id, text, source, createdAt, updatedAt) VALUES ('m1', '早上六點做早課', 'user', 1, 1)")
            db.query("SELECT text FROM memory").use {
                it.moveToFirst()
                assertEquals("早上六點做早課", it.getString(0))
            }
        }
    }

    @Test
    fun v6ToV7KeepsEverythingAndAddsStickers() {
        helper.createDatabase(name, 6).use { db ->
            db.execSQL("INSERT INTO memory (id, text, source, createdAt, updatedAt) VALUES ('m1', '早上六點做早課', 'user', 1, 1)")
            db.execSQL(
                "INSERT INTO recitation_session (id, day, phrase, count, startedAt, updatedAt) " +
                    "VALUES ('s1', '2026-10-25', '南無阿彌陀佛', 540, 1, 2)",
            )
        }
        helper.runMigrationsAndValidate(name, 7, true).use { db ->
            db.query("SELECT (SELECT COUNT(*) FROM memory) + (SELECT SUM(count) FROM recitation_session)").use {
                it.moveToFirst()
                assertEquals(541, it.getInt(0))
            }
            db.execSQL("INSERT INTO sticker (id, date, `key`, x, y, createdAt) VALUES ('st1', '2026-10-25', 'mala', 0.8, 0.2, 3)")
            db.query("SELECT `key`, x FROM sticker WHERE date = '2026-10-25'").use {
                it.moveToFirst()
                assertEquals("mala", it.getString(0))
                assertEquals(0.8f, it.getFloat(1), 0.001f)
            }
        }
    }

    @Test
    fun v7ToV8KeepsMemoriesAndChatsAndAddsKindsAndAWatermark() {
        helper.createDatabase(name, 7).use { db ->
            db.execSQL("INSERT INTO memory (id, text, source, createdAt, updatedAt) VALUES ('m1', '早上六點做早課', 'user', 1, 1)")
            db.execSQL("INSERT INTO chat_thread (id, agent, title, createdAt, updatedAt) VALUES ('t1', 'baolian', '主對話', 1, 2)")
            db.execSQL("INSERT INTO chat_message (id, threadId, fromUser, text, status, createdAt) VALUES ('c1', 't1', 1, '我住在台中', 'Done', 3)")
        }
        helper.runMigrationsAndValidate(name, 8, true).use { db ->
            db.query("SELECT text, source, kind, threadId FROM memory WHERE id = 'm1'").use {
                it.moveToFirst()
                assertEquals("早上六點做早課", it.getString(0))
                assertEquals("user", it.getString(1))
                assertTrue(it.isNull(2) && it.isNull(3))
            }
            db.query("SELECT memoryUntil, (SELECT text FROM chat_message WHERE id = 'c1') FROM chat_thread WHERE id = 't1'").use {
                it.moveToFirst()
                assertEquals(0L, it.getLong(0))
                assertEquals("我住在台中", it.getString(1))
            }
            db.execSQL("INSERT INTO memory (id, text, source, createdAt, updatedAt, kind, threadId) VALUES ('m2', '住在台中', 'assistant', 4, 4, 'identity', 't1')")
        }
    }

    @Test
    fun v8ToV9KeepsMemoriesAndAddsTheirChangeLog() {
        helper.createDatabase(name, 8).use { db ->
            db.execSQL("INSERT INTO memory (id, text, source, createdAt, updatedAt, kind, threadId) VALUES ('m1', '住在台中', 'assistant', 1, 1, 'identity', 't1')")
        }
        helper.runMigrationsAndValidate(name, 9, true).use { db ->
            db.query("SELECT text, kind FROM memory WHERE id = 'm1'").use {
                it.moveToFirst()
                assertEquals("住在台中", it.getString(0))
                assertEquals("identity", it.getString(1))
            }
            db.execSQL(
                "INSERT INTO memory_change (memoryId, before, after, kind, source, threadId, createdAt, `by`, at) " +
                    "VALUES ('m1', NULL, '住在台中', 'identity', 'assistant', 't1', 1, 'assistant', 2)",
            )
            db.query("SELECT after, undone FROM memory_change").use {
                it.moveToFirst()
                assertEquals("住在台中", it.getString(0))
                assertEquals(0, it.getInt(1))
            }
        }
    }

    @Test
    fun v9ToV10KeepsRecordsAndGivesThemNoEndAndNoSkips() {
        helper.createDatabase(name, 9).use { db ->
            db.execSQL(
                "INSERT INTO record (id, type, title, body, date, time, repeat, aiReadable, createdAt, updatedAt) " +
                    "VALUES ('r1', 'event', '共修', '', '2026-11-07', 540, 'Weekly', 1, 1, 2)",
            )
            db.execSQL("INSERT INTO record_done (recordId, day, doneAt) VALUES ('r1', '2026-11-07', 3)")
        }

        helper.runMigrationsAndValidate(name, 10, true).use { db ->
            db.query("SELECT title, time, repeat, endTime, endDate FROM record WHERE id = 'r1'").use {
                it.moveToFirst()
                assertEquals("共修", it.getString(0))
                assertEquals(540, it.getInt(1))
                assertEquals("Weekly", it.getString(2))
                assertTrue(it.isNull(3))
                assertTrue(it.isNull(4))
            }
            db.query("SELECT COUNT(*) FROM record_done").use {
                it.moveToFirst()
                assertEquals(1, it.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM record_skip").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        }
    }

    @Test
    fun v10ToV11KeepsRecordsOnTheirDays() {
        helper.createDatabase(name, 10).use { db ->
            db.execSQL(
                "INSERT INTO record (id, type, title, body, date, time, repeat, aiReadable, createdAt, updatedAt, endDate) " +
                    "VALUES ('r1', 'event', '佛七', '', '2026-11-10', NULL, 'None', 1, 1, 2, '2026-11-16')",
            )
            db.execSQL(
                "INSERT INTO record (id, type, title, body, date, repeat, aiReadable, createdAt, updatedAt) " +
                    "VALUES ('r2', 'todo', '寄書', '', '2026-11-07', 'None', 1, 1, 2)",
            )
        }

        helper.runMigrationsAndValidate(name, 11, true).use { db ->
            db.query("SELECT id, endDate, undated FROM record ORDER BY id").use {
                it.moveToFirst()
                assertEquals("r1", it.getString(0))
                assertEquals("2026-11-16", it.getString(1))
                assertEquals(0, it.getInt(2))
                it.moveToNext()
                assertEquals("r2", it.getString(0))
                assertEquals(0, it.getInt(2))
            }
        }
    }

    @Test
    fun v11ToV12KeepsEveryCountAsTheSumOfItsPartsAndNotesNothingYet() {
        helper.createDatabase(name, 11).use { db ->
            db.execSQL(
                "INSERT INTO recitation_session (id, day, phrase, count, startedAt, updatedAt) " +
                    "VALUES ('s1', '2026-11-18', '南無阿彌陀佛', 10800, 1, 2), ('s2', '2026-11-19', '南無阿彌陀佛', 0, 3, 4)",
            )
            db.execSQL(
                "INSERT INTO record (id, type, title, body, date, repeat, aiReadable, createdAt, updatedAt) " +
                    "VALUES ('r1', 'todo', '買香', '', '2026-11-20', 'None', 1, 1, 2)",
            )
        }

        helper.runMigrationsAndValidate(name, 12, true).use { db ->
            db.query("SELECT count FROM recitation_session WHERE id = 's1'").use {
                it.moveToFirst()
                assertEquals(10800, it.getInt(0))
            }
            // Every count so far is the part of no phone in particular, written by none from now on.
            db.query("SELECT session, device, count FROM recitation_part ORDER BY session").use {
                assertEquals(1, it.count)
                it.moveToFirst()
                assertEquals("s1", it.getString(0))
                assertEquals(SyncSchema.BEFORE, it.getString(1))
                assertEquals(10800, it.getInt(2))
            }
            db.query("SELECT recording, applying FROM sync_state WHERE id = 1").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
                assertEquals(0, it.getInt(1))
            }
            db.query("SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND (name LIKE 'sync_%' OR name LIKE 'part_%')").use {
                it.moveToFirst()
                assertEquals(SyncSchema.TABLES.size * 3 + 3, it.getInt(0))
            }
            // Sync is not on: a change is not noted.
            db.execSQL("UPDATE record SET title = '買香和蠟燭' WHERE id = 'r1'")
            db.query("SELECT COUNT(*) FROM sync_outbox").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
            // A count made after the migration, before the app sets this phone's id, still adds up.
            db.execSQL("UPDATE recitation_session SET count = count + 108 WHERE id = 's1'")
            db.query("SELECT SUM(count) FROM recitation_part WHERE session = 's1'").use {
                it.moveToFirst()
                assertEquals(10908, it.getInt(0))
            }
        }
    }

    @Test
    fun v12ToV13HangsEveryCountOnThePracticesOwnIdAndLosesNone() {
        helper.createDatabase(name, 12).use { db ->
            db.execSQL(
                "INSERT INTO recitation_session (id, day, phrase, count, startedAt, updatedAt) VALUES " +
                    "('s1', '2026-11-18', '南無阿彌陀佛', 10800, 1, 2), " +
                    "('s2', '2026-11-19', '南無阿彌陀佛', 108, 3, 4), " +
                    "('s3', '2026-11-19', '大悲咒', 7, 5, 6)",
            )
            // A version 12 database holds each sitting's parts; the helper makes the tables, not the triggers.
            db.execSQL(
                "INSERT INTO recitation_part (session, device, count) VALUES " +
                    "('s1', '" + SyncSchema.BEFORE + "', 10800), ('s2', '" + SyncSchema.BEFORE + "', 108), " +
                    "('s3', '" + SyncSchema.BEFORE + "', 7)",
            )
        }

        helper.runMigrationsAndValidate(name, 13, true).use { db ->
            // Each name is now its 功課's own id, worked out from that very name, and the counts are untouched.
            db.query("SELECT id, practice, count FROM recitation_session ORDER BY id").use {
                assertEquals(3, it.count)
                it.moveToFirst()
                assertEquals(PracticeId.of("南無阿彌陀佛"), it.getString(1))
                assertEquals(10800, it.getInt(2))
                it.moveToNext()
                assertEquals(PracticeId.of("南無阿彌陀佛"), it.getString(1))
                assertEquals(108, it.getInt(2))
                it.moveToNext()
                assertEquals(PracticeId.of("大悲咒"), it.getString(1))
                assertEquals(7, it.getInt(2))
            }
            // The three every practitioner knows read plainly, and nothing is left under a name.
            db.query("SELECT COUNT(*) FROM recitation_session WHERE practice = 'namo-amituofo'").use {
                it.moveToFirst()
                assertEquals(2, it.getInt(0))
            }
            // The sitting's parts follow their sessions; the table was rebuilt to rename the column, so
            // its triggers went with the old one and the app makes them again at every open.
            db.query("SELECT SUM(count) FROM recitation_part WHERE session = 's1'").use {
                it.moveToFirst()
                assertEquals(10800, it.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name LIKE 'part_%'").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
            SyncSchema.install(db, SyncSchema.BEFORE)
            db.execSQL("UPDATE recitation_session SET count = count + 108 WHERE id = 's1'")
            db.query("SELECT SUM(count) FROM recitation_part WHERE session = 's1'").use {
                it.moveToFirst()
                assertEquals(10908, it.getInt(0))
            }
        }
    }
}
