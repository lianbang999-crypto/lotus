package org.foyue.lotus.feature.nianfo

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.LotusApp
import org.foyue.lotus.core.today
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.feature.home.PRACTICE_CATEGORY
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** A 定課's row has no ⋮: a long press offers to stop it. */
@RunWith(AndroidJUnit4::class)
class PracticeRowTest {
    @get:Rule
    val rule = createComposeRule()

    private val c = ApplicationProvider.getApplicationContext<LotusApp>().container
    private val name = "測試定課" + UUID.randomUUID().toString().take(6)
    private val item = Record(
        id = UUID.randomUUID().toString(),
        type = RecordType.Todo.id,
        title = name,
        date = c.time.today().toString(),
        repeat = Repeat.Daily,
        category = PRACTICE_CATEGORY,
        createdAt = 0,
        updatedAt = 0,
    )

    @Before
    fun add(): Unit = runBlocking { c.agenda.save(item); Unit }

    @After
    fun remove(): Unit = runBlocking { c.agenda.delete(item); Unit }

    /** A 定課 row has no ⋮: a tap opens it, and a long press offers to take it away. */
    @Test
    fun aLongPressOffersToRemove() {
        rule.setContent {
            LotusTheme(dark = false) {
                CompositionLocalProvider(LocalAppContainer provides c) { PracticeScreen(onOpen = {}) }
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("移除這項定課").assertDoesNotExist()
        rule.onNodeWithText(name).performScrollTo().performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithText("移除這項定課").assertExists()
    }
}
