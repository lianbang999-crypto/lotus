package org.foyue.lotus.assistant

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.assistant.AssistantEngine.Companion.calls
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.data.ChatDao
import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.ChatThread
import org.foyue.lotus.data.MessageStatus
import org.foyue.lotus.data.Record
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** The agent loop with a scripted model and fake tools: what runs at once, what waits for the user. */
@OptIn(ExperimentalCoroutinesApi::class)
class AssistantEngineTest {
    private val dao = FakeChatDao()
    private val tools = FakeTools()
    private val time = TimeSource { ZonedDateTime.of(2026, 10, 25, 9, 0, 0, 0, ZoneId.of("Asia/Shanghai")) }
    private val thread = "t"

    private fun TestScope.engine(
        vararg turns: LlmMessage.Assistant,
        fail: AskFailure? = null,
        small: ChatModel? = null,
        cut: Set<Int> = emptySet(),
        answeredHere: (suspend (String) -> String?)? = null,
    ): Pair<AssistantEngine, ScriptedModel> {
        val model = ScriptedModel(turns.toList(), fail, cut)
        return AssistantEngine(dao, model, tools, { _ -> PromptBrief() }, backgroundScope, time, small = small, answeredHere = answeredHere) to model
    }

    private fun read(id: String) = ToolCall(id, "read", "{}")
    private fun write(id: String, args: String = """{"title":"早課"}""") = ToolCall(id, "write", args)

    private fun outcomes() = dao.rows.filter { it.toolCallId != null }.associate { it.toolCallId to Outcome.statusOf(it.text) }

    @Test
    fun readingToolsRunAtOnceAndTheModelSeesTheirResult() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(LlmMessage.Assistant("", listOf(read("r1"))), LlmMessage.Assistant("你這週有兩項安排"))
        e.send(thread, "這週有什麼安排？")
        advanceUntilIdle()

