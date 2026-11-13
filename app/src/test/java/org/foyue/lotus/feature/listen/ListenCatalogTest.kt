package org.foyue.lotus.feature.listen

import org.foyue.lotus.data.ListenMemory
import org.foyue.lotus.data.ListenPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenCatalogTest {
    @Test
    fun readsTheCatalogAsTheSiteWritesIt() {
        val series = parseCatalog(
            """
            {"name":"佛乐","generatedAt":"2026-07-02","totalEpisodes":2,"series":[
              {"id":"amtj","title":"《佛说阿弥陀经》","cat":"讲经","count":1,"totalDur":100,"bucket":"daan",
               "episodes":[{"i":0,"title":"第1讲","key":"阿弥陀经/第1讲.mp3","dur":100,"size":2048}]},
              {"id":"empty","title":"没有集","cat":"讲经","bucket":"daan","episodes":[]}
            ]}
            """,
        )
        assertEquals(listOf("amtj"), series.map { it.id })
        assertEquals(ListenEpisode("第1讲", "阿弥陀经/第1讲.mp3", 100, 2048), series.single().episodes.single())
    }

    @Test
    fun everyPartOfAnAudioNameIsEncodedOnItsOwn() {
        assertEquals(
            "https://foyue.org/audio/fohao/%E4%BD%9B%E5%8F%B7.mp3",
            audioUrl("fohao", "佛号.mp3"),
        )
        // The folder stays a folder; a space inside a name does not end it.
        assertEquals(
            "https://foyue.org/audio/daan/%E3%80%8A%E7%BB%8F%E3%80%8B/%E7%AC%AC%2001%20%E8%AE%B2.mp3",
            audioUrl("daan", "《经》/第 01 讲.mp3"),
        )
    }

    @Test
    fun aPlaceAtTheVeryEndIsTheStartNextTime() {
        assertEquals(60_000L, placeToKeep(60_000, 100_000))
        assertEquals(0L, placeToKeep(96_000, 100_000))
        // Before the player knows the length, the place is kept as it is.
        assertEquals(60_000L, placeToKeep(60_000, -1))
        assertEquals(0L, placeToKeep(-5, 100_000))
    }

    @Test
    fun goingBackStartsAFewSecondsBefore() {
        assertEquals(57_000L, resumeFrom(60_000))
        assertEquals(0L, resumeFrom(1_000))
    }

    @Test
    fun theClockReads() {
        assertEquals("0:05", clock(5_000))
        assertEquals("12:30", clock(750_000))
        assertEquals("1:02:05", clock(3_725_000))
    }

    @Test
    fun theMemoryKeepsPlacesAndSurvivesAnUnreadableCopy() {
        val kept = ListenMemory(last = "amtj", speed = 1.25f, places = mapOf("amtj" to ListenPlace("a/b.mp3", 42)))
        assertEquals(kept, ListenMemory.read(kept.write()))
        assertEquals(ListenMemory(), ListenMemory.read("not json"))
    }

    @Test
    fun heardMarksAreKeptBySeriesAndAnOlderCopyHasNone() {
        val kept = ListenMemory(heard = mapOf("amtj" to setOf("a/1.mp3", "a/2.mp3")))
        val back = ListenMemory.read(kept.write())
        assertEquals(kept, back)
        assertTrue(back.heard("amtj", "a/2.mp3"))
        assertFalse(back.heard("amtj", "a/3.mp3"))
        assertFalse(back.heard("wlsjy", "a/1.mp3"))
        // What was written before marks were kept reads as none heard.
        val older = ListenMemory.read("""{"last":"amtj","speed":1.0,"places":{}}""")
        assertTrue(older.heard.isEmpty())
        assertEquals("amtj", older.last)
    }

    @Test
    fun heardToItsEndIsTheLastFewSeconds() {
        assertTrue(nearEnd(96_000, 100_000))
        assertFalse(nearEnd(90_000, 100_000))
        assertFalse(nearEnd(0, -1))
    }
}
