package org.foyue.lotus.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class ListenerTest {
    @Test
    fun itListensInThePhonesChineseOrElseMandarin() {
        assertEquals("zh-TW", Listener.language(Locale.TAIWAN))
        assertEquals("zh-CN", Listener.language(Locale.SIMPLIFIED_CHINESE.let { Locale.CHINA }))
        assertEquals("zh-CN", Listener.language(Locale.US))
    }
}
