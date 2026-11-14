package org.foyue.lotus.feature.journal

import android.Manifest
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.LotusApp
import org.foyue.lotus.core.today
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The sheet's arrow, 更多 and closing are passed as references to its own local functions (`::save`, `::more`,
 * `::close`). Each must act on what the sheet holds when it is tapped, not on what it held when the button was
 * first drawn: here the words are changed after the buttons are on screen, and what each hands on is checked.
 */
@RunWith(AndroidJUnit4::class)
class QuickAddFreshTest {
    @get:Rule
    val rule = createComposeRule()

    private val c = ApplicationProvider.getApplicationContext<LotusApp>().container
    private var opened: Route? = null
    private var saved: QuickSaved? = null
    private var draft: String? = null
    private var dismissed = false

    @Before
    fun allowNotifications() {
        val i = InstrumentationRegistry.getInstrumentation()
        i.uiAutomation.grantRuntimePermission(i.targetContext.packageName, Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun cleanUp() {
        saved?.let { runBlocking { c.agenda.delete(it.record) } }
    }

    private fun show() = rule.setContent {
        LotusTheme(dark = false) {
            CompositionLocalProvider(LocalAppContainer provides c) {
                QuickAddSheet(
                    onOpen = { opened = it },
                    onDismiss = { dismissed = true },
                    onDraft = { draft = it },
                    onSaved = { saved = it },
                )
            }
        }
    }

    private val box get() = rule.onNodeWithContentDescription("記下什麼…")

    @Test
    fun moreCarriesTheWordsAsTheyStandWhenTapped() {
        show()
        box.performTextInput("明天下午三點看牙QAfresh")
        // The chips, 更多 among them, are drawn for the first words.
        rule.onNodeWithText("15:00", substring = true).performClick()
        rule.onNodeWithContentDescription("更多").performScrollTo()
        // Then the words change under them: another day, another hour, another title.
        box.performTextReplacement("後天上午十點拜佛QAfresh")
        rule.waitForIdle()
        rule.onNodeWithContentDescription("更多").performScrollTo().performClick()
        rule.waitForIdle()
        val item = opened as Route.JournalItem
        val preset = item.preset!!
        val day = c.time.today().plusDays(2).toString()
        assertEquals(day, item.date)
        assertEquals(day, preset.date)
        assertEquals(10 * 60, preset.time)
        assertEquals("拜佛QAfresh", preset.title)
    }

    @Test
    fun theArrowSavesTheWordsAsTheyStandWhenTapped() {
        show()
        box.performTextInput("明天下午三點看牙QAarrow")
        // The arrow is on screen for the first words.
        rule.onNodeWithContentDescription("保存").fetchSemanticsNode()
        box.performTextReplacement("後天上午十點拜佛QAarrow")
        rule.waitForIdle()
        rule.onNodeWithContentDescription("保存").performClick()
        rule.waitUntil(10_000) { saved != null }
        val r = saved!!.record
        assertEquals(c.time.today().plusDays(2).toString(), r.date)
        assertEquals(10 * 60, r.time)
        assertEquals("拜佛QAarrow", r.title)
    }

    @Test
    fun closingKeepsTheWordsAsTheyStand() {
        show()
        box.performTextInput("第一句QAclose")
        box.performTextReplacement("第二句QAclose")
        rule.waitForIdle()
        // Back, maybe twice: the first may only put the keyboard away (which the sheet also takes as closing).
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        rule.waitForIdle()
        if (!dismissed) InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        rule.waitUntil(10_000) { dismissed }
        assertEquals("第二句QAclose", draft)
    }
}
