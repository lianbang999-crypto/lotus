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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Changing a repeating item from a later day: it says how far the change reaches, and only that far changes. */
@RunWith(AndroidJUnit4::class)
class ItemEditorScopeTest {
    @get:Rule
    val rule = createComposeRule()

    private val c = ApplicationProvider.getApplicationContext<LotusApp>().container
    private val first = LocalDate.of(2031, 3, 1)
    private val opened = first.plusDays(5)
    private lateinit var daily: Record
    private var done = false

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

    private fun openAndChange() {
        rule.setContent {
            LotusTheme(dark = false) {
                CompositionLocalProvider(LocalAppContainer provides c) {
                    ItemEditorScreen(daily.id, opened.toString(), onDone = { done = true })
                }
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("QA早課")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("標題").performTextInput("改")
        rule.onNodeWithText("保存").performClick()
    }

    @Test
    fun fromThatDayOnLeavesEarlierDaysAlone() {
        openAndChange()
        rule.onNodeWithText("只改3月6日及以後").performClick()
        rule.waitUntil(10_000) { done }
        assertEquals("QA早課", titleOn(opened.minusDays(1)))
        assertEquals(true, "改" in titleOn(opened))
        assertEquals(true, "改" in titleOn(opened.plusDays(1)))
    }

    @Test
    fun allOfItChangesEveryDay() {
        openAndChange()
        rule.onNodeWithText("全部都改").performClick()
        rule.waitUntil(10_000) { done }
        assertEquals(true, "改" in titleOn(first))
        assertEquals(true, "改" in titleOn(opened))
    }
}
