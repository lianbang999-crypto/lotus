package org.foyue.lotus.feature.chat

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
}
