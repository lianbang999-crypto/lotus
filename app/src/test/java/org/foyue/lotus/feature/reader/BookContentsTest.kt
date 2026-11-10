package org.foyue.lotus.feature.reader

import org.foyue.lotus.corpus.ArticleEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class BookContentsTest {
    private fun entry(sort: Int, part: String, title: String) =
        ArticleEntry("a$sort", "jy", sort, part, "", title, "", hasTrans = false, chars = 100)

    @Test
    fun aPartThatIsItsOneArticleNeedsNoHeader() {
        val entries = listOf(
            entry(1, "卷首", "印光大師語"),
            entry(2, "卷首", "嘉言錄重排序"),
            entry(3, "一、讚淨土超勝", "一、讚淨土超勝"),
            entry(4, "二、誡信願真切", "甲、示真信切願"),
            entry(5, "三、示修持方法", "三、示修持方法 "),
        )
        assertEquals(setOf("一、讚淨土超勝", "三、示修持方法"), untitledParts(entries))
    }

    @Test
    fun aLoneArticleWithItsOwnNameKeepsTheHeader() {
        assertEquals(emptySet<String>(), untitledParts(listOf(entry(1, "二、誡信願真切", "甲、示真信切願"), entry(2, "", ""))))
    }
}
