package org.foyue.lotus.feature.journal

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.LotusApp
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Changing a repeating item from a later day: with no question, it changes from that day on, earlier days stay as
 * they were, and the way back puts it all as it was. Opened on its first day, all of it changes.
 */
@RunWith(AndroidJUnit4::class)
class ItemEditorScopeTest {
    @get:Rule
    val rule = createComposeRule()

    private val c = ApplicationProvider.getApplicationContext<LotusApp>().container
    private val first = LocalDate.of(2031, 3, 1)
    private val opened = first.plusDays(5)
    private lateinit var daily: Record
    private var done = false
    private var back: (suspend () -> Unit)? = null
    private var said: String? = null

    @Before
    fun setUp() = runBlocking {
        daily = c.agenda.create(RecordType.Event, first).copy(title = "QA早課", repeat = Repeat.Daily)
        c.agenda.save(daily)
        Unit
    }

    @After
    fun cleanUp() = runBlocking {
        c.agenda.occurrences(first, first.plusDays(10)).first().map { it.item }.distinctBy { it.id }
            .filter { "QA早課" in it.title }.forEach { c.agenda.delete(it) }
    }

    private fun titleOn(day: LocalDate) = runBlocking { c.agenda.occurrences(day, day).first().single { "QA早課" in it.item.title }.item.title }

    private fun openAndChange(on: LocalDate) {
        rule.setContent {
            LotusTheme(dark = false) {
                CompositionLocalProvider(LocalAppContainer provides c) {
                    ItemEditorScreen(daily.id, on.toString(), onDone = { done = true }, onUndoable = { s, b -> said = s; back = b })
                }
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("QA早課")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("標題").performTextInput("改")
        rule.onNodeWithText("保存").performClick()
    }

    @Test
    fun fromALaterDayItChangesFromThereAndCanBeTakenBack() {
        openAndChange(opened)
        rule.waitUntil(10_000) { done }
        assertEquals("QA早課", titleOn(opened.minusDays(1)))
        assertTrue("改" in titleOn(opened))
        assertTrue("改" in titleOn(opened.plusDays(1)))
        assertTrue(said!!.contains("3月6日"))
        runBlocking { back!!() }
        assertEquals("QA早課", titleOn(opened))
        assertEquals("QA早課", titleOn(opened.plusDays(3)))
    }

    @Test
    fun onItsFirstDayAllOfItChanges() {
        openAndChange(first)
        rule.waitUntil(10_000) { done }
        assertTrue("改" in titleOn(first))
        assertTrue("改" in titleOn(opened))
        assertNull(back)
    }
}
