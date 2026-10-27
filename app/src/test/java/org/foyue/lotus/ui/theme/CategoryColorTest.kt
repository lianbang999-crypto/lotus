package org.foyue.lotus.ui.theme

import androidx.compose.ui.graphics.Color
import org.foyue.lotus.data.DefaultCategories
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryColorTest {
    private val white = Color(0xFFFFFFFF)
    private val ink = Color(0xFF1F1F1F)
    private val darkPaper = Color(0xFF121212)
    private val darkInk = Color(0xFFEDEDED)

    @Test
    fun theLifebearPaletteIsFortyEightInRowsOfSix() {
        assertEquals(48, CategoryColor.palette.size)
        assertEquals(48, CategoryColor.palette.map { it.key }.toSet().size)
        assertEquals(0, CategoryColor.palette.size % CategoryColor.COLUMNS)
        assertEquals(Color(0xFFE60922), CategoryColor.of("c09").color)
    }

    @Test
    fun everyShadeCarriesWordsAtFourAndAHalfToOne() {
        CategoryColor.palette.forEach { c ->
            val ratio = contrast(c.onColor, c.color)
            assertTrue("${c.key} reads at $ratio", ratio >= 4.5f)
        }
    }

    @Test
    fun everyShadeShowsAsARingOnBothPages() {
        CategoryColor.palette.forEach { c ->
            assertTrue("${c.key} on white", contrast(outlineOn(c.color, white, ink), white) >= 3f)
            assertTrue("${c.key} on dark", contrast(outlineOn(c.color, darkPaper, darkInk), darkPaper) >= 3f)
        }
        // A colour that already shows is left as it is.
        val blue = CategoryColor.of("c33").color
        assertEquals(blue, outlineOn(blue, white, ink))
    }

    @Test
    fun categoriesSavedWithTheEarlierColoursStillHaveOne() {
        listOf("rose", "purple", "blue", "green", "brown", "slate", "orange", "teal", "indigo", "pink", "olive", "gold").forEach { key ->
            assertTrue(key, CategoryColor.of(key) in CategoryColor.palette)
            assertTrue(key, CategoryColor.of(key) != CategoryColor.Uncategorized || key == "slate")
        }
        assertEquals(CategoryColor.Uncategorized, CategoryColor.of(null))
        assertEquals(CategoryColor.Uncategorized, CategoryColor.of("no-such-colour"))
    }

    @Test
    fun theDefaultCategoriesUseTheirOwnColours() {
        val colors = DefaultCategories.all.map { CategoryColor.of(it.color) }
        assertEquals(colors.size, colors.toSet().size)
        assertTrue(colors.none { it == CategoryColor.Uncategorized })
        // Their bars keep Lifebear's white words.
        assertTrue(colors.all { it.onColor == Color.White })
    }
}
