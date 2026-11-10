package org.foyue.lotus.ask

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextLocatorTest {
    private val paragraphs = listOf(
        "诸位大德比丘、诸位居士同修：" to null,
        "问：我在念佛号时，总是有妄念进来。怎么都抑控不了，甚至越控制反而越有。" to null,
        "敦伦尽分，闲邪存诚，诸恶莫作，众善奉行。" to "“敦伦尽分（敦笃伦常、恪尽己分），闲邪存诚”。想学佛道来脱去平凡庸俗。",
    )

    @Test
    fun findsAnExcerptDespiteWhitespaceAndAPrefixTheLocalTextDropped() {
        // The service kept the numbered title line that the local import removed.
        val excerpt = "190念佛号时，总是有妄念进来 问：我在念佛号时，总是有妄念进来。怎么都抑控不了"
        assertEquals(1, TextLocator.locate(paragraphs, excerpt))
    }

    @Test
    fun matchesTheVernacularHalfOfAPairedPassage() {
        assertEquals(2, TextLocator.locate(paragraphs, "（白话）想学佛道来脱去平凡庸俗"))
    }

    @Test
    fun matchesTheOriginalHalfOfAPairedPassage() {
        assertEquals(2, TextLocator.locate(paragraphs, "敦伦尽分，闲邪存诚，诸恶莫作\n（白话）不在本地的译文"))
    }

    @Test
    fun saysNothingRatherThanGuessing() {
        assertNull(TextLocator.locate(paragraphs, "本地文本中完全没有的一句话，不应被定位"))
    }
}
