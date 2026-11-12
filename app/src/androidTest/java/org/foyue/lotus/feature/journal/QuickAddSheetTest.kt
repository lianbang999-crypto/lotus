package org.foyue.lotus.feature.journal

import android.Manifest
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.LotusApp
import org.foyue.lotus.core.today
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** The sheet on screen, storing into the real database; what it stored is taken away again. */
@RunWith(AndroidJUnit4::class)
class QuickAddSheetTest {
    @get:Rule
    val rule = createComposeRule()

    private val c = ApplicationProvider.getApplicationContext<LotusApp>().container
    private val made = mutableListOf<Record>()
    private var savedOn: LocalDate? = null

    @Before
    fun allowNotifications() {
        val i = InstrumentationRegistry.getInstrumentation()
        i.uiAutomation.grantRuntimePermission(i.targetContext.packageName, Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun cleanUp() = runBlocking { made.forEach { c.agenda.delete(it) } }

    private fun show(day: LocalDate? = null) = rule.setContent {
        LotusTheme(dark = false) {
            CompositionLocalProvider(LocalAppContainer provides c) {
                QuickAddSheet(onOpen = {}, onDismiss = {}, initialDate = day, onSaved = { savedOn = LocalDate.parse(it.record.date) })
            }
        }
    }

    private fun write(text: String) = rule.onNodeWithContentDescription("記下什麼…").performTextInput(text)

    private fun saveAndWait(): LocalDate {
        rule.onNodeWithContentDescription("保存").performClick()
        rule.waitUntil(10_000) { savedOn != null }
        return savedOn!!
    }

    private fun diaryOn(day: LocalDate, ending: String): Record = runBlocking {
        c.agenda.diaries(day).first().first { it.body.endsWith(ending) }.also { made += it }
    }

    @Test
    fun aReminderAskedForIsKeptAndShown() {
        show()
        write("明天早上六點提醒我做早課QAone")
        rule.onNodeWithText("準時", substring = true).assertIsDisplayed()
        val day = saveAndWait()
        assertEquals(c.time.today().plusDays(1), day)
        val item = runBlocking { c.agenda.occurrences(day, day).first().first { it.item.title == "做早課QAone" }.item }.also { made += it }
        assertEquals(RecordType.Event, item.kind)
        assertEquals(6 * 60, item.time)
        assertEquals(0, item.remindBefore)
    }

    @Test
    fun aReminderWithNoHourAsksForOne() {
        show()
        write("提醒我買香QAtwo")
        rule.onNodeWithText("選個時間才能提醒", substring = true).assertIsDisplayed()
    }

    @Test
    fun oneLineSaysWhatWillHappenAndOpensIntoChips() {
        show()
        write("明天下午三點看牙QAfive")
        rule.onNodeWithText("15:00", substring = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("更多").assertDoesNotExist()
        rule.onNodeWithText("15:00", substring = true).performClick()
        // The chips scroll sideways; 更多 is the last of them.
        rule.onNodeWithContentDescription("更多").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aDiaryStaysOnTheDayItWasOpenedFrom() {
        val day = c.time.today().minusDays(3)
        show(day)
        val words = "今天念佛的時候心比較靜，想起師父說的話，覺得要更珍惜每一天的時間，好好用功，不再浪費。QAthree"
        write(words)
        assertEquals(day, saveAndWait())
        assertEquals(words, diaryOn(day, "QAthree").body)
    }

    @Test
    fun aLongDiaryKeepsItsLastWord() {
        show()
        val words = "念佛的時候。".repeat(500) + "QAfour"
        write(words)
        val day = saveAndWait()
        assertTrue(day == c.time.today())
        assertEquals(words, diaryOn(day, "QAfour").body)
    }

    @Test
    fun whatCannotBeHeldIsSaidToBeLeftOut() {
        show()
        write("念".repeat(20_100))
        rule.onNodeWithText("太長了，只收得下前 20,000 字，後面的沒有進來。").assertIsDisplayed()
    }
}
