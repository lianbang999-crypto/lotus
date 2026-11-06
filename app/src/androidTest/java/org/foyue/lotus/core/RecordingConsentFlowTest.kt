package org.foyue.lotus.core

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.LotusApp
import org.foyue.lotus.MainActivity
import org.foyue.lotus.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The real app: before a recording may leave the phone, the question is on the screen, whichever screen is. */
@RunWith(AndroidJUnit4::class)
class RecordingConsentFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val container get() = (rule.activity.application as LotusApp).container
    private var kept = false

    @Before
    fun clear() {
        runBlocking {
            kept = container.settings.recordingAgreed.first()
            container.settings.setRecordingAgreed(false)
        }
    }

    @After
    fun put() {
        runBlocking { container.settings.setRecordingAgreed(kept) }
    }

    private fun word(id: Int) = rule.activity.getString(id)

    private fun ask() = CoroutineScope(Dispatchers.Default).async { container.recordingConsent.allowed() }

    private fun waitForQuestion() = rule.waitUntil(5_000) {
        rule.onAllNodesWithText(word(R.string.voice_consent_title)).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun aNoIsNotKeptAndAYesIs(): Unit = runBlocking {
        val first = ask()
        waitForQuestion()
        rule.onNodeWithText(word(R.string.voice_consent_text)).assertExists()
        rule.onNodeWithText(word(R.string.voice_consent_no)).performClick()
        assertEquals(false, first.await())
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText(word(R.string.voice_consent_title)).fetchSemanticsNodes().size)
        assertEquals(false, container.settings.recordingAgreed.first())

        val second = ask()
        waitForQuestion()
        rule.onNodeWithText(word(R.string.voice_consent_yes)).performClick()
        assertEquals(true, second.await())
        assertEquals(true, container.settings.recordingAgreed.first())
    }
}
