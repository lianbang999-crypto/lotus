package org.foyue.lotus.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StickerSetTest {
    @Test
    fun `a key is what a journal stores, so every earlier one still answers`() {
        listOf(
            "mala", "sunrise", "moon", "sutra", "fish", "meal", "lotus", "heart", "home", "tea", "walk", "bike",
            "cake", "gift", "notebook", "basket", "travel", "medicine", "plant", "sleep", "sun", "rain", "joy", "calm",
        ).forEach { key -> assertNotNull(key, StickerArt.of(key)) }
    }

    @Test
    fun `no two stickers share a key`() {
        assertEquals(StickerArt.entries.size, StickerArt.entries.map { it.key }.toSet().size)
    }

    @Test
    fun `every sticker offered has a theme, and every theme something to offer`() {
        StickerPack.entries.forEach { theme -> assertTrue("$theme", StickerArt.entries.any { it.pack == theme }) }
        assertEquals(24, StickerArt.entries.count { it.pack == StickerPack.Default })
    }
}
