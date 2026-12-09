package org.foyue.lotus.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 關於我 is searched by the words a question shares with it, so one word for a thing has to find
 * the others: 「我母親怎麼樣」 must reach 「媽媽住在台中」. Nothing kept or sent is rewritten.
 */
class MemoryWordsTest {
    private fun shares(a: String, b: String): Boolean {
        val x = MemoryRank.tokensOf(MemoryWords.canonical(a))
        val y = MemoryRank.tokensOf(MemoryWords.canonical(b))
        return x.any { it in y }
    }

    @Test
    fun 同一個人換個說法也找得到() {
        assertTrue(shares("我母親怎麼樣", "媽媽住在台中"))
        assertTrue(shares("爸爸的身體", "我爸有高血壓"))
        assertTrue(shares("老婆的生日", "妻子吃素"))
        assertTrue(shares("奶奶在醫院", "外婆住院"))
    }

    @Test
    fun 身體與修行的說法也通() {
        assertTrue(shares("睡不着怎麼辦", "有失眠"))
        assertTrue(shares("血壓高", "母親有高血壓"))
        assertTrue(shares("早上的晨課", "六點做早課"))
        assertTrue(shares("打佛七", "十二月要參加共修"))
        assertTrue(shares("散亂怎麼對治", "妄念多的時候念佛"))
    }

    @Test
    fun 不同的事不會被湊在一起() {
        assertEquals(false, shares("媽媽好些沒有", "我爸有高血壓"))
        assertEquals(false, shares("考試準備得怎樣", "每天念佛三千聲"))
        // A feeling is not a term of practice: 「心裡很亂」 does not reach the 妄念 memories.
        assertEquals(false, shares("心裡很亂", "妄念多的時候念佛"))
    }

    @Test
    fun 只改用來比對的那一份() {
        // The one that stands for the group is what both sides are written as; what is kept is not touched.
        assertEquals("母親住在台中", MemoryWords.canonical("媽媽住在台中"))
        assertEquals("", MemoryWords.canonical(""))
        // A word in no group comes through as it was.
        assertEquals("每天抄經一頁", MemoryWords.canonical("每天抄經一頁"))
    }
}
