package org.foyue.lotus.feature.nianfo

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.foyue.lotus.data.CounterMode
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The 功過格's row on the 功課 page and the bowl it opens; animations off, as the clock would not stop otherwise. */
@RunWith(AndroidJUnit4::class)
class LedgerTest {
    @get:Rule
    val rule = createComposeRule()

    private data class Put(val white: Boolean, val from: Offset, val to: Offset?, val floor: Offset?)

    private fun canvas(stage: LedgerStage, puts: MutableList<Put>) {
        rule.setContent {
            LotusTheme(dark = false) {
                Box(Modifier.size(360.dp, 420.dp)) {
                    LedgerCanvas(
                        stage = stage,
                        animate = false,
                        onPut = { w, from, to, floor -> puts += Put(w, from, to, floor) },
                        onTouched = {},
                        onCloseJar = {},
                        onJar = {},
                        onLook = {},
                    )
                }
            }
        }
    }

    @Test
    fun theTileSaysNothingOfTheDayAndOpensIt() {
        var opened = false
        rule.setContent {
            LotusTheme(dark = false) {
                PracticeArea(
                    shown = listOf(PracticeModule.Counter, PracticeModule.Ledger),
                    state = AreaState(
                        name = "南無阿彌陀佛",
                        unit = PracticeUnit.Sheng,
                        mode = CounterMode.Mala,
                        today = 0,
                        goal = 0,
                        still = CounterStage(),
                        pond = null,
                        vessel = Vessel.Bowl,
                    ),
                    anyLedger = false,
                    onOpen = { if (it == PracticeModule.Ledger) opened = true },
                    onShow = { _, _ -> },
                    onDeleteLedger = {},
                )
            }
        }
        rule.onNodeWithContentDescription("功過格").assertIsDisplayed().assertHasClickAction().performClick()
        assertTrue(opened)
    }

    @Test
    fun talkBackFindsBothBeans() {
        val puts = mutableStateListOf<Put>()
        canvas(LedgerStage(), puts)
        rule.onNodeWithContentDescription("放一顆黑豆").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithContentDescription("放一顆白豆").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf(false, true), puts.map { it.white })
    }

    @Test
    fun aTapOnAWaitingBeanPutsItDown() {
        val puts = mutableStateListOf<Put>()
        val stage = LedgerStage()
        canvas(stage, puts)
        rule.onNodeWithContentDescription("放一顆白豆").performTouchInput { down(center); up() }
        rule.waitForIdle()
        assertEquals(1, puts.size)
        assertTrue(puts.single().white)
        assertEquals(null, puts.single().floor)
    }

    @Test
    fun aBeanCarriedIntoTheBowlLandsWhereItWasLetGo() {
        val puts = mutableStateListOf<Put>()
        canvas(LedgerStage(), puts)
        rule.onNodeWithContentDescription("放一顆黑豆").performTouchInput {
            swipe(center, center.copy(y = center.y - 300f * density), 200)
        }
        rule.waitForIdle()
        assertEquals(1, puts.size)
        assertFalse(puts.single().white)
        assertTrue(puts.single().floor != null)
    }

    @Test
    fun aTapThatSlidesALittleStillPutsTheBeanDown() {
        val puts = mutableStateListOf<Put>()
        canvas(LedgerStage(), puts)
        rule.onNodeWithContentDescription("放一顆白豆").performTouchInput {
            swipe(center, center + Offset(5f * density, -12f * density), 100)
        }
        rule.waitForIdle()
        assertEquals(1, puts.size)
        assertEquals(null, puts.single().floor)
    }

    @Test
    fun aBeanThrownUpwardGoesInFromWhereItWasLetGo() {
        val puts = mutableStateListOf<Put>()
        canvas(LedgerStage(), puts)
        rule.onNodeWithContentDescription("放一顆白豆").performTouchInput {
            swipe(center, center.copy(y = center.y - 44f * density), 40)
        }
        rule.waitForIdle()
        assertEquals(1, puts.size)
        assertTrue(puts.single().from != puts.single().to)
    }

    @Test
    fun aBeanLetGoShortOfTheBowlGoesBack() {
        val puts = mutableStateListOf<Put>()
        canvas(LedgerStage(), puts)
        rule.onNodeWithContentDescription("放一顆白豆").performTouchInput {
            swipe(center, center.copy(y = center.y - 40f * density), 600)
        }
        rule.waitForIdle()
        assertTrue(puts.isEmpty())
    }
}
