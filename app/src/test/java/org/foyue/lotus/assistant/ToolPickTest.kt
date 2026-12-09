package org.foyue.lotus.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which tool sets a question is given. Every round pays for the whole list in its prefill, so
 * 聽, the web and a count the user said themselves are left out of a question that does not
 * point at them; the journal and the books are never left out (docs/PERFORMANCE.md).
 */
class ToolPickTest {
    @Test
    fun 聽的工具只在問到聽的時候送() {
        listOf("放大安法師講經", "聽一下阿彌陀經", "暫停", "下一集", "把音量調小", "play the recording").forEach {
            assertTrue(it, ToolPick.listen(it))
        }
        listOf("明天三點看醫生", "這週有什麼安排？", "念佛時妄念多怎麼辦", "我好累").forEach {
            assertFalse(it, ToolPick.listen(it))
        }
    }

    @Test
    fun 上網的工具只在問到外面的事時送() {
        listOf("幫我搜尋一下", "弘法寺的地址", "最近有什麼法會", "看看 https://example.org", "明天天氣怎樣").forEach {
            assertTrue(it, ToolPick.web(it))
        }
        listOf("明天三點看醫生", "我這個月念了多少佛", "《文鈔》怎麼說念佛").forEach {
            assertFalse(it, ToolPick.web(it))
        }
    }

    @Test
    fun 記功課數要有數目才送() {
        assertTrue(ToolPick.count("剛念了五百聲"))
        assertTrue(ToolPick.count("補記昨天 1000 聲"))
        // No figure anywhere: it cannot be a count of anything.
        assertFalse(ToolPick.count("我剛念佛了"))
        assertFalse(ToolPick.count("明天三點看醫生"))
    }

    @Test
    fun 請教才先在手機上查經並用細心的模型() {
        listOf("念佛時妄念多怎麼辦", "《文鈔》怎麼說回向", "持名和觀想哪個穩當", "什麼是信願行", "業障重還能往生嗎").forEach {
            assertTrue(it, ToolPick.asksScripture(it))
        }
        listOf("明天三點看醫生", "這週有什麼安排", "謝謝", "好", "幫我記一下").forEach {
            assertFalse(it, ToolPick.asksScripture(it))
        }
    }

    @Test
    fun 一句寒暄不算請教就算它帶著經裡的字() {
        // 「念」 alone would match, so a line this short is never taken for a 請教.
        assertFalse(ToolPick.asksScripture("念"))
        assertFalse(ToolPick.asksScripture("經"))
    }
}
