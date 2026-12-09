package org.foyue.lotus.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/**
 * Which questions the phone answers whole by itself. Taking one it should not is the real mistake
 * here — 蓮寶 would never see it — so anything with a second clause, or asking what to do rather
 * than what there is, goes to 蓮寶 as before.
 */
class LocalAskTest {
    private val today = LocalDate.of(2026, 12, 9)

    private fun ask(text: String) = LocalAsk.of(text, today)

    @Test
    fun 問今天有什麼事就在手機上答() {
        val a = ask("今天有什麼安排？")
        assertNotNull(a)
        assertEquals(LocalAsk.Kind.Agenda, a!!.kind)
        assertEquals(today, a.from)
        assertEquals(today, a.to)
        listOf("有什麼事", "今天有什麼事？", "明天有哪些行程", "這週有什麼待辦", "今天要做什麼").forEach {
            assertEquals(it, LocalAsk.Kind.Agenda, ask(it)?.kind)
        }
    }

    @Test
    fun 說了哪一段日子就照那一段() {
        assertEquals(today.plusDays(1), ask("明天有什麼事")!!.from)
        assertEquals(today.plusDays(1), ask("明天有什麼事")!!.to)
        assertEquals(today.plusDays(6), ask("這週有什麼事")!!.to)
        assertEquals(LocalDate.of(2026, 12, 1), ask("這個月有什麼事")!!.from)
        assertEquals(LocalDate.of(2026, 12, 31), ask("這個月有什麼事")!!.to)
        // Nothing said about a day is today, as 每日一覽 takes it.
        assertEquals(today, ask("有什麼安排")!!.from)
    }

    @Test
    fun 問念了多少也在手機上答() {
        listOf("今天念了多少聲", "這個月念了多少佛", "這週誦了幾遍", "今天拜了多少拜").forEach {
            assertEquals(it, LocalAsk.Kind.Recited, ask(it)?.kind)
        }
        // A 功課 with no number asked for is not this question.
        assertNull(ask("我剛念佛了"))
        assertNull(ask("今天的功課"))
    }

    @Test
    fun 要怎麼辦或要改的都交給蓮寶() {
        listOf(
            "這週有什麼事，要不要調整",
            "今天有什麼事？幫我加一件",
            "念佛念不下去怎麼辦",
            "這個月念得夠不夠",
            "明天的事提醒我一下",
            "把今天的事改一下",
        ).forEach { assertNull(it, ask(it)) }
    }

    @Test
    fun 太長或多行的都交給蓮寶() {
        assertNull(ask("今天有什麼安排我想先把早課做完再看別的事"))
        assertNull(ask("今天有什麼事\n還有念了多少"))
        assertNull(ask(""))
        assertNull(ask("   "))
    }

    @Test
    fun 請教與心情都不在這裡答() {
        listOf("念佛時妄念多怎麼辦", "我好累", "謝謝", "《文鈔》怎麼說回向").forEach { assertNull(it, ask(it)) }
    }
}
