package org.foyue.lotus.qa

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.LotusApp
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.core.today
import org.foyue.lotus.feature.chat.ChatScreen
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Real on-phone parsing, confirmation UI and Room, without sending requests to a model. */
@RunWith(AndroidJUnit4::class)
class CodexCardLogic20261117Test {
    @get:Rule val rule = createComposeRule()
    private val c = ApplicationProvider.getApplicationContext<LotusApp>().container
    private val marker = "QA_INTERACTION_" + UUID.randomUUID().toString().take(6)
    private var thread = ""
    private val day get() = c.time.today().plusDays(1)

    @Before fun start() {
        thread = runBlocking { c.chat.newThread(Agent.Lotus, marker) }
        rule.setContent { LotusTheme(dark = false) { CompositionLocalProvider(LocalAppContainer provides c) {
            ChatScreen(threadId = thread, agent = Agent.Lotus, quote = null, onBack = {}, onOpenSource = { _, _ -> }, onSettings = {})
        } } }
    }

    @After fun clean() = runBlocking {
        val limit = System.currentTimeMillis() + 10_000
        while (c.assistant.isRunning(thread) && System.currentTimeMillis() < limit) kotlinx.coroutines.delay(50)
        check(!c.assistant.isRunning(thread)) { "Do not remove the test thread while its reply is still settling" }
        c.agenda.occurrences(day, day).first().filter { marker in it.item.title }.forEach { c.agenda.delete(it.item) }
        c.database.chat().deleteThread(thread)
    }

    private fun records() = runBlocking { c.agenda.occurrences(day, day).first().filter { marker in it.item.title } }
    private fun send(suffix: String) {
        rule.waitUntil(10_000) { !c.assistant.isRunning(thread) }
        rule.onNode(hasSetTextAction()).performTextInput("明天早上六點提醒我" + marker + suffix)
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("送出").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("送出").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("確認").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun confirmingEightTimesCreatesOneRecordAndNothingBeforehand() {
        send("A")
        assertTrue(records().isEmpty())
        rule.onNodeWithText("確認").performTouchInput { repeat(8) { down(center); advanceEventTime(1); up(); advanceEventTime(1) } }
        rule.waitUntil(10_000) { records().isNotEmpty() }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("已記下").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, records().size)
        assertEquals(360, records().single().item.time)
        println("LOGIC confirmation repeated=8 stored=${records().size}")
    }

    @Test fun decliningAndThenSendingAnotherRequestCannotApplyTheDeclinedOne() {
        send("A")
        rule.onNodeWithText("不要").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("已取消，沒有改動").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(records().isEmpty())
        send("B")
        rule.onNodeWithText("確認").performClick()
        rule.waitUntil(10_000) { records().isNotEmpty() }
        assertEquals(1, records().size)
        assertTrue(records().single().item.title.endsWith("B"))
    }
}
