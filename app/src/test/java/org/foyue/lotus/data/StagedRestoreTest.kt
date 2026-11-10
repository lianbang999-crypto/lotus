package org.foyue.lotus.data

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The restore's file moves, stopped at every step: by a failure, and by the process being killed. */
class StagedRestoreTest {
    /** Not an Exception: nothing catches it, as nothing runs after a kill. */
    private class Killed : Error()

    private lateinit var root: File
    private val ready get() = File(root, "restore/ready")
    private val previous get() = File(root, "restore/previous")
    private val db get() = File(root, "databases/lotus.db")
    private val wal get() = File(root, "databases/lotus.db-wal")
    private val shm get() = File(root, "databases/lotus.db-shm")
    private val settings get() = File(root, "datastore/settings")
    private var booksBrought = 0

    @Before
    fun setUp() {
        root = Files.createTempDirectory("restore").toFile()
        lay()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun lay() {
        root.deleteRecursively()
        booksBrought = 0
        db.parentFile!!.mkdirs()
        settings.parentFile!!.mkdirs()
        db.writeText("old db")
        wal.writeText("old wal")
        shm.writeText("old shm")
        settings.writeText("old settings")
        ready.mkdirs()
        File(ready, "lotus.db").writeText("new db")
        File(ready, "lotus.db-wal").writeText("new wal")
        File(ready, "settings").writeText("new settings")
    }

    private fun restore(step: (String) -> Unit = {}, books: () -> Unit = { booksBrought++ }) = StagedRestore(
        ready, previous, db, settings, "lotus.db", "lotus.db-wal", "settings", books, step,
    ).run()

    private fun assertOld() {
        assertEquals("old db", db.readText())
        assertEquals("old wal", wal.readText())
        assertEquals("old shm", shm.readText())
        assertEquals("old settings", settings.readText())
        assertNoLeftovers()
    }

    private fun assertNew() {
        assertEquals("new db", db.readText())
        assertEquals("new wal", wal.readText())
        assertFalse(shm.exists())
        assertEquals("new settings", settings.readText())
        assertNoLeftovers()
    }

    private fun assertNoLeftovers() {
        assertFalse(ready.exists())
        assertFalse(previous.exists())
        assertTrue(root.walkTopDown().none { it.name.endsWith(".restoring") })
    }

    /** The name of every step of a whole restore. */
    private fun allSteps(): List<String> {
        val steps = mutableListOf<String>()
        assertTrue(restore(step = { steps += it }))
        lay()
        return steps
    }

    @Test
    fun aRestoreReplacesEverything() {
        assertTrue(restore())
        assertNew()
        assertEquals(1, booksBrought)
    }

    @Test
    fun nothingWaitingLeavesEverythingAlone() {
        ready.deleteRecursively()
        assertTrue(restore())
        assertOld()
    }

    @Test
    fun aBackupWithNoLogDropsTheOldLogAndOneWithNoSettingsKeepsThem() {
        File(ready, "lotus.db-wal").delete()
        File(ready, "settings").delete()
        assertTrue(restore())
        assertEquals("new db", db.readText())
        assertFalse(wal.exists())
        assertEquals("old settings", settings.readText())
    }

    @Test
    fun aFailureAtAnyStepLeavesTheDataAsItWasAndTheRestoreDropped() {
        // "cleared": the restored data is all in place by then and is what stands.
        val steps = allSteps().filter { it != "cleared" }
        assertTrue(steps.size >= 8)
        steps.forEach { at ->
            lay()
            assertFalse("failed at $at", restore(step = { if (it == at) throw IOException("disk full") }))
            assertOld()
        }
    }

    @Test
    fun aCopyThatComesOutDifferentIsNeverUsed() {
        val copy = File(db.path + ".restoring")
        assertFalse(restore(step = { if (it == "copied lotus.db") copy.writeText("new d") }))
        assertOld()
        lay()
        assertFalse(restore(step = { if (it == "copied lotus.db") copy.writeText("xxx db") }))
        assertOld()
    }

    @Test
    fun killedAtAnyStepTheNextStartFinishesTheRestore() {
        allSteps().forEach { at ->
            lay()
            try {
                restore(step = { if (it == at) throw Killed() })
                throw AssertionError("should have been killed at $at")
            } catch (e: Killed) {
                // The phone restarts here.
            }
            assertTrue("after a kill at $at", restore())
            // Killed after the stage was cleared, the books have come already; none is lost either way.
            assertNew()
            assertTrue(booksBrought >= 1)
        }
    }

    @Test
    fun killedTwiceItStillFinishes() {
        val steps = allSteps()
        steps.forEachIndexed { i, first ->
            steps.drop(i).forEach { second ->
                lay()
                try { restore(step = { if (it == first) throw Killed() }) } catch (e: Killed) {}
                try { restore(step = { if (it == second) throw Killed() }) } catch (e: Killed) {}
                assertTrue(restore())
                assertNew()
            }
        }
    }

    @Test
    fun booksThatCannotComeLeaveTheDataAsItWas() {
        assertFalse(restore(books = { throw IOException("no room") }))
        assertOld()
    }

    @Test
    fun aRestoreThatFailedDoesNotComeBackAtALaterStart() {
        assertFalse(restore(step = { if (it == "marked") throw IOException() }))
        db.writeText("written since")
        assertTrue(restore())
        assertEquals("written since", db.readText())
    }

    @Test
    fun theFirstSettingsAPhoneHasGoIfTheRestoreFails() {
        settings.delete()
        assertFalse(restore(step = { if (it == "settings") throw IOException() }))
        assertFalse(settings.exists())
        assertEquals("old db", db.readText())
    }
}
