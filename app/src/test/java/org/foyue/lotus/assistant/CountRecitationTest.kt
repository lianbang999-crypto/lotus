package org.foyue.lotus.assistant

import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.data.PracticeId
import org.foyue.lotus.data.PracticeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Which 功課 a count 蓮寶 was told goes to. It may only count one the user keeps: a 功課's unit is
 * theirs to set and it keeps the unit it was first counted in, so an unknown name is refused rather
 * than added or put on a 功課 that merely looks like it.
 */
class CountRecitationTest {
    private val dabeizhou = PracticeId.of("大悲咒")
    private val amitabha = PracticeId.of("南無阿彌陀佛")
    private val settings = CounterSettings(
        own = listOf(dabeizhou),
        names = mapOf(dabeizhou to "大悲咒"),
        units = mapOf(dabeizhou to PracticeUnit.Bian),
    )

    @Test
    fun aNameTheUserKeepsIsFound() {
        assertEquals(amitabha, RecordTools.practiceNamed(settings, "南無阿彌陀佛"))
        assertEquals(dabeizhou, RecordTools.practiceNamed(settings, "大悲咒"))
    }

    @Test
    fun simplifiedFindsTheTraditionalName() {
        // The forms the app hands in are ChineseScript.variants: as typed, simplified, traditional.
        val forms = listOf("南无阿弥陀佛", "南无阿弥陀佛", "南無阿彌陀佛")
        assertEquals(amitabha, RecordTools.practiceNamed(settings, "南无阿弥陀佛", forms))
    }

    @Test
    fun spacesDoNotMatter() {
        assertEquals(dabeizhou, RecordTools.practiceNamed(settings, " 大悲咒 "))
        assertEquals(amitabha, RecordTools.practiceNamed(settings, "南無 阿彌陀佛"))
    }

    @Test
    fun theIdItselfIsTaken() {
        assertEquals(dabeizhou, RecordTools.practiceNamed(settings, dabeizhou))
    }

    @Test
    fun aPracticeTheUserDoesNotKeepIsRefused() {
        assertNull(RecordTools.practiceNamed(settings, "金剛經"))
        assertNull(RecordTools.practiceNamed(settings, "   "))
    }
}
