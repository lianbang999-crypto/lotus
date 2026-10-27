package org.foyue.lotus.feature.chat

import org.foyue.lotus.ask.Citation
import org.junit.Assert.assertEquals
import org.junit.Test

class AnswerFormatTest {
    @Test
    fun splitsHeadingsItemsAndParagraphs() {
        val text = """
            念佛摄心，贵在至诚[1]。

            ## 一、记数念佛
            1. 心中默记十句[2][3]
            - 不急不缓
            一、恭敬心
        """.trimIndent()
        assertEquals(
            listOf(
                Block.Para("念佛摄心，贵在至诚[1]。"),
                Block.Heading("一、记数念佛"),
                Block.Item("1.", "心中默记十句[2][3]"),
                Block.Item("•", "不急不缓"),
                Block.Heading("一、恭敬心"),
            ),
            AnswerFormat.blocks(text),
        )
    }

    @Test
    fun quotedPassagesAreSetApart() {
        val text = """
            依《印光大師文鈔》：
            > 念佛之法，唯在至誠懇切[1]。
            >
            這是說要用心。
        """.trimIndent()
        assertEquals(
            listOf(
                Block.Para("依《印光大師文鈔》："),
                Block.Quote("念佛之法，唯在至誠懇切[1]。"),
                Block.Para("這是說要用心。"),
            ),
            AnswerFormat.blocks(text),
        )
    }

    @Test
    fun recognisesCitationGroups() {
        val marks = AnswerFormat.inline.findAll("甲[1]乙[2，3]丙[4][5]").mapNotNull { it.groups[2]?.value }.toList()
        assertEquals(listOf("1", "2，3", "4", "5"), marks)
    }

    @Test
    fun plainTextDropsMarksAndListsTheCitedSources() {
        val text = """
            ## 念佛要旨
            念佛**贵在至诚**[1,2]。
            > 但能至诚，自得感通
            - 不急不缓[2]
        """.trimIndent()
        val sources = listOf(
            Citation(1, "复永嘉某居士书", "印光大师文钞", ""),
            Citation(2, "与某居士书", "印光大师文钞", ""),
            Citation(3, "未被引用", "印光大师文钞", ""),
        )
        assertEquals(
            "念佛要旨\n念佛贵在至诚[1][2]。\n「但能至诚，自得感通」\n• 不急不缓[2]\n\n" +
                "[1] 《印光大师文钞》〈复永嘉某居士书〉\n[2] 《印光大师文钞》〈与某居士书〉",
            AnswerFormat.plain(text, sources),
        )
        // Nothing cited, nothing listed; a passage already in 「」 is not wrapped twice.
        assertEquals("「至诚」", AnswerFormat.plain("> 「至诚」", sources))
    }
}
