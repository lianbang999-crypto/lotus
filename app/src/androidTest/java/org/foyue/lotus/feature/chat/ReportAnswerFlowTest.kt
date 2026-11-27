package org.foyue.lotus.feature.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * 回報 on an answer (docs/PLAY.md): from its long-press menu, a dialog that says what goes before anything is sent,
 * a line of the user's own, and a word once the service has it, or that it did not go and may be sent again.
 */
class ReportAnswerFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val sent = mutableListOf<String>()

    private fun show(answer: suspend (String) -> Boolean) {
        rule.setContent {
            LotusTheme {
                Box(Modifier.fillMaxSize().padding(24.dp)) {
                    MessageActions(
                        enabled = true,
                        plain = { "這是一個回答" },
                        shared = { "這是一個回答" },
                        onReply = {},
                        onReport = { note -> sent += note; answer(note) },
                    ) { Text("這是一個回答") }
                }
            }
        }
    }

    private fun openReport() {
        rule.onNodeWithText("這是一個回答").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithText("回報").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("回報這個回答").assertExists()
        // What goes is said before anything is sent.
        rule.onNodeWithText("會送出這個回答的文字", substring = true).assertExists()
    }

    @Test
    fun aReportGoesWithTheUsersLineAndSaysItWent() {
        show { true }
        openReport()
        rule.onNodeWithText("哪裡不對（可以不寫）").performTextInput("引文出處不對")
        rule.onNodeWithText("送出").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("已經送出，我們會看。").assertExists()
        assertEquals(listOf("引文出處不對"), sent)
        rule.onNodeWithText("關閉").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("回報這個回答").assertDoesNotExist()
    }

    @Test
    fun aReportThatDidNotGoSaysSoAndCanBeSentAgain() {
        val second = CompletableDeferred<Boolean>()
        var tries = 0
        show { if (++tries == 1) false else second.await() }
        openReport()
        rule.onNodeWithText("送出").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("沒能送出，請稍後再試。").assertExists()
        rule.onNodeWithText("送出").performClick()
        runBlocking { second.complete(true) }
        rule.waitForIdle()
        rule.onNodeWithText("已經送出，我們會看。").assertExists()
        assertEquals(listOf("", ""), sent)
    }
}
