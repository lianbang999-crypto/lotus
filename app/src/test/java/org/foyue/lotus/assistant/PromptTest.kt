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
    fun theShortWordsForATypedAddressKeepTheAppsPromises() {
        val p = OwnPrompt.system(Prompt.brief(at, emptyList(), listOf("修行")))
        assertTrue(p.contains("守則是十善"))
        assertTrue(p.contains("不拿來要求用戶"))
        assertTrue(p.contains("先出確認卡片"))
        assertTrue(p.contains("lunar_calendar"))
        assertTrue(p.contains("2026-10-28（週三，農曆九月十九（觀世音菩薩出家日））"))
        assertTrue(p.contains("分類從這些裡選：修行"))
        // Someone to talk with, answering as a friend talks.
        assertTrue(p.contains("可以談心的善友") && p.contains("先接住他說的") && p.contains("不說自己有感受"))
        assertTrue(p.contains("聊天一到三句、八十字內") && p.contains("用戶寫得短，你就答得短"))
        assertFalse(p.contains("上限"))
        val closing = OwnPrompt.system(Prompt.brief(at, emptyList()).copy(closing = true))
        assertTrue(closing.contains("到上限"))
        val small = OwnPrompt.system(Prompt.brief(at, emptyList()).copy(task = PromptBrief.Task.SmallTalk))
        assertTrue(small.contains(OwnPrompt.HAND_ON))
        // 關於我's two still ask for the JSON the organizer reads.
        assertTrue(OwnPrompt.system(PromptBrief(task = PromptBrief.Task.MemoryKeep)).contains("""{"add":[],"update":[]}"""))
        assertTrue(OwnPrompt.system(PromptBrief(task = PromptBrief.Task.MemoryTidy)).contains("""{"merge":[],"drop":[]}"""))
    }

    @Test
    fun onlyTheServicesTheProjectsServiceKnowsArePassedOn() {
        assertTrue(OpenAiCompatModel.passedOn("https://api.deepseek.com/v1/"))
        assertTrue(OpenAiCompatModel.passedOn(OpenAiCompatModel.SILICONFLOW))
        assertFalse(OpenAiCompatModel.passedOn("https://my-proxy.example/v1"))
        // The same ten the app's KeyFinder tells apart.
        assertEquals(KeyFinder.ALL.map { it.baseUrl }.toSet(), OpenAiCompatModel.OWN_BASES)
    }

    @Test
    fun anEnglishInterfaceIsSaidOnlyWhenItIsEnglish() {
        val at = java.time.ZonedDateTime.of(2026, 10, 28, 9, 0, 0, 0, java.time.ZoneId.of("Asia/Taipei"))
        org.junit.Assert.assertFalse(Prompt.brief(at, emptyList()).toJson().containsKey("english"))
        val en = Prompt.brief(at, emptyList(), english = true)
        assertEquals("true", en.toJson()["english"].toString())
        org.junit.Assert.assertTrue(OwnPrompt.system(en).contains("用英文回答"))
    }
}
