package org.foyue.lotus.feature.reader

import org.foyue.lotus.corpus.BookInfo
import org.foyue.lotus.corpus.CollectionInfo
import org.foyue.lotus.corpus.RemoteBook
import org.foyue.lotus.corpus.Shelf
import org.junit.Assert.assertEquals
import org.junit.Test

class ShelfTest {
    private val bundled = BookInfo("jy", "wenchao", "嘉言錄", "", 34, sort = 2)
    private val downloaded = BookInfo("zg1", "wenchao", "增廣文鈔 · 上冊", "", 205, sort = 3)
    private val local = Shelf(listOf(CollectionInfo("wenchao", "印光大師文鈔", "", listOf(bundled, downloaded))))

    private fun remote(id: String, sort: Int, version: String = "v1") =
        RemoteBook(id, "wenchao", id, "", sort, 1, version, "$id-$version.db.gz", 100, 400, "x")

    @Test
    fun booksToDownloadTakeTheirPlaceAmongThoseHere() {
        val shelf = shelfOf(local, listOf(remote("zg1", 3), remote("xb1", 1)), mapOf("zg1" to "v1"), emptyMap())
        val books = shelf.single().books
        assertEquals(listOf("xb1", "jy", "zg1"), books.map { it.info.id })
        assertEquals(BookState.Available(remote("xb1", 1), update = false), books[0].state)
        assertEquals(BookState.Here(downloaded = false), books[1].state)
        assertEquals(BookState.Here(downloaded = true), books[2].state)
    }

    @Test
    fun aNewerVersionIsOfferedAsAnUpdate() {
        val newer = remote("zg1", 3, version = "v2")
        val shelf = shelfOf(local, listOf(newer), mapOf("zg1" to "v1"), emptyMap())
        assertEquals(BookState.Available(newer, update = true), shelf.single().books.last().state)
    }

    @Test
    fun aDownloadInProgressShowsHowFarItIs() {
        val shelf = shelfOf(local, listOf(remote("xb1", 1)), emptyMap(), mapOf("xb1" to 0.5f))
        assertEquals(BookState.Downloading(0.5f), shelf.single().books.first().state)
    }

    @Test
    fun withoutTheListOnlyWhatIsHereShows() {
        val shelf = shelfOf(local, null, mapOf("zg1" to "v1"), emptyMap())
        assertEquals(listOf("jy", "zg1"), shelf.single().books.map { it.info.id })
    }
}
