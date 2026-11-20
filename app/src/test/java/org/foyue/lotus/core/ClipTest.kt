package org.foyue.lotus.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A cut never falls inside a character: half an emoji is not a letter. */
class ClipTest {
    @Test
    fun shortTextIsLeftAlone() {
        assertEquals("念佛", Clip.to("念佛", 10))
        assertEquals("念佛", Clip.to("念佛", 2))
        assertFalse(Clip.over("念佛", 2))
        assertTrue(Clip.over("念佛一聲", 2))
    }

    @Test
    fun aPairAtTheLimitIsLeftOutWhole() {
        // 🌸 is two UTF-16 units; cutting at 3 would keep only its first half.
        val text = "念佛🌸"
        assertEquals("念佛", Clip.to(text, 3))
        assertEquals("念佛🌸", Clip.to(text, 4))
        assertEquals("念", Clip.to(text, 1))
        // Nothing a cut leaves behind is ever a lone surrogate.
        for (n in 0..text.length) {
            val cut = Clip.to(text, n)
            assertFalse("cut at $n left half a character", cut.isNotEmpty() && Character.isHighSurrogate(cut.last()))
        }
    }

    @Test
    fun rareHanziAreCharactersToo() {
        val text = "經" + "𠀀" // 𠀀, beyond the basic plane
        assertEquals("經", Clip.to(text, 2))
        assertEquals(text, Clip.to(text, 3))
    }

    @Test
    fun anEmptyLimitKeepsNothing() {
        assertEquals("", Clip.to("🌸", 0))
        assertEquals("", Clip.to("🌸", 1))
    }
}
