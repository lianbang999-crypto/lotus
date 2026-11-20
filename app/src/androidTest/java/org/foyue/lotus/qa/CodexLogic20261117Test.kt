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
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.core.today
import org.foyue.lotus.feature.journal.*
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CodexLogic20261117Test {
    @get:Rule val rule = createComposeRule()
    private val c = ApplicationProvider.getApplicationContext<LotusApp>().container
    private val marker = "QA_INTERACTION_" + UUID.randomUUID().toString().take(6)
    private val start = LocalDate.of(2031, 3, 1)
    private val opened = start.plusDays(5)
    private val made = mutableListOf<Record>()
    private var lastNotice = ""

    private fun capture(name: String) {
        runCatching {
            val bitmap = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            java.io.File(c.appContext.cacheDir, name).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    @After fun clean() = runBlocking {
        val rows = c.agenda.occurrences(start.minusDays(1), start.plusDays(20)).first().map { it.item }
        (rows.filter { marker in it.title } + made).distinctBy { it.id }.forEach { c.agenda.delete(it) }
        c.agenda.occurrences(c.time.today(), c.time.today().plusDays(7)).first()
            .filter { it.item.title in setOf("QA_LOGIC_ACCEPT", "QA_LOGIC_EDIT_CHANGED") }
            .forEach { c.agenda.delete(it.item) }
    }

    private fun seed(repeat: Repeat = Repeat.None): Record = runBlocking {
        c.agenda.create(RecordType.Todo, start).copy(title = marker, repeat = repeat).also { c.agenda.save(it); made += it }
    }

    private fun show(item: Record, day: LocalDate = start, done: () -> Unit = {}) {
        rule.setContent { LotusTheme(dark = false) { CompositionLocalProvider(LocalAppContainer provides c) {
            ItemEditorScreen(item.id, day.toString(), onDone = done, onUndoable = { said, _ -> lastNotice = said })
        } } }
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("標題").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    @Test fun clearingTitleAfterEditingNotesStillRequiresLeaveConfirmation() {
        val item = seed()
        var left = false
        show(item, done = { left = true })
        rule.onNodeWithContentDescription("備註").performTextInput("QA newly written note that must not vanish silently")
        rule.onNodeWithContentDescription("標題").performTextClearance()
        assertEquals("", rule.onNodeWithContentDescription("標題").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text)
        rule.waitForIdle()
        Thread.sleep(150)
        capture("logic-blank-title.png")
        rule.onNodeWithContentDescription("關閉").performClick()
        rule.waitForIdle()
        println("LOGIC blank-title left-without-confirmation=$left")
        assertFalse("An invalid/empty title must not bypass protection for other unsaved edits", left)
    }

    @Test fun nonBlankTitleChangesDoAskBeforeLeaving() {
        var left = false
        show(seed(), done = { left = true })
        rule.onNodeWithContentDescription("標題").performTextInput(" changed")
        rule.onNodeWithContentDescription("關閉").performClick()
        rule.waitForIdle()
        assertFalse(left)
        rule.onNodeWithText("要保存嗎？").assertExists()
    }

    @Test fun movingARepeatingItemMustNotLeaveItOnTheMovedFromDays() {
        val item = seed(Repeat.Daily)
        var saved = false
        show(item, opened) { saved = true }
        rule.onNodeWithContentDescription("標題").performTextInput(" MOVED")
        rule.onNodeWithText("3月1日", substring = true).performClick()
        rule.onNode(hasContentDescription("3月8日", substring = true)).performClick()
        rule.onNodeWithText("保存").performClick()
        rule.waitUntil(10_000) { saved }
        val kept = runBlocking { c.agenda.occurrences(start, start.plusDays(10)).first().filter { marker in it.item.title } }
        println("LOGIC repeat-move opened=$opened new=2031-03-08 notice=$lastNotice rows=${kept.map { it.day to it.item.title }}")
        assertTrue(kept.any { it.day == opened.minusDays(1) })
        assertTrue(kept.any { it.day == start.plusDays(7) })
        assertFalse("The moved-from occurrence must not remain before the new start", kept.any { it.day == opened || it.day == opened.plusDays(1) })
    }

    @Test fun undatedTransitionClearsScheduleAndCanReturnToADay() = runBlocking {
        val vm = ItemEditorViewModel(c, null, start)
        vm.title = marker; vm.kind = RecordType.Todo
        vm.pickTime(600); vm.repeat = Repeat.Daily
        vm.pickNoDay(true)
        assertTrue(vm.noDay); assertNull(vm.time); assertNull(vm.remindBefore); assertEquals(Repeat.None, vm.repeat)
        vm.pickDate(start.plusDays(2))
        assertFalse(vm.noDay); assertEquals(start.plusDays(2), vm.date)
    }

    @Test fun movingACompletedTodoKeepsItDoneAndUndoingTheTickIsGlobal() = runBlocking {
        val item = seed()
        c.agenda.setDoneNow(item, start, true)
        val moved = item.copy(date = opened.toString())
        c.agenda.save(moved)
        assertTrue(c.agenda.occurrences(opened, opened).first().single { it.item.id == item.id }.done)
        assertFalse(c.agenda.occurrences(start, start).first().any { it.item.id == item.id })
        c.agenda.setDoneNow(moved, opened, false)
        assertFalse(c.agenda.occurrences(opened, opened).first().single { it.item.id == item.id }.done)
    }

    @Test fun deletingOnlyOneRepeatAndUndoRestoresThatDayWithoutChangingOthers() = runBlocking {
        val item = seed(Repeat.Daily)
        c.agenda.setDoneNow(item, opened, true)
        val back = c.agenda.delete(item, DeleteScope.Only, opened)
        assertFalse(c.agenda.occurrences(opened, opened).first().any { it.item.id == item.id })
        assertTrue(c.agenda.occurrences(opened.plusDays(1), opened.plusDays(1)).first().any { it.item.id == item.id })
        back()
        assertTrue(c.agenda.occurrences(opened, opened).first().single { it.item.id == item.id }.done)
    }
}
