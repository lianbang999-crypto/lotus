package org.foyue.lotus.ask

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The window a book agent is told: whole exchanges, beginning at a question, within its six slots. */
class AskHistoryTest {
    private fun q(text: String) = Turn(true, text)
    private fun a(text: String) = Turn(false, text)

    @Test
    fun itBeginsAtAQuestionAndNeverOnHalfAnExchange() {
        // What the thread holds when the window of an earlier day fell in the middle.
        val history = listOf(a("更早的答"), q("問一"), a("答一"), q("問二"), a("答二"))
        val kept = AskHistory.window(history, 5)
        assertEquals(listOf("問一", "答一", "問二", "答二"), kept.map { it.text })
        assertTrue(kept.first().fromUser)
    }

    @Test
    fun fiveSlotsHoldTwoExchangesAndSixHoldThree() {
        val history = (1..4).flatMap { listOf(q("問$it"), a("答$it")) }
        assertEquals(listOf("問3", "答3", "問4", "答4"), AskHistory.window(history, 5).map { it.text })
        assertEquals(listOf("問2", "答2", "問3", "答3", "問4", "答4"), AskHistory.window(history, 6).map { it.text })
        // Never more than the exchanges it keeps, however many slots there are.
        assertEquals(AskHistory.EXCHANGES * 2, AskHistory.window(history, 20).size)
    }

    @Test
    fun aQuestionWhoseAnswerIsNotThereIsLeftOut() {
        // A failed answer is already gone from what the chat sends, leaving two questions in a row.
        val history = listOf(q("沒答的那一問"), q("問二"), a("答二"))
        assertEquals(listOf("問二", "答二"), AskHistory.window(history, 6).map { it.text })
        // And a question left standing at the end does not hide the exchange before it.
        val open = listOf(q("問一"), a("答一"), q("還沒答的"))
        assertEquals(listOf("問一", "答一"), AskHistory.window(open, 6).map { it.text })
    }

    @Test
    fun marksOfAnEarlierTurnAreTakenOutOfTheAnswer() {
        val history = listOf(q("淨土三資糧是什麼[1]"), a("信、願、行[1]，缺一不可[2,3]。"))
        val kept = AskHistory.window(history, 6)
        assertEquals("信、願、行，缺一不可。", kept[1].text)
        // The user's own words are theirs, brackets and all.
        assertEquals("淨土三資糧是什麼[1]", kept[0].text)
    }

    @Test
    fun aLongTurnIsCutAtAWholeCharacterAndTwoOfThemFillTheWindow() {
        // The cut falls where a 🙏 stands, which is two UTF-16 units: it is left out whole.
        val long = "念".repeat(AskHistory.MESSAGE_CHARS - 1) + "🙏念"
        val history = listOf(q("問一"), a("答一"), q(long), a(long), q(long), a(long))
        val kept = AskHistory.window(history, 6)
        // One long exchange is 1,600 characters, so the newest fills the window by itself.
        assertEquals(2, kept.size)
        assertEquals(AskHistory.MESSAGE_CHARS - 1, kept[0].text.length)
        assertTrue(kept.none { Character.isHighSurrogate(it.text.last()) })
        assertTrue(kept.sumOf { it.text.length } <= AskHistory.ALL_CHARS)
        // A short exchange before a long one still fits beside it.
        val mixed = AskHistory.window(listOf(q("問一"), a("答一"), q(long), a(long)), 6)
        assertEquals(4, mixed.size)
        assertEquals("問一", mixed.first().text)
    }

    @Test
    fun nothingToSayIsNothingSent() {
        assertEquals(emptyList<Turn>(), AskHistory.window(emptyList(), 6))
        assertEquals(emptyList<Turn>(), AskHistory.window(listOf(q("只有這一問")), 6))
        assertEquals(emptyList<Turn>(), AskHistory.window(listOf(q("問"), a("答")), 0))
        // An answer that was only marks says nothing once they are out.
        assertEquals(emptyList<Turn>(), AskHistory.window(listOf(q("問"), a("[1]")), 6))
    }
}