        assertEquals(listOf("r1"), tools.executed)
        assertEquals(2, model.seen.size)
        assertTrue(model.seen[1].any { it is LlmMessage.Tool && it.callId == "r1" && it.result == "R" })
        assertEquals("你這週有兩項安排", dao.rows.last().text)
    }

    @Test
    fun aQuestionThePhoneCanAnswerNeverReachesTheModel() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(LlmMessage.Assistant("這一則不該被用到"), answeredHere = ANSWERED_HERE)
        e.send(thread, "今天有什麼安排？")
        advanceUntilIdle()

        assertEquals(0, model.seen.size)
        assertEquals("今天有 1 件：09:00 早課。", dao.rows.last().text)
        assertTrue(tools.executed.isEmpty())
    }

    @Test
    fun aQuestionThePhoneCannotAnswerGoesOnToTheModel() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(LlmMessage.Assistant("念佛要緊的是信願"), answeredHere = ANSWERED_HERE)
        e.send(thread, "念佛時妄念多怎麼辦")
        advanceUntilIdle()

        assertEquals(1, model.seen.size)
        assertEquals("念佛要緊的是信願", dao.rows.last().text)
    }

    @Test
    fun aChangeWaitsForTheUserThenGoesOn() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(LlmMessage.Assistant("我幫你記下", listOf(write("w1"))), LlmMessage.Assistant("記好了"))
        e.send(thread, "明天早課提醒我")
        advanceUntilIdle()

        // Proposed and shown, but nothing written and the model not asked again.
        assertTrue(tools.executed.isEmpty())
        assertEquals(1, model.seen.size)
        assertEquals("早課", dao.rows.flatMap { it.calls() }.single().preview!!.title)
        assertTrue("w1" !in outcomes())

        e.respond(thread, "w1", accept = true)
        advanceUntilIdle()
        assertEquals(listOf("w1"), tools.executed)
        assertEquals(Outcome.DONE, outcomes()["w1"])
        // The model is told in words that the card is confirmed, so it does not ask for the tap again.
        assertTrue(dao.rows.single { it.toolCallId == "w1" }.text.contains(Outcome.CONFIRMED))
        assertEquals(2, model.seen.size)
        assertEquals("記好了", dao.rows.last().text)
    }

    @Test
    fun aSearchRunsAtOnceUntilTheQuestionReadTheJournal() = runTest(UnconfinedTestDispatcher()) {
        val search = { id: String -> ToolCall(id, "search", """{"query":"法會"}""") }
        val (e, model) = engine(
            LlmMessage.Assistant("", listOf(search("s1"))),
            LlmMessage.Assistant("找到了"),
            LlmMessage.Assistant("", listOf(read("r1"))),
            LlmMessage.Assistant("", listOf(search("s2"))),
            LlmMessage.Assistant("那天有法會"),
        )
        e.send(thread, "這週末有法會嗎？")
        advanceUntilIdle()
        // Nothing private read yet: it simply runs, no card.
        assertEquals(listOf("s1"), tools.executed)
        assertEquals(null, dao.rows.flatMap { it.calls() }.single { it.call.id == "s1" }.preview)

        e.send(thread, "我那天有空嗎？有的話也查查附近的法會")
        advanceUntilIdle()
        // The journal was read in this question: the search waits, its words on a card.
        assertEquals(listOf("s1", "r1"), tools.executed)
        assertEquals(Preview.Action.Send, dao.rows.flatMap { it.calls() }.single { it.call.id == "s2" }.preview!!.action)
        assertEquals(4, model.seen.size)

        e.respond(thread, "s2", accept = true)
        advanceUntilIdle()
        assertEquals(listOf("s1", "r1", "s2"), tools.executed)
        assertEquals("那天有法會", dao.rows.last().text)
    }

    @Test
    fun aHeldSearchLeftUnansweredIsDeclinedNotSent() = runTest(UnconfinedTestDispatcher()) {
        val (e, _) = engine(
            LlmMessage.Assistant("", listOf(read("r1"))),
            LlmMessage.Assistant("", listOf(ToolCall("s1", "search", "{}"))),
            LlmMessage.Assistant("好"),
        )
        e.send(thread, "查一下")
        advanceUntilIdle()
        e.send(thread, "算了")
        advanceUntilIdle()
        assertEquals(listOf("r1"), tools.executed)
        assertEquals(Outcome.DECLINED, outcomes()["s1"])
    }

    @Test
    fun aPlainSentenceIsCardedOnThePhoneWithNoModel() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(LlmMessage.Assistant("下一題"))
        e.send(thread, "後天七點早課")
        advanceUntilIdle()
        assertEquals(0, model.seen.size)
        assertTrue(dao.rows.flatMap { it.calls() }.single().onPhone)

        e.respond(thread, "p1", accept = true)
        advanceUntilIdle()
        assertEquals(listOf("p1"), tools.executed)
        // Finished on the phone too: a few words, and still no model.
        assertEquals(0, model.seen.size)
        assertEquals("記好了。", dao.rows.last().text)

        // The next question goes to the model, which sees the card and its outcome.
        e.send(thread, "謝謝")
        advanceUntilIdle()
        assertEquals(1, model.seen.size)
        assertTrue(model.seen[0].any { it is LlmMessage.Tool && it.callId == "p1" })
    }

    @Test
    fun smallTalkRefusedForWantOfCreditsIsSaidOnceAndNotAskedAgain() = runTest(UnconfinedTestDispatcher()) {
        // Every word costs credits now, small talk its own small price: with them gone the question
        // that would follow is refused in the same breath, so 蓮寶 is not asked a second time.
        val small = ScriptedModel(emptyList(), AskFailure(AskFailure.Kind.RateLimited, "今天的積分用完了", code = "daily_quota"))
        val (e, model) = engine(LlmMessage.Assistant("好"), small = small)
        e.send(thread, "謝謝")
        advanceUntilIdle()
        val answer = dao.rows.last()
        assertEquals(MessageStatus.Failed, answer.status)
        assertEquals("RateLimited:daily_quota", answer.error)
        assertEquals(0, model.seen.size)
    }

    @Test
    fun thanksAreAnsweredByTheSmallModelAndAnythingMoreIsHandedOn() = runTest(UnconfinedTestDispatcher()) {
        val small = ScriptedModel(listOf(LlmMessage.Assistant("不客氣，阿彌陀佛。"), LlmMessage.Assistant("〔轉〕")), null)
        val (e, model) = engine(LlmMessage.Assistant("好，我來查"), small = small)
        e.send(thread, "謝謝")
        advanceUntilIdle()
        assertEquals("不客氣，阿彌陀佛。", dao.rows.last().text)
        assertEquals(0, model.seen.size)
        assertEquals(listOf(0), small.offered)

        // The small model hands it on: nothing of its own is shown, and 蓮寶 proper answers.
        e.send(thread, "謝謝")
        advanceUntilIdle()
        assertEquals(1, model.seen.size)
        assertEquals("好，我來查", dao.rows.last().text)
        assertTrue(dao.rows.none { "〔轉〕" in it.text })
    }

    @Test
    fun stoppingWhileTheSmallModelGreetsLeavesTheAnswerStopped() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(LlmMessage.Assistant("好"), small = HangingModel("不客"))
        e.send(thread, "謝謝")
        advanceUntilIdle()
        assertEquals(MessageStatus.Streaming, dao.rows.last().status)

        e.stop(thread)
        advanceUntilIdle()
        // Left streaming, the page would wait for words that never come and the thread would be stuck.
        assertEquals(MessageStatus.Stopped, dao.rows.last().status)
        assertFalse(e.isRunning(thread))
        assertEquals(0, model.seen.size)

        // And the next question is answered as usual.
        e.send(thread, "這週有什麼安排？")
        advanceUntilIdle()
        assertEquals("好", dao.rows.last().text)
    }

    @Test
    fun aMessageSentWhileItIsStillWorkingIsNotTaken() = runTest(UnconfinedTestDispatcher()) {
        val e = AssistantEngine(dao, HangingModel("我想"), tools, { _ -> PromptBrief() }, backgroundScope, time)
        assertTrue(e.send(thread, "問題一"))
        advanceUntilIdle()
        assertTrue(e.isRunning(thread))

        // Not taken, and it says so. The screen no longer sends this way while it works
        // ([wordsSentWhileItWorksStopItThereAndGoNext]); the guard stays for the race.
        assertFalse(e.send(thread, "問題二"))
        advanceUntilIdle()
        assertTrue(dao.rows.none { it.text == "問題二" })

        e.stop(thread)
        advanceUntilIdle()
        assertTrue(e.send(thread, "問題二"))
        advanceUntilIdle()
        assertTrue(dao.rows.any { it.fromUser && it.text == "問題二" })
    }

    @Test
    fun wordsSentWhileItWorksStopItThereAndGoNext() = runTest(UnconfinedTestDispatcher()) {
        val e = AssistantEngine(dao, HangingModel("印光大師說，念佛最要緊的是"), tools, { _ -> PromptBrief() }, backgroundScope, time)
        assertTrue(e.send(thread, "念佛要怎麼念"))
        advanceUntilIdle()
        assertTrue(e.isRunning(thread))

        e.interrupt(thread, "等一下，先幫我記個事")
        advanceUntilIdle()

        // The words are in the conversation, not handed back to the box.
        assertTrue(dao.rows.any { it.fromUser && it.text == "等一下，先幫我記個事" })
        // Half an answer stays where the user saw it, marked as stopped, and in that order.
        val half = dao.rows.single { !it.fromUser && it.text.startsWith("印光大師說") }
        assertEquals(MessageStatus.Stopped, half.status)
        assertTrue(dao.rows.indexOf(half) < dao.rows.indexOfFirst { it.text == "等一下，先幫我記個事" })
    }

    @Test
    fun aLookupInterruptedByTheNextQuestionIsAnsweredSoTheTalkStillHolds() = runTest(UnconfinedTestDispatcher()) {
        tools.holds = true
        val (e, _) = engine(LlmMessage.Assistant("我查一下", listOf(read("r1"))), LlmMessage.Assistant("好"))
        e.send(thread, "這週有什麼安排？")
        advanceUntilIdle()
        assertTrue(e.isRunning(thread))

        tools.holds = false
        e.interrupt(thread, "算了，說點別的")
        advanceUntilIdle()

        // Every call the model made has an answer, or the next round would be malformed.
        assertEquals(Outcome.ERROR, outcomes()["r1"])
        assertTrue(dao.rows.any { it.fromUser && it.text == "算了，說點別的" })
    }

    @Test
    fun aLookupTheUserStoppedDoesNotBlockAskingAgain() = runTest(UnconfinedTestDispatcher()) {
        tools.holds = true
        val (e, model) = engine(
            LlmMessage.Assistant("我查一下", listOf(read("r1"))),
            LlmMessage.Assistant("查到了"),
        )
        e.send(thread, "這週有什麼安排？")
        advanceUntilIdle()
        e.stop(thread)
        advanceUntilIdle()
        // The step is left open: the loop waits for every call to be answered.
        assertTrue("r1" !in outcomes())

        tools.holds = false
        e.resume(thread)
        advanceUntilIdle()
        assertEquals(Outcome.ERROR, outcomes()["r1"])
        assertEquals(2, model.seen.size)
        assertEquals("查到了", dao.rows.last().text)
    }

    @Test
    fun aDeclinedChangeIsNeverMade() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(LlmMessage.Assistant("", listOf(write("w1"))), LlmMessage.Assistant("好的，不記"))
        e.send(thread, "記一下")
        advanceUntilIdle()
        e.respond(thread, "w1", accept = false)
        advanceUntilIdle()

        assertTrue(tools.executed.isEmpty())
        assertEquals(Outcome.DECLINED, outcomes()["w1"])
        assertTrue(model.seen[1].any { it is LlmMessage.Tool && it.callId == "w1" && it.result.contains("declined") })
    }

    @Test
    fun acceptingAllMakesEachChangeInOrderThenGoesOnOnce() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(
            LlmMessage.Assistant("", listOf(write("w1"), write("w2", """{"title":"早課（第二天）"}"""))),
            LlmMessage.Assistant("兩項都記好了"),
        )
        e.send(thread, "早晚課都提醒我")
        advanceUntilIdle()
        assertTrue(tools.executed.isEmpty())

        e.acceptAll(thread)
        advanceUntilIdle()
        assertEquals(listOf("w1", "w2"), tools.executed)
        assertEquals(Outcome.DONE, outcomes()["w1"])
        assertEquals(Outcome.DONE, outcomes()["w2"])
        assertEquals(2, model.seen.size)
        assertEquals("兩項都記好了", dao.rows.last().text)

        // Nothing is left to accept a second time.
        e.acceptAll(thread)
        advanceUntilIdle()
        assertEquals(listOf("w1", "w2"), tools.executed)
    }

    @Test
    fun answeringTwiceDoesNotWriteTwice() = runTest(UnconfinedTestDispatcher()) {
        val (e, _) = engine(LlmMessage.Assistant("", listOf(write("w1"))), LlmMessage.Assistant("記好了"))
        e.send(thread, "記一下")
        advanceUntilIdle()
        e.respond(thread, "w1", accept = true)
        advanceUntilIdle()
        e.respond(thread, "w1", accept = true)
        advanceUntilIdle()
        assertEquals(listOf("w1"), tools.executed)
    }

    @Test
    fun savingAnAdjustedCardInTheEditorAnswersIt() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(LlmMessage.Assistant("", listOf(write("w1"))), LlmMessage.Assistant("好，改成四點了"))
        e.send(thread, "明天三點看醫生")
        advanceUntilIdle()
        // The user moved it to 16:00 in the editor and saved there.
        val saved = Record(id = "r9", type = "event", title = "看醫生", date = "2026-10-26", time = 16 * 60, remindBefore = 30, createdAt = 1, updatedAt = 1)
        e.resolveEdited(thread, "w1", saved, listOf("家人"))
        advanceUntilIdle()

        // The tool itself never ran: the editor already wrote the record.
        assertTrue(tools.executed.isEmpty())
        assertEquals(Outcome.DONE, outcomes()["w1"])
        assertTrue(model.seen[1].any { it is LlmMessage.Tool && it.result.contains("16:00") && it.result.contains("r9") })
        // The card now shows what was saved, while the model's record of its own call is unchanged.
        val card = dao.rows.flatMap { it.calls() }.single()
        assertEquals(16 * 60, card.preview!!.time)
        assertEquals(30, card.preview!!.remindBefore)
        assertEquals(listOf("家人"), card.preview!!.tags)
        assertEquals(write("w1"), card.call)
        assertEquals("好，改成四點了", dao.rows.last().text)
    }

    @Test
    fun aNewMessageDeclinesTheOpenCard() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(LlmMessage.Assistant("", listOf(write("w1"))), LlmMessage.Assistant("那說別的"))
        e.send(thread, "記一下")
        advanceUntilIdle()
        e.send(thread, "算了，問別的")
        advanceUntilIdle()

        assertTrue(tools.executed.isEmpty())
        assertEquals(Outcome.DECLINED, outcomes()["w1"])
        // The model's history stays valid: the call is answered before the new question.
        val roles = model.seen[1].drop(1).map { it::class.simpleName }
        assertEquals(listOf("User", "Assistant", "Tool", "User"), roles)
    }

    @Test
    fun argumentsThatCannotWorkGoBackToTheModel() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(
            LlmMessage.Assistant("", listOf(write("w1", """{"title":""}"""))),
            LlmMessage.Assistant("請問標題是什麼？"),
        )
        e.send(thread, "記一下")
        advanceUntilIdle()

        assertEquals(Outcome.ERROR, outcomes()["w1"])
        assertEquals(2, model.seen.size)
        assertTrue(model.seen[1].any { it is LlmMessage.Tool && it.result.contains("需要 title") })
        assertTrue(tools.executed.isEmpty())
    }

    @Test
    fun aMissingKeyIsShownOnTheAnswer() = runTest(UnconfinedTestDispatcher()) {
        val (e, _) = engine(fail = AskFailure(AskFailure.Kind.NeedsKey))
        e.send(thread, "你好")
        advanceUntilIdle()
        val answer = dao.rows.last()
        assertEquals(MessageStatus.Failed, answer.status)
        assertEquals("NeedsKey", answer.error)
    }

    @Test
    fun anAnswerWithNothingInItIsAFailure() = runTest(UnconfinedTestDispatcher()) {
        // A model that said nothing and asked for nothing: the question is not left in silence.
        val (e, model) = engine(LlmMessage.Assistant("   "))
        e.send(thread, "念佛要注意什麼")
        advanceUntilIdle()

        val answer = dao.rows.last()
        assertEquals(MessageStatus.Failed, answer.status)
        assertEquals("Protocol", answer.error)
        // One round only: nothing went back to the model.
        assertEquals(1, model.seen.size)
    }

    @Test
    fun offeredChoicesWaitForTheUsersTap() = runTest(UnconfinedTestDispatcher()) {
        val choose = ToolCall("c1", "choose", """{"options":["早上七點","不用提醒"]}""")
        val (e, model) = engine(LlmMessage.Assistant("要提醒你嗎？", listOf(choose)), LlmMessage.Assistant("好，早上七點提醒你"))
        e.send(thread, "明天早課")
        advanceUntilIdle()
        // Shown and answered for the model, but 蓮寶 does not go on by itself.
        assertEquals(1, model.seen.size)
        assertEquals(Outcome.DONE, outcomes()["c1"])

        // The tap is the user's next message, and the talk goes on from it.
        e.send(thread, "早上七點")
        advanceUntilIdle()
        assertEquals(2, model.seen.size)
        assertTrue(model.seen[1].any { it is LlmMessage.User && it.text == "早上七點" })
    }

    @Test
    fun unusableChoicesGoBackToTheModel() = runTest(UnconfinedTestDispatcher()) {
        val bad = ToolCall("c1", "choose", "{}")
        val (e, model) = engine(LlmMessage.Assistant("", listOf(bad)), LlmMessage.Assistant("你想幾點提醒？"))
        e.send(thread, "明天早課")
        advanceUntilIdle()
        assertEquals(2, model.seen.size)
        assertEquals(Outcome.ERROR, outcomes()["c1"])
    }

    private fun remember(id: String) = ToolCall(id, "remember", """{"text":"早上六點做早課"}""")

    @Test
    fun anUnaskedOfferComesOneAtATimeAndNotAgainAfterANo() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(
            // Two offers in one answer: only the first is shown.
            LlmMessage.Assistant("", listOf(remember("m1"), remember("m2"))),
            LlmMessage.Assistant("好的"),
            // After the no, another offer is held back.
            LlmMessage.Assistant("", listOf(remember("m3"))),
            LlmMessage.Assistant("明白"),
            // Until the user asks for it in their own words.
            LlmMessage.Assistant("", listOf(remember("m4"))),
        )
        e.send(thread, "我每天早上六點做早課")
        advanceUntilIdle()
        val shown = dao.rows.flatMap { it.calls() }
        assertTrue(shown.first { it.call.id == "m1" }.preview != null)
        assertEquals(Outcome.ERROR, outcomes()["m2"])

        e.respond(thread, "m1", accept = false)
        advanceUntilIdle()
        e.send(thread, "我晚上也念佛")
        advanceUntilIdle()
        assertEquals(Outcome.ERROR, outcomes()["m3"])
        assertTrue(model.seen[3].any { it is LlmMessage.Tool && it.callId == "m3" && it.result.contains("婉拒") })

        e.send(thread, "請記住我晚上念佛")
        advanceUntilIdle()
        assertTrue(dao.rows.flatMap { it.calls() }.first { it.call.id == "m4" }.preview != null)
        assertTrue("m4" !in outcomes())
        assertTrue(tools.executed.isEmpty())
    }

    private fun ask(id: String, source: String = "daan") = ToolCall(id, "ask", """{"source":"$source","question":"念佛"}""")

    @Test
    fun aQuestionAsksOneBookAndAFailureMayBeAskedAgain() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(
            // Both books in one answer: only the first is asked.
            LlmMessage.Assistant("", listOf(ask("a1"), ask("a2", "wenchao"))),
            // Nor in a later round of the same question.
            LlmMessage.Assistant("", listOf(ask("a3", "wenchao"))),
            LlmMessage.Assistant("依大安法師……"),
            // A new question asks again; one that failed does not count.
            LlmMessage.Assistant("", listOf(ask("a4", "fail"))),
            LlmMessage.Assistant("", listOf(ask("a5"))),
            LlmMessage.Assistant("依大安法師……"),
        )
        e.send(thread, "念佛怎麼攝心？")
        advanceUntilIdle()
        assertEquals(listOf("a1"), tools.executed)
        assertEquals(Outcome.ERROR, outcomes()["a2"])
        assertEquals(Outcome.ERROR, outcomes()["a3"])
        assertTrue(model.seen[2].any { it is LlmMessage.Tool && it.callId == "a3" && it.result.contains("請教過一位法師") })

        e.send(thread, "那要念多少？")
        advanceUntilIdle()
        assertEquals(listOf("a1", "a4", "a5"), tools.executed)
        assertEquals("依大安法師……", dao.rows.last().text)
    }

    @Test
    fun aRunawayLoopStops() = runTest(UnconfinedTestDispatcher()) {
        val turns = List(20) { LlmMessage.Assistant("", listOf(read("r$it"))) }
        val (e, model) = engine(*turns.toTypedArray())
        e.send(thread, "查")
        advanceUntilIdle()
        assertEquals(AssistantEngine.MAX_ROUNDS, model.seen.size)
        // The last round offers no tools and is told to answer with what it has.
        assertEquals(0, model.offered.last())
        assertTrue((model.seen.last().first() as LlmMessage.Brief).brief.closing)
        assertFalse((model.seen.first().first() as LlmMessage.Brief).brief.closing)
        assertEquals(AssistantEngine.MAX_ROUNDS - 1, tools.executed.size)
    }

    @Test
    fun roundsAfterACardCountTowardTheSameQuestion() = runTest(UnconfinedTestDispatcher()) {
        val turns = listOf(LlmMessage.Assistant("", listOf(write("w1")))) + List(20) { LlmMessage.Assistant("", listOf(read("r$it"))) }
        val (e, model) = engine(*turns.toTypedArray())
        e.send(thread, "明天早課提醒我")
        advanceUntilIdle()
        e.respond(thread, "w1", accept = true)
        advanceUntilIdle()
        assertEquals(AssistantEngine.MAX_ROUNDS, model.seen.size)
        // Every round names the same question.
        val asked = dao.rows.first { it.fromUser }.id
        assertTrue(model.turnIds.all { it == asked })
    }

    @Test
    fun aSecondTapWhileTheFirstRunsIsNotLost() = runTest(UnconfinedTestDispatcher()) {
        val (e, _) = engine(LlmMessage.Assistant("", listOf(write("w1"), write("w2"))), LlmMessage.Assistant("都記好了"))
        e.send(thread, "早課和晚課")
        advanceUntilIdle()
        e.respond(thread, "w1", accept = true)
        e.respond(thread, "w2", accept = true)
        advanceUntilIdle()
        assertEquals(Outcome.DONE, outcomes()["w1"])
        assertEquals(Outcome.DONE, outcomes()["w2"])
        assertEquals("都記好了", dao.rows.last().text)
    }

    @Test
    fun anAnswerCutAtTheCeilingSaysSoAndIsWrittenOnFromWhereItStopped() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(
            LlmMessage.Assistant("念佛的方法，第一是"),
            LlmMessage.Assistant("實相念佛，第二是觀想念佛。"),
            cut = setOf(0),
        )
        e.send(thread, "念佛有哪幾種方法？")
        advanceUntilIdle()

        val half = dao.rows.last()
        assertEquals(MessageStatus.Done, half.status)
        assertTrue(half.cut)

        e.carryOn(thread)
        advanceUntilIdle()
        // The rest is an answer of its own; the half answer is left as it stands.
        assertEquals("實相念佛，第二是觀想念佛。", dao.rows.last().text)
        assertFalse(dao.rows.last().cut)
        assertEquals("念佛的方法，第一是", dao.rows.first { !it.fromUser }.text)
        // Writing on offers no tools, says so in the brief, and shows the model its own half answer last.
        assertEquals(0, model.offered.last())
        assertTrue(model.seen.last().filterIsInstance<LlmMessage.Brief>().single().brief.resume)
        assertEquals("念佛的方法，第一是", (model.seen.last().last() as LlmMessage.Assistant).text)
    }

    @Test
    fun aWholeAnswerIsNotWrittenOn() = runTest(UnconfinedTestDispatcher()) {
        val (e, model) = engine(LlmMessage.Assistant("兩種"))
        e.send(thread, "念佛有哪幾種方法？")
        advanceUntilIdle()
        assertFalse(dao.rows.last().cut)

        e.carryOn(thread)
        advanceUntilIdle()
        assertEquals(1, model.seen.size)
        assertEquals("兩種", dao.rows.last().text)
    }

    @Test
    fun anAnswerCutWhileAskingForAToolIsNotMarked() = runTest(UnconfinedTestDispatcher()) {
        val (e, _) = engine(LlmMessage.Assistant("我幫你記下", listOf(write("w1"))), cut = setOf(0))
        e.send(thread, "明天早課提醒我")
        advanceUntilIdle()
        // The card is what the user answers; nothing says the words are unfinished.
        assertFalse(dao.rows.last { !it.fromUser && it.toolCallId == null }.cut)
    }

    @Test
    fun theModelSeesTheRecentQuestionsOldResultsShortenedAndWhatFellOutAsTheUsersOwnWords() {
        var at = 0L
        fun m(user: Boolean, text: String, call: String? = null) = ChatMessage("${at}", "t", user, text, createdAt = at++, toolCallId = call)
        val long = "很".repeat(2_000)
        val rows = (0 until 40).flatMap { i -> listOf(m(true, "問$i"), m(false, long, call = "c$i"), m(false, "答$i")) }
        val window = with(AssistantEngine) { rows.window() }
        val sent = window.sent
        assertTrue(sent.first().fromUser)
        assertTrue(sent.count { it.fromUser } <= AssistantEngine.WINDOW_TURNS)
        assertEquals("問39", sent.last { it.fromUser }.text)
        // The current question's result is whole; earlier ones are cut.
        assertEquals(long, sent.last { it.toolCallId != null }.text)
        assertTrue(sent.filter { it.toolCallId != null }.dropLast(1).all { it.text.length < 100 })
        // What fell out leaves the user's own words behind, oldest first, and none of 蓮寶's.
        assertTrue(window.earlier.size <= AssistantEngine.EARLIER_LINES)
        assertTrue(window.earlier.all { it.startsWith("問") })
        assertEquals(window.earlier, window.earlier.sortedBy { it.removePrefix("問").toInt() })
        val first = sent.first { it.fromUser }.text.removePrefix("問").toInt()
        assertEquals("問${first - 1}", window.earlier.last())
    }

    @Test
    fun aLongResultOfAnEarlierDayNoLongerPushesTodaysQuestionsOut() {
        var at = 0L
        fun m(user: Boolean, text: String, call: String? = null) = ChatMessage("${at}", "t", user, text, createdAt = at++, toolCallId = call)
        // Ten questions, each having read a whole passage: 30,000 characters, over the window's budget.
        val read = "文".repeat(3_000)
        val rows = (0 until 10).flatMap { i -> listOf(m(true, "問$i"), m(false, read, call = "c$i"), m(false, "答$i")) }
        val window = with(AssistantEngine) { rows.window() }
        // Shortened first, so all ten turns still fit and nothing of the talk is lost.
        assertEquals(10, window.sent.count { it.fromUser })
        assertEquals(emptyList<String>(), window.earlier)
    }

    @Test
    fun anEarlierPasteIsCutAndTheQuestionBeingAnsweredIsWhole() {
        var at = 0L
        fun m(user: Boolean, text: String) = ChatMessage("${at}", "t", user, text, createdAt = at++)
        val paste = "字".repeat(5_000)
        val rows = listOf(m(true, paste), m(false, paste), m(true, paste))
        val sent = with(AssistantEngine) { rows.window() }.sent
        assertEquals(paste, sent.last().text)
        assertTrue(sent.first().text.length < 1_400 && sent.first().text.endsWith("……"))
        assertTrue(sent[1].text.length < 1_400)
    }

    @Test
    fun eachEarlierDaysFirstQuestionCarriesItsDateAndTodaysDoesNot() {
        val zone = ZoneId.of("Asia/Shanghai")
        var n = 0
        fun on(day: String, hour: Int, user: Boolean, text: String) = ChatMessage(
            "m${n++}", "t", user, text,
            createdAt = java.time.LocalDate.parse(day).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli(),
        )
        val rows = listOf(
            on("2026-12-05", 9, true, "初一是哪天"),
            on("2026-12-05", 9, false, "是 12 月 9 日"),
            on("2026-12-05", 20, true, "幫我記下"),
            on("2026-12-05", 20, false, "記好了"),
            on("2026-12-07", 8, true, "今天呢"),
        )
        val llm = with(AssistantEngine) { rows.toLlm(zone = zone) }
        val said = llm.filterIsInstance<LlmMessage.User>().map { it.text }
        // One date for the day, on its first question only; today's words stand as they are.
        assertEquals(listOf("（2026-12-05）\n\n初一是哪天", "幫我記下", "今天呢"), said)
    }

    @Test
    fun anAnswerTheUserCutOffIsToldToBeOneWhenTheyHaveSaidSomethingSince() {
        var at = 0L
        fun m(user: Boolean, text: String, status: MessageStatus = MessageStatus.Done) =
            ChatMessage("s${at}", "t", user, text, createdAt = at++, status = status)
        val rows = listOf(
            m(true, "念佛要怎麼念"),
            m(false, "印光大師說，念佛最要緊的是", status = MessageStatus.Stopped),
            m(true, "等一下，先幫我記個事"),
        )
        val llm = with(AssistantEngine) { rows.toLlm() }
        val half = llm.filterIsInstance<LlmMessage.Assistant>().single().text
        assertTrue(half.startsWith("印光大師說"))
        assertTrue(half.endsWith(AssistantEngine.STOPPED))
    }

    @Test
    fun anAnswerTheUserCutOffAndLeftAloneIsNotToldSo() {
        var at = 0L
        fun m(user: Boolean, text: String, status: MessageStatus = MessageStatus.Done) =
            ChatMessage("r${at}", "t", user, text, createdAt = at++, status = status)
        // Nothing said since: the 重試 under it asks the question again, and there the model
        // should answer afresh rather than be told to drop what it was saying.
        val rows = listOf(m(true, "念佛要怎麼念"), m(false, "印光大師說", status = MessageStatus.Stopped))
        val half = with(AssistantEngine) { rows.toLlm() }.filterIsInstance<LlmMessage.Assistant>().single().text
        assertEquals("印光大師說", half)
        // An answer that simply finished is never marked, whatever came after it.
        val whole = listOf(m(true, "甲"), m(false, "乙"), m(true, "丙"))
        assertEquals("乙", with(AssistantEngine) { whole.toLlm() }.filterIsInstance<LlmMessage.Assistant>().single().text)
    }

    @Test
    fun anEarlierQuestionsFileGoesAsItsOpeningAndTheNewestWhole() {
        var at = 0L
        fun m(user: Boolean, text: String) = ChatMessage("f${at}", "t", user, text, createdAt = at++)
        val words = "字".repeat(2_000)
        val files = object : AttachmentSource {
            override fun of(id: String) = emptyList<Attachment>()
            override fun keep(id: String, staged: List<Attachment>) = Unit
            override fun attached(id: String, pictures: Boolean) = Attached(words, emptyList())
        }
        val rows = listOf(m(true, "這個檔案說什麼"), m(false, "說的是…"), m(true, "再說細一點"))
        val said = with(AssistantEngine) { rows.toLlm(files) }.filterIsInstance<LlmMessage.User>().map { it.text }
        assertTrue(said.first().length < 600)
        assertTrue(said.last().startsWith(words))
    }
}

