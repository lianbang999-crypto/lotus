package org.foyue.lotus

import android.content.Intent
import org.foyue.lotus.MainActivity.Companion.MAX_ASK_TEXT
import org.foyue.lotus.MainActivity.Companion.sharedText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedTextTest {
    @Test
    fun chosenOrSharedTextIsTaken() {
        assertEquals("念佛時妄念多", sharedText(Intent.ACTION_PROCESS_TEXT, "text/plain", " 念佛時妄念多 ", null))
        assertEquals("但能念佛，即是本分", sharedText(Intent.ACTION_SEND, "text/plain", null, "但能念佛，即是本分"))
    }

    @Test
    fun nothingToAskAboutIsNothing() {
        assertNull(sharedText(Intent.ACTION_SEND, "text/plain", null, "   "))
        assertNull(sharedText(Intent.ACTION_SEND, "image/png", null, "a caption"))
        assertNull(sharedText(Intent.ACTION_MAIN, null, "x", "y"))
        assertNull(sharedText(null, null, null, null))
    }

    @Test
    fun aLongSelectionIsCutNotRefused() {
        val long = "南無阿彌陀佛".repeat(1_000)
        assertEquals(MAX_ASK_TEXT, sharedText(Intent.ACTION_PROCESS_TEXT, "text/plain", long, null)!!.length)
    }
}
