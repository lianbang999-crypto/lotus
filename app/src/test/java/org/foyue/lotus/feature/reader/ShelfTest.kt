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
    private val local = Shelf(
        listOf(
            CollectionInfo("wenchao", "印光大師文鈔", "", listOf(bundled, downloaded)),
            CollectionInfo("daan", "大安法師文庫", "", emptyList()),
        ),
    )

    private fun remote(id: String, sort: Int, version: String = "v1", collection: String = "wenchao") =
        RemoteBook(id, collection, id, "", sort, 1, version, "$id-$version.db.gz", 100, 400, "x")

    @Test
    fun theShelfHoldsOnlyWhatIsHere() {
        val shelf = shelfOf(local, mapOf("zg1" to "v1"), emptyMap())
        assertEquals(listOf("wenchao"), shelf.map { it.id })
        assertEquals(listOf("jy", "zg1"), shelf.single().books.map { it.info.id })
        assertEquals(BookState.Here(downloaded = false), shelf.single().books[0].state)
        assertEquals(BookState.Here(downloaded = true), shelf.single().books[1].state)
    }

    @Test
    fun anUpdateComingDownShowsOnTheShelf() {
        val shelf = shelfOf(local, mapOf("zg1" to "v1"), mapOf("zg1" to 0.5f))
        assertEquals(BookState.Downloading(0.5f), shelf.single().books[1].state)
    }

    @Test
    fun theLibraryListsEachBookWithWhereItStands() {
        val newer = remote("zg1", 3, version = "v2")
        val library = libraryOf(
            local,
            listOf(newer, remote("xb1", 1), remote("da-s1", 1, collection = "daan"), remote("xb2", 2)),
            mapOf("zg1" to "v1"),
            mapOf("xb2" to 0.25f),
        )
        assertEquals(listOf("wenchao", "daan"), library.map { it.id })
        assertEquals("大安法師文庫", library[1].title)
        val books = library[0].books
        assertEquals(listOf("xb1", "xb2", "zg1"), books.map { it.info.id })
        assertEquals(BookState.Available(remote("xb1", 1), update = false), books[0].state)
        assertEquals(BookState.Downloading(0.25f), books[1].state)
        assertEquals(BookState.Available(newer, update = true), books[2].state)
    }

    @Test
    fun aBookAlreadyDownloadedIsHereOnTheLibraryToo() {
        val library = libraryOf(local, listOf(remote("zg1", 3)), mapOf("zg1" to "v1"), emptyMap())
        assertEquals(BookState.Here(downloaded = true), library.single().books.single().state)
    }
}
