package org.foyue.lotus.assistant

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.foyue.lotus.data.AnswerLength
import org.foyue.lotus.data.SpeakingStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** 蓮寶's instructions are put together on the service (server/test/prompt.test.ts); the app sends what is true now. */
class PromptTest {
    private val at = ZonedDateTime.of(2026, 10, 28, 9, 0, 0, 0, ZoneId.of("Asia/Taipei"))

    @Test
    fun todayGoesWithItsLunarDayAndHolyDay() {
        val b = Prompt.brief(at, emptyList())
        assertEquals("2026-10-28", b.today)
        assertEquals("週三", b.weekday)
        assertEquals("農曆九月十九（觀世音菩薩出家日）", b.lunar)
        assertEquals("09:00", b.clock)
        assertEquals("Asia/Taipei", b.zone)
        assertEquals("農曆九月十八", Prompt.brief(at.minusDays(1), emptyList()).lunar)
    }

    @Test
    fun 實況與手機先查到的段落只在有的時候才送() {
        val plain = Prompt.brief(at, emptyList()).toJson()
        assertFalse("living" in plain)
        assertFalse("found" in plain)
        assertFalse("asking" in plain)
        val full = Prompt.brief(
            at, emptyList(),
            living = listOf("今天 3 件待辦（2 件還沒做）、2 件日程；這七天共 11 件"),
            found = listOf("〈復高邵麟居士書〉《印光大師文鈔》 articleId=wen-01 paragraph=4 — 念佛之人"),
            asking = true,
        ).toJson()
        assertEquals(
            listOf("今天 3 件待辦（2 件還沒做）、2 件日程；這七天共 11 件"),
            full["living"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertEquals(1, full["found"]!!.jsonArray.size)
        assertTrue(full["asking"]!!.jsonPrimitive.content.toBoolean())
    }

    @Test
    fun theBriefIsWhatTheServiceReads() {
        val b = Prompt.brief(
            at, listOf("早課"), listOf("修行", "生活"), listOf("早上六點做早課"),
            style = SpeakingStyle(AnswerLength.Short, points = true), simplified = true,
        ).copy(closing = true)
        val o = b.toJson()
        assertEquals(Prompt.VERSION, o["v"]!!.jsonPrimitive.content.toInt())
        assertEquals("answer", o["task"]!!.jsonPrimitive.content)
        assertEquals(listOf("修行", "生活"), o["categories"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("早課"), o["tags"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("早上六點做早課"), o["about"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("short", o["length"]!!.jsonPrimitive.content)
        assertEquals("true", o["points"]!!.jsonPrimitive.content)
        assertEquals("true", o["simplified"]!!.jsonPrimitive.content)
        assertEquals("true", o["closing"]!!.jsonPrimitive.content)
        assertEquals("small_talk", b.copy(task = PromptBrief.Task.SmallTalk).toJson()["task"]!!.jsonPrimitive.content)
        assertTrue(o["scripture"]!!.jsonArray.isEmpty())
    }

    @Test
    fun anEnglishInterfaceIsSaidOnlyWhenItIsEnglish() {
        val at = java.time.ZonedDateTime.of(2026, 10, 28, 9, 0, 0, 0, java.time.ZoneId.of("Asia/Taipei"))
        assertFalse(Prompt.brief(at, emptyList()).toJson().containsKey("english"))
        val en = Prompt.brief(at, emptyList(), english = true)
        assertEquals("true", en.toJson()["english"].toString())
    }
}
