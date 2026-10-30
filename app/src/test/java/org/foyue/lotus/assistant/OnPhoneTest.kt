package org.foyue.lotus.assistant

import org.foyue.lotus.data.RecordType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Which sentences become a card on the phone, and which still go to 蓮寶's model. */
class OnPhoneTest {
    private val today = LocalDate.of(2026, 10, 30) // a Friday

    @Test
    fun aDayAndATimeMakeAnEventOnThePhone() {
        assertEquals(OnPhone.Thing(RecordType.Event, "看醫生", LocalDate.of(2026, 10, 31), 15 * 60), OnPhone.of("明天下午三點看醫生", today))
        assertEquals(OnPhone.Thing(RecordType.Event, "共修", LocalDate.of(2026, 11, 3), 19 * 60 + 30), OnPhone.of("11月3日 19:30 共修。", today))
    }

    @Test
    fun aDayAloneNeedsTheUserToAskForIt() {
        assertEquals(OnPhone.Thing(RecordType.Todo, "交報告", LocalDate.of(2026, 11, 1), null), OnPhone.of("提醒我後天交報告", today))
        assertEquals(OnPhone.Thing(RecordType.Todo, "買香", LocalDate.of(2026, 10, 31), null), OnPhone.of("記得明天買香", today))
        assertNull(OnPhone.of("明天買香", today))
    }

    @Test
    fun anythingMoreGoesToTheModel() {
        for (s in listOf(
            "明天三點看醫生嗎", "明天三點要做什麼？", "明天三點看醫生，順便買菜", "明天三點看醫生和買菜",
            "每天晚上九點念佛", "明天三點的會改到四點", "取消明天三點的會", "明天三點看醫生，提前一小時提醒我",
            "幫我查明天三點有什麼", "明天三點", "看醫生", "昨天三點看醫生",
            "今天下午三點去醫院看了媽媽，她氣色好多了，心裡很歡喜，感恩佛菩薩加持",
            "明天三點\n看醫生",
        )) assertNull(s, OnPhone.of(s, today))
    }

    @Test
    fun greetingsAndThanksAreSmallTalkAndNothingElse() {
        for (s in listOf("謝謝", "謝謝蓮寶！", "早安", "晚安～", "阿彌陀佛", "感恩", "好的", "辛苦了", "哈哈")) assert(OnPhone.isSmallTalk(s)) { s }
        for (s in listOf(
            "", "今天好累", "明天三點看醫生", "謝謝，再幫我記一件事", "你好嗎", "念佛要注意什麼", "幫我看看", "我想問一下",
            "法會", "早課做完了", "謝謝你今天提醒我吃藥還有幫我安排", "3",
        )) assert(!OnPhone.isSmallTalk(s)) { s }
    }
}
