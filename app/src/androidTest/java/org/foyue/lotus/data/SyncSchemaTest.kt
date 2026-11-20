package org.foyue.lotus.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The triggers sync rests on (docs/SYNC.md), on the phone's own SQLite: what they note, and each sitting's parts. */
@RunWith(AndroidJUnit4::class)
class SyncSchemaTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val phone = "00000000000000a1"
    private lateinit var db: LotusDatabase
    private val sep = '\u001f'

    private fun open(device: String = phone, name: String? = null): LotusDatabase =
        (if (name == null) Room.inMemoryDatabaseBuilder(context, LotusDatabase::class.java) else Room.databaseBuilder(context, LotusDatabase::class.java, name))
            .addCallback(SyncSchema.callback { device })
            .build()

    @Before
    fun setUp() {
        db = open()
    }

    @After
    fun tearDown() = db.close()

    private fun sql(query: String) = db.openHelper.writableDatabase.execSQL(query)

    private suspend fun noted() = db.sync().outbox().map { it.tbl to it.key }.toSet()

    private fun record(id: String, title: String = "買香") = Record(id = id, type = "todo", title = title, date = "2026-11-20", createdAt = 1, updatedAt = 1)

    @Test
    fun theCounterPartsFollowEveryChangeOfACount() = runBlocking {
        val dao = db.recitation()
        dao.insert(RecitationSession("s1", "2026-11-19", "南無阿彌陀佛", 5, startedAt = 1, updatedAt = 1))
        dao.add("s1", 3, now = 2)
        assertEquals(listOf(RecitationPart("s1", phone, 8)), db.sync().parts("s1"))
        // A correction takes off the latest sittings first; this phone's part goes down with them.
        dao.setDayTotal("2026-11-19", "南無阿彌陀佛", 2, now = 3, newId = "n1")
        assertEquals(listOf(RecitationPart("s1", phone, 2)), db.sync().parts("s1"))
        dao.setDayTotal("2026-11-19", "南無阿彌陀佛", 10, now = 4, newId = "n2")
        assertEquals(listOf(RecitationPart("n2", phone, 8)), db.sync().parts("n2"))
        assertEquals(0, db.sync().partsAstray())
    }

    @Test
    fun aCountFromBeforeSyncStaysWhereItWasAndThisPhoneAddsItsOwn() = runBlocking {
        val dao = db.recitation()
        // As the migration leaves a sitting counted before version 12.
        sql("UPDATE sync_state SET applying = 1")
        dao.insert(RecitationSession("old", "2026-11-01", "南無阿彌陀佛", 1080, startedAt = 1, updatedAt = 1))
        sql("INSERT INTO recitation_part (session, device, count) VALUES ('old', '${SyncSchema.BEFORE}', 1080)")
        sql("UPDATE sync_state SET applying = 0")
        dao.add("old", -80, now = 5)
        assertEquals(listOf(RecitationPart("old", SyncSchema.BEFORE, 1080), RecitationPart("old", phone, -80)), db.sync().parts("old"))
        assertEquals(0, db.sync().partsAstray())
    }

    @Test
    fun nothingIsNotedUntilSyncIsOnThenEveryWriteIs() = runBlocking {
        val records = db.records()
        records.save(record("r1"))
        assertTrue(noted().isEmpty())

        db.sync().record(true)
        records.save(record("r2"))
        records.addTags(listOf(RecordTag("r2", "早課")))
        records.markDone(RecordDone("r2", "2026-11-20", doneAt = 9))
        records.save(record("r1", title = "買香和蠟燭"))
        assertEquals(
            setOf("record" to "r2", "record_tag" to "r2${sep}早課", "record_done" to "r2${sep}2026-11-20", "record" to "r1"),
            noted(),
        )
        // Deleting a record takes its tags and ticks with it, and each of those is noted as gone.
        sql("DELETE FROM sync_outbox")
        records.delete("r2")
        assertEquals(setOf("record" to "r2", "record_tag" to "r2${sep}早課", "record_done" to "r2${sep}2026-11-20"), noted())
        assertEquals(0, db.sync().outbox().count { it.at < 1_700_000_000_000 })
    }

    @Test
    fun aKeyChangedIsTheOldRowGoneAndTheNewOneMade() = runBlocking {
        val records = db.records()
        records.save(record("old"))
        records.save(record("new"))
        records.markDone(RecordDone("old", "2026-11-21", doneAt = 1))
        db.sync().record(true)
        records.moveDone(from = "old", to = "new", day = "2026-11-21")
        assertEquals(setOf("record_done" to "old${sep}2026-11-21", "record_done" to "new${sep}2026-11-21"), noted())
    }

    @Test
    fun whatIsPutInFromTheVaultIsNotNotedAndMovesNoPart() = runBlocking {
        db.sync().record(true)
        db.runInTransaction {
            sql("UPDATE sync_state SET applying = 1")
            sql("INSERT INTO recitation_session (id, day, practice, count, startedAt, updatedAt) VALUES ('web', '2026-11-19', '南無阿彌陀佛', 7, 1, 1)")
            sql("INSERT INTO recitation_part (session, device, count) VALUES ('web', '00000000000000b2', 7)")
            sql("INSERT INTO record (id, type, title, body, date, repeat, aiReadable, createdAt, updatedAt, undated) VALUES ('w1', 'todo', '寄書', '', '2026-11-20', 'None', 1, 1, 1, 0)")
            sql("UPDATE sync_state SET applying = 0")
        }
        assertTrue(noted().isEmpty())
        assertEquals(listOf(RecitationPart("web", "00000000000000b2", 7)), db.sync().parts("web"))
        // This phone counting on in the web's sitting adds a part of its own beside the web's.
        db.recitation().add("web", 1, now = 2)
        assertEquals(listOf(RecitationPart("web", phone, 1), RecitationPart("web", "00000000000000b2", 7)), db.sync().parts("web"))
        assertEquals(setOf("recitation_session" to "web", "recitation_part" to "web${sep}$phone"), noted())
    }

    @Test
    fun reopeningPutsBackADroppedTriggerAndTakesThisPhonesId() = runBlocking {
        val name = "sync-schema-test.db"
        context.deleteDatabase(name)
        var file = open(device = phone, name = name)
        file.recitation().insert(RecitationSession("s", "2026-11-19", "南無阿彌陀佛", 1, startedAt = 1, updatedAt = 1))
        // As an automatic migration that rebuilds the table would leave it.
        file.openHelper.writableDatabase.execSQL("DROP TRIGGER part_upd")
        file.close()

        file = open(device = "00000000000000c3", name = name)
        try {
            assertEquals("00000000000000c3", file.sync().state()?.device)
            file.recitation().add("s", 2, now = 2)
            assertEquals(listOf(RecitationPart("s", phone, 1), RecitationPart("s", "00000000000000c3", 2)), file.sync().parts("s"))
            assertEquals(0, file.sync().partsAstray())
        } finally {
            file.close()
            context.deleteDatabase(name)
        }
    }
}
