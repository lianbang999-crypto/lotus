package org.foyue.lotus.ask

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What is kept on a refused answer. The service writes its own words in 繁體 alone, so what is kept is the code
 * it sends beside them, which the chat says in the user's own language; its words are kept only when there is no
 * code, and a row from a version before this one holds them there and still reads.
 */
class AskFailureTest {
    @Test
    fun theCodeIsKeptRatherThanTheServicesWords() {
        val f = AskFailure(AskFailure.Kind.RateLimited, "今天的免費積分用完了，午夜會再補上。", code = "daily_quota")
        assertEquals("RateLimited:daily_quota", f.kept())
    }

    @Test
    fun withoutACodeTheServicesWordsAreKept() {
        val f = AskFailure(AskFailure.Kind.RateLimited, "今天的免費積分用完了")
        assertEquals("RateLimited:今天的免費積分用完了", f.kept())
    }

    @Test
    fun withNeitherOnlyTheKindIsKept() {
        assertEquals("Protocol", AskFailure(AskFailure.Kind.Protocol).kept())
    }
}
