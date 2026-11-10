package org.foyue.lotus.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfLineTest {
    private val toTraditional = mapOf('录' to '錄', '话' to '話', '选' to '選', '读' to '讀')
    private val same = { s: String -> s.map { toTraditional[it] ?: it }.joinToString("") }

    @Test
    fun aLineThatNamesTheBooksBelowIsLeftOut() {
        assertTrue(namesBooks("嘉言錄 · 白話精選 · 增廣 · 續編", listOf("嘉言录", "白话精选读本"), same))
    }

    @Test
    fun aLineABooksTitleAlreadyHoldsIsLeftOut() {
        assertTrue(namesBooks("印光大師校訂本", listOf("淨土五經（印光大師校訂本）"), same))
    }

    @Test
    fun aLineThatSaysSomethingElseStays() {
        assertFalse(namesBooks("印光大師校訂本", listOf("無量壽經"), same))
        assertFalse(namesBooks("", listOf("嘉言录"), same))
        assertFalse(namesBooks("講記 · 開示 · 問答", listOf("大安法師問答", "文昌帝君阴骘文广义节录"), same))
    }

    @Test
    fun aBookLineGivesTheNumberOnce() {
        assertEquals("820 問", bookLine("820 問", 820, "820 篇"))
        assertEquals("印光法师嘉言录 · 34 篇", bookLine("印光法师嘉言录", 34, "34 篇"))
        assertEquals("14 篇", bookLine("", 14, "14 篇"))
    }

    @Test
    fun aTitleGoesDownItsSlipInColumns() {
        assertEquals(listOf(listOf("嘉", "言", "錄")), slipColumns("嘉言錄"))
        // Each part of a title its own column, the marks between them gone.
        assertEquals(listOf(listOf("增", "廣", "文", "鈔"), listOf("上", "冊")), slipColumns("增廣文鈔 · 上冊"))
        assertEquals(listOf(listOf("佛", "說", "阿", "彌", "陀", "經"), listOf("新", "加", "坡")), slipColumns("佛說阿彌陀經（新加坡）"))
        // Figures go down the slip like the rest, each as large as a character.
        assertEquals(listOf(listOf("印", "光", "法", "師", "答", "念", "佛"), listOf("6", "0", "0", "問")).flatten(), slipColumns("印光法師答念佛600問").flatten())
        // A part too long for the slip takes two columns, the longer first.
        assertEquals(listOf(7, 6), slipColumns("挽回劫運護國救民正本清源論").map { it.size })
        // Never more columns than the slip holds, and never an empty one.
        val parts = slipColumns("觀經四帖疏 九品往生章 第三卷（新加坡）")
        assertEquals(3, parts.size)
        assertEquals("觀經四帖疏九品往生章第三卷新加坡", parts.flatten().joinToString(""))
        // Past what can be read on a slip, it says that there is more.
        assertEquals("⋯", slipColumns("念".repeat(40) + " 佛 陀 經").flatten().last())
        assertEquals(emptyList<List<String>>(), slipColumns("（）"))
    }
}
