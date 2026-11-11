package org.foyue.lotus.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DiaryPhotosTest {
    @get:Rule
    val dir = TemporaryFolder()

    private var clock = 1_762_800_000_000L
    private fun store() = DiaryPhotos(dir.root.resolve("photos")) { clock++ }

    private fun shot(bytes: String = "jpeg bytes"): File = dir.root.resolve("shot.jpg").apply { writeText(bytes) }

    @Test
    fun aPhotoIsKeptAsItWasGivenUnderItsPage() {
        val photos = store()
        val staged = photos.stageShot(shot("exactly these bytes"))!!
        assertTrue(DiaryPhotos.NAME.matches(staged.name))
        photos.keep("r1", listOf(staged))
        val kept = photos.of("r1")
        assertEquals(1, kept.size)
        assertEquals("exactly these bytes", kept[0].readText())
        assertFalse(staged.exists())
    }

    @Test
    fun keepingLeavesOnlyThePhotosThePageNowHas() {
        val photos = store()
        val a = photos.stageShot(shot("a"))!!
        val b = photos.stageShot(shot("b"))!!
        photos.keep("r1", listOf(a, b))
        val (keptA, keptB) = photos.of("r1")
        val c = photos.stageShot(shot("c"))!!
        photos.keep("r1", listOf(keptB, c))
        assertEquals(listOf("b", "c"), photos.of("r1").map { it.readText() })
        assertFalse(keptA.exists())
        photos.keep("r1", emptyList())
        assertTrue(photos.of("r1").isEmpty())
        assertFalse(dir.root.resolve("photos/r1").exists())
    }

    @Test
    fun photosStayInTheOrderTheyWereAdded() {
        val photos = store()
        val staged = (1..5).map { photos.stageShot(shot("$it"))!! }
        photos.keep("r1", staged.reversed())
        assertEquals(listOf("1", "2", "3", "4", "5"), photos.of("r1").map { it.readText() })
    }

    @Test
    fun aDraftFindsItsStagedPhotoByName() {
        val photos = store()
        val staged = photos.stageShot(shot())!!
        assertNotNull(photos.staged(staged.name))
        assertNull(photos.staged("../r1/${staged.name}"))
        assertNull(photos.staged("nope.jpg"))
    }

    @Test
    fun pruningLetsGoOnlyOfPagesNoLongerThere() {
        val early = store()
        val a = early.stageShot(shot("a"))!!
        val b = early.stageShot(shot("b"))!!
        early.keep("kept", listOf(a))
        early.keep("gone", listOf(b))
        // A later start: both folders are older than it.
        clock += 10_000
        dir.root.resolve("photos").walkTopDown().forEach { it.setLastModified(clock - 5_000) }
        val later = store()
        val fresh = later.stageShot(shot("fresh"))!!
        later.prune(setOf("kept"))
        assertEquals(1, later.of("kept").size)
        assertTrue(later.of("gone").isEmpty())
        // A photo picked and not saved waits, for a draft, until it is two days old.
        assertTrue(fresh.exists())
    }

    @Test
    fun onlyPicturesHaveAnEnding() {
        assertEquals("jpg", DiaryPhotos.endingOf("image/jpeg"))
        assertEquals("heic", DiaryPhotos.endingOf("image/HEIC"))
        assertNull(DiaryPhotos.endingOf("video/mp4"))
        assertNull(DiaryPhotos.endingOf(null))
    }
}
