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

    @Test
    fun aQuoteIsScriptureOnlyWhenItLiesInAVerifiedExcerpt() {
        val found = Citation(1, "復某居士書", "印光大師文鈔", "念佛之人，當孝養父母，奉事師長，慈心不殺。", "a1", 3, exact = true)
        val loose = Citation(2, "復某居士書二", "印光大師文鈔", "敦倫盡分，閑邪存誠。", "a2", null, exact = false)
        // Punctuation, marks and spacing aside, the words are in the checked excerpt.
        assertEquals(found, AnswerFormat.sourceOf("「念佛之人當孝養父母，奉事師長」[1]", listOf(found, loose)))
        // In an excerpt that was not found in our text: not shown as scripture.
        assertEquals(null, AnswerFormat.sourceOf("敦倫盡分，閑邪存誠", listOf(found, loose)))
        // Words that are not in any excerpt, and scraps too short to check.
        assertEquals(null, AnswerFormat.sourceOf("念佛之人應當孝順父母", listOf(found)))
        assertEquals(null, AnswerFormat.sourceOf("念佛", listOf(found)))
    }

    @Test
    fun aQuoteIsCheckedAgainstTheTextOnThePhone() {
        // A search excerpt is forty characters with ellipses; the paragraph itself is the whole of it.
        val snippet = Citation(
            n = 1,
            title = "復高邵麟居士書",
            bookTitle = "印光大師文鈔",
            excerpt = "…念佛之人，當孝養父母…",
            articleId = "a1",
            paragraph = 3,
            exact = true,
            passage = "念佛之人，當孝養父母，奉事師長，慈心不殺，修十善業。",
        )
        assertEquals(snippet, AnswerFormat.sourceOf("「奉事師長，慈心不殺，修十善業」[1]", listOf(snippet)))
        // A 白話 of that same paragraph is still from it.
        val withTrans = snippet.copy(passageTrans = "念佛的人，應當孝養父母，奉事師長。")
        assertEquals(withTrans, AnswerFormat.sourceOf("「應當孝養父母，奉事師長」", listOf(withTrans)))
        // Words that are in neither: not set as scripture, whatever the citation says.
        assertEquals(null, AnswerFormat.sourceOf("「念佛之人，當日日打坐」", listOf(snippet)))
    }

    @Test
    fun theMarksTheAnswerPointsAtAreReadInOrder() {
        assertEquals(listOf(2, 1, 3), AnswerFormat.cited("甲[2]乙[1，3]丙[2]"))
        assertEquals(emptyList<Int>(), AnswerFormat.cited("沒有標號"))
    }

    @Test
    fun aMarkNamingNoSourceIsLeftOut() {
        val sources = listOf(Citation(1, "復某居士書", "印光大師文鈔", ""))
        assertEquals(
            "念佛要信願[1]。\n\n[1] 《印光大師文鈔》〈復某居士書〉",
            AnswerFormat.plain("念佛要信願[1][7]。", sources),
        )
        // The picture's words are the same words, so its sources stand apart from them.
        val (body, foot) = AnswerFormat.pictured("念佛要信願[1][7]。", sources, "——蓮寶的回答")
        assertEquals("念佛要信願[1]。", body)
        assertEquals("[1] 《印光大師文鈔》〈復某居士書〉\n——蓮寶的回答", foot)
    }

    @Test
    fun readAloudLeavesOutMarksAndCitations() {
        val text = "## 要點\n念佛貴在**至誠**[1]。\n- 敦倫盡分[2，3]"
        assertEquals("要點\n念佛貴在至誠。\n敦倫盡分", AnswerFormat.spoken(text))
    }

    @Test
    fun aPictureHoldsTheWordsAndApartTheSourcesAndWhoGaveThem() {
        val cited = listOf(Citation(n = 1, title = "復某居士書", bookTitle = "印光大師文鈔", excerpt = ""))
        val (body, foot) = AnswerFormat.pictured("念佛要信願[1]。", cited, "——蓮寶的回答")
        assertEquals("念佛要信願[1]。", body)
        assertEquals("[1] 《印光大師文鈔》〈復某居士書〉\n——蓮寶的回答", foot)
        assertEquals("——蓮寶的回答", AnswerFormat.pictured("好的。", emptyList(), "——蓮寶的回答").second)
    }
}
