package org.foyue.lotus.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class ScriptModeTest {
    @Test
    fun followsTheSystemLanguageUntilChosen() {
        assertEquals(ScriptMode.Traditional, ScriptMode.defaultFor(Locale.TAIWAN))
        assertEquals(ScriptMode.Traditional, ScriptMode.defaultFor(Locale.forLanguageTag("zh-HK")))
        assertEquals(ScriptMode.Traditional, ScriptMode.defaultFor(Locale.forLanguageTag("zh-Hant-SG")))
        assertEquals(ScriptMode.Simplified, ScriptMode.defaultFor(Locale.SIMPLIFIED_CHINESE))
        assertEquals(ScriptMode.Simplified, ScriptMode.defaultFor(Locale.forLanguageTag("zh")))
        assertEquals(ScriptMode.Traditional, ScriptMode.defaultFor(Locale.US))
    }
}