/** Replays [turns] in order; records every conversation it was shown. */
/**
 * A question the phone answers whole by itself ([LocalAnswer]) never reaches the model: no request,
 * no credit, and it works offline. Everything else goes on as before.
 */
private val ANSWERED_HERE: suspend (String) -> String? = { text ->
    if (text == "今天有什麼安排？") "今天有 1 件：09:00 早課。" else null
}

private class ScriptedModel(
    private val turns: List<LlmMessage.Assistant>,
    private val fail: AskFailure?,
    /** Which turns come back cut at the model’s length ceiling. */
    private val cut: Set<Int> = emptySet(),
) : ChatModel {
    val seen = mutableListOf<List<LlmMessage>>()
    val offered = mutableListOf<Int>()
    val turnIds = mutableListOf<String?>()

    override fun chat(messages: List<LlmMessage>, tools: List<ToolSpec>, turn: String?): Flow<LlmEvent> = flow {
        fail?.let { throw it }
        val reply = turns[seen.size]
        seen += messages
        offered += tools.size
        turnIds += turn
        val turn = reply
        if (turn.text.isNotEmpty()) emit(LlmEvent.Text(turn.text))
        emit(LlmEvent.Done(turn, cut = seen.size - 1 in cut))
    }
}

/** Begins to answer and then waits, so a run can be stopped in the middle of it. */
private class HangingModel(private val said: String = "") : ChatModel {
    override fun chat(messages: List<LlmMessage>, tools: List<ToolSpec>, turn: String?): Flow<LlmEvent> = flow {
        if (said.isNotEmpty()) emit(LlmEvent.Text(said))
        awaitCancellation()
    }
}

