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
}
