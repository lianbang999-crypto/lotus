package org.foyue.lotus.qa

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.data.PracticeId
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.LotusApp
import org.foyue.lotus.core.today
import org.foyue.lotus.data.Record
import org.foyue.lotus.feature.journal.QuickAddSheet
import org.foyue.lotus.feature.nianfo.NianfoScreen
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Bounded stress against the real UI and Room; owns and removes only its own records. */
@RunWith(AndroidJUnit4::class)
class CodexUiStress20261117Test {
    @get:Rule val rule = createComposeRule()
    private val c = ApplicationProvider.getApplicationContext<LotusApp>().container
    private val marker = "QA_STRESS_" + UUID.randomUUID().toString().take(8)
    // The marker is the name on the screen; the counts hang on the 功課's own id.
    private val markerId = PracticeId.of(marker)
    private val made = mutableListOf<Record>()
    private var priorPhrase: String? = null
    private var priorSound: Boolean? = null
    private var priorHaptics: Boolean? = null
    private var priorStep: Int? = null
    private var priorByWord: Boolean? = null

    @After fun clean() = runBlocking {
        // Callbacks and pending Room writes have time to settle even when an assertion failed.
        c.counter.end()
        made.toList().forEach { c.agenda.delete(it) }
        c.database.records().ofType("diary").first().filter { it.body.startsWith(marker) }.forEach { c.agenda.delete(it) }
        c.agenda.occurrences(c.time.today(), c.time.today()).first()
            .filter { it.item.title == marker }.forEach { c.agenda.delete(it.item) }
        if (priorPhrase != null) {
            c.counter.correct(markerId, c.time.today(), 0)
            c.counter.end()
            c.settings.removePractice(markerId)
            c.settings.setPractice(priorPhrase!!)
            c.settings.setCounterSound(priorSound!!)
            c.settings.setHaptics(priorHaptics!!)
            c.settings.setStep(priorStep!!)
            if (priorByWord!!) c.settings.setByWord()
        }
    }

    private fun sheet() = rule.setContent {
        LotusTheme(dark = false) {
            CompositionLocalProvider(LocalAppContainer provides c) {
                QuickAddSheet(onOpen = {}, onDismiss = {}, onSaved = { made += it.record })
            }
        }
    }

    private fun capture(name: String) {
        val file = File(ApplicationProvider.getApplicationContext<LotusApp>().cacheDir, name)
        file.outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun eightRapidSaveTapsMustCreateOnlyOneRecord() {
        sheet()
        rule.onNodeWithContentDescription("記下什麼…").performTextInput(marker)
        rule.onNodeWithContentDescription("保存").performTouchInput {
            repeat(8) { down(center); advanceEventTime(1); up(); advanceEventTime(1) }
        }
        rule.waitUntil(10_000) { made.isNotEmpty() }
        Thread.sleep(800)
        rule.waitForIdle()
        val saved = runBlocking { c.agenda.occurrences(c.time.today(), c.time.today()).first().filter { it.item.title == marker } }
        println("STRESS rapid-save records=${saved.size} callbacks=${made.size}")
        assertEquals("A rapid burst on Save must not duplicate the user's line", 1, saved.size)
    }

    @Test fun unicodeAtTheTextLimitMustNotBecomeAReplacementCharacter() {
        sheet()
        val prefix = marker + "念".repeat(19_999 - marker.length)
        rule.onNodeWithContentDescription("記下什麼…").performTextInput(prefix + "🌸")
        rule.onNodeWithText("太長了，只收得下前 20,000 字，後面的沒有進來。").assertExists()
        rule.onNodeWithContentDescription("保存").performClick()
        rule.waitUntil(10_000) { made.isNotEmpty() }
        val body = runBlocking { c.database.records().get(made.single().id)!!.body }
        println("STRESS unicode stored-length=${body.length} tail-code-units=${body.takeLast(3).map { it.code }}")
        // Cutting at a UTF-16 limit may omit the whole emoji, but must never keep half of it.
        assertTrue("A truncated emoji must be omitted whole or retained whole, not replaced/corrupted", body == prefix || body == prefix + "🌸")
    }

    @Test fun twelveThousandMixedCharactersMustRoundTripExactly() {
        sheet()
        val words = marker + ("中文🌸e\u0301𠀀\nhttps://example.invalid/".repeat(350)) + "END_" + marker
        require(words.length < 20_000)
        rule.onNodeWithContentDescription("記下什麼…").performTextInput(words)
        rule.onNodeWithContentDescription("保存").performClick()
        rule.waitUntil(10_000) { made.isNotEmpty() }
        val body = runBlocking { c.database.records().get(made.single().id)!!.body }
        println("STRESS mixed-text input=${words.length} stored=${body.length}")
        assertEquals(words, body)
    }

    @Test fun oneHundredTwentyRapidTouchesMustAllReachRoom() {
        runBlocking {
            val before = c.settings.counter.first()
            priorPhrase = before.practice; priorSound = before.sound; priorHaptics = before.haptics
            priorStep = before.step; priorByWord = before.byWord
            c.settings.addPractice(marker)
            c.settings.setCounterSound(false)
            c.settings.setHaptics(false)
            // One 聲 a tap, so 120 taps are 120: with 一字一下 left on they are 120 words of the name, and with a
            // step of ten, 1,200 聲. Both are counted rightly by the page and neither is what is asked here.
            c.settings.setStep(1)
        }
        assertEquals(1, runBlocking { c.settings.counter.first().tapCounts })
        assertEquals(1, runBlocking { c.settings.counter.first().tapsPerCount })
        rule.setContent {
            LotusTheme(dark = false) {
                CompositionLocalProvider(LocalAppContainer provides c) { NianfoScreen(onBack = {}, onOpenArticle = {}) }
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithText(marker).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasContentDescription("輕點計數", substring = true)).performTouchInput {
            repeat(120) { down(center); advanceEventTime(10); up(); advanceEventTime(10) }
        }
        rule.waitUntil(15_000) { runBlocking { (c.counter.todayByPractice.first()[markerId] ?: 0) == 120 } }
        capture("stress-counter-120.png")
        val saved = runBlocking { c.counter.end(); c.counter.todayByPractice.first()[markerId] }
        println("STRESS rapid-counter saved=$saved")
        assertEquals(120, saved)
    }
}