/** "read" answers "R" at once; "write" needs a title and confirmation. */
private class FakeTools : AssistantTools {
    val executed = mutableListOf<String>()

    /** A reading tool that does not come back, so a run can be stopped while it works. */
    var holds = false

    override val specs = listOf(
        ToolSpec("read", "", buildJsonObject {}),
        ToolSpec("write", "", buildJsonObject {}),
    )

    override fun needsConfirmation(name: String) = name == "write" || name == "remember"

    override fun endsTurn(name: String) = name == "choose"

    override fun restrained(name: String) = name == "remember"

    override fun oncePerQuestion(name: String) = name == "ask"

    override fun asksFor(name: String, userText: String) = userText.contains("記住")

    override fun smallTalk(text: String) = text == "謝謝"

    override fun sendsOut(name: String) = name == "search"

    override fun readsPrivate(name: String) = name == "read"

    override fun onPhone(text: String) = if (text == "後天七點早課") write("p1", """{"title":"早課"}""") else null

    private fun write(id: String, args: String) = ToolCall(id, "write", args)

    override suspend fun propose(call: ToolCall): Preview {
        if (call.name == "search") return Preview(Preview.Action.Send, type = "search", title = "法會")
        if (call.name == "remember") return Preview(Preview.Action.Create, type = "memory", title = "早上六點做早課")
        if (!call.arguments.contains("早課")) throw ToolArgumentException("需要 title")
        return Preview(Preview.Action.Create, type = "todo", title = "早課", date = "2026-10-26")
    }

