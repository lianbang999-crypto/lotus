package org.foyue.lotus.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChoicesTest {
    @Test
    fun readsAQuestionAndItsOptions() {
        assertEquals(
            Choices("幾點提醒你？", listOf("早上七點", "早上八點", "不用提醒")),
            Choices.of("""{"question":" 幾點提醒你？ ","options":["早上七點","早上八點"," 不用提醒 "]}"""),
        )
    }

    @Test
    fun blanksAndRepeatsAreDroppedAndTwoToFourRemain() {
        assertEquals(listOf("今天", "明天"), Choices.of("""{"options":["今天","","明天","今天"]}""")?.options)
        assertNull(Choices.of("""{"options":["只有一個"]}"""))
        assertNull(Choices.of("""{"options":["一","二","三","四","五"]}"""))
        assertNull(Choices.of("""{"question":"沒有選項"}"""))
        assertNull(Choices.of("not json"))
    }
}
