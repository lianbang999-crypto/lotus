package org.foyue.lotus.core

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageTest {
    @Test
    fun readsBackWhatWasChosen() {
        AppLanguage.entries.filter { it.tag != null }.forEach { assertEquals(it, AppLanguage.of(it.tag)) }
    }

    @Test
    fun nothingChosenFollowsThePhone() {
        assertEquals(AppLanguage.System, AppLanguage.of(null))
        assertEquals(AppLanguage.System, AppLanguage.of(""))
        // Nothing of ours; the phone's own language decides, as it does when nothing is chosen.
        assertEquals(AppLanguage.System, AppLanguage.of("ja-JP"))
        assertEquals(AppLanguage.System, AppLanguage.of("zh"))
    }

    @Test
    fun aTagTheSystemLanguagePageMayHandUs() {
        // Android's own per-app language page may name a country with the script, or only a country.
        assertEquals(AppLanguage.Traditional, AppLanguage.of("zh-Hant-TW"))
        assertEquals(AppLanguage.Traditional, AppLanguage.of("zh-TW"))
        assertEquals(AppLanguage.Traditional, AppLanguage.of("zh-HK"))
        assertEquals(AppLanguage.Simplified, AppLanguage.of("zh-Hans-CN"))
        assertEquals(AppLanguage.Simplified, AppLanguage.of("zh-CN"))
        assertEquals(AppLanguage.English, AppLanguage.of("en-US"))
    }
}