    override suspend fun execute(call: ToolCall): String {
        executed += call.id
        return when {
            call.name == "read" -> if (holds) awaitCancellation() else "R"
            call.name == "ask" && call.arguments.contains("fail") -> Outcome.error("Network")
            call.name == "ask" -> "A"
            call.name == "choose" && !call.arguments.contains("options") -> Outcome.error("options 需要 2–4 個")
            else -> Outcome.done("id" to "new")
        }
    }
}

internal class FakeChatDao : ChatDao {
    override suspend fun latestOf(agent: String): ChatThread? = null
    override fun lastWords(): kotlinx.coroutines.flow.Flow<List<org.foyue.lotus.data.ThreadLine>> = kotlinx.coroutines.flow.flowOf(emptyList())
    override suspend fun searchWords(a: String, b: String, c: String, limit: Int): List<ChatMessage> = emptyList()
    private val state = MutableStateFlow<List<ChatMessage>>(emptyList())
    val rows: List<ChatMessage> get() = state.value.sortedBy { it.createdAt }
    val threads = HashMap<String, ChatThread>()

    override suspend fun insertThread(thread: ChatThread) {
        threads[thread.id] = thread
    }
    override suspend fun touch(id: String, at: Long) = Unit
    override fun thread(id: String): Flow<ChatThread?> = MutableStateFlow(threads[id])
    override suspend fun threadNow(id: String): ChatThread? = threads[id]
    override suspend fun setMemoryUntil(id: String, at: Long) {
        threads[id]?.let { threads[id] = it.copy(memoryUntil = at) }
    }
    override fun threads(): Flow<List<ChatThread>> = MutableStateFlow(emptyList())
    override fun startedBetween(from: Long, to: Long): Flow<List<ChatThread>> = MutableStateFlow(emptyList())
    override suspend fun deleteThread(id: String) = Unit
    override suspend fun rename(id: String, title: String) = Unit
    override suspend fun deleteMessages(ids: List<String>, calls: List<String>) {
        state.value = state.value.filterNot { it.id in ids || it.toolCallId in calls }
    }
    override suspend fun deleteFrom(threadId: String, from: Long) {
        state.value = state.value.filterNot { it.threadId == threadId && it.createdAt >= from }
    }
    override fun cardMessagesSince(since: Long): kotlinx.coroutines.flow.Flow<List<ChatMessage>> =
        state.map { list -> list.filter { it.toolCalls != null || (it.toolCallId != null && it.createdAt >= since) } }
    override fun callMessages(): kotlinx.coroutines.flow.Flow<List<ChatMessage>> = state.map { list -> list.filter { it.toolCalls != null } }
    override fun answeredCalls(): kotlinx.coroutines.flow.Flow<List<String>> = state.map { list -> list.mapNotNull { it.toolCallId } }

    override suspend fun save(message: ChatMessage) {
        state.value = state.value.filterNot { it.id == message.id } + message
    }

    override fun messages(threadId: String): Flow<List<ChatMessage>> = state.map { l -> l.filter { it.threadId == threadId }.sortedBy { it.createdAt } }
    override suspend fun messagesNow(threadId: String) = rows.filter { it.threadId == threadId }
    override suspend fun settleInterrupted() = Unit
    override suspend fun userMessageIds(): List<String> = rows.filter { it.fromUser }.map { it.id }
}
