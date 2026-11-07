package org.foyue.lotus.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The menu's gesture over real popups. Injected touches: a real window's hand-over is checked by hand on a device. */
class LotusMenuFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private var chosen by mutableStateOf("")
    private var sound by mutableStateOf(true)
    private var opens by mutableIntStateOf(0)

    private fun show() {
        rule.setContent {
            LotusTheme {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopEnd) {
                    var open by remember { mutableStateOf(false) }
                    val press = rememberMenuPress()
                    Box(Modifier.menuPress(press) { open = true; opens++ }) {
                        FloatingCircle(onClick = { open = true }) { Icon(LotusIcons.DotsVertical, "more") }
                        LotusMenu(expanded = open, onDismissRequest = { open = false }, press = press) {
                            LotusMenuItem("甲", LotusIcons.Moon, onClick = { open = false; chosen = "甲" })
                            LotusMenuItem("乙", LotusIcons.Pencil, onClick = { open = false; chosen = "乙" })
                            LotusMenuItem("音效", LotusIcons.Volume, onClick = { sound = !sound }, checked = sound)
                        }
                    }
                }
            }
        }
    }

    private fun down() {
        rule.onNodeWithContentDescription("more").performTouchInput { down(center) }
        rule.waitForIdle()
    }

    /** From the button's own frame to the middle of a row of the card, in the same screen. */
    private fun toRow(label: String): Offset {
        val row = rule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
        val button = rule.onNodeWithContentDescription("more").fetchSemanticsNode()
        return row.positionOnScreen + Offset(row.size.width / 2f, row.size.height / 2f) - button.positionOnScreen
    }

    @Test
    fun pressSlideLetGoChooses() {
        show()
        down()
        rule.onNodeWithText("乙").assertExists()
        val to = toRow("乙")
        rule.onNodeWithContentDescription("more").performTouchInput {
            moveTo(to)
            up()
        }
        rule.waitForIdle()
        assertEquals("乙", chosen)
        rule.onNodeWithText("乙").assertDoesNotExist()
    }

    @Test
    fun slideAwayLetGoDoesNothing() {
        show()
        down()
        rule.onNodeWithContentDescription("more").performTouchInput {
            moveTo(Offset(-400f, 1200f))
            up()
        }
        rule.waitForIdle()
        assertEquals("", chosen)
        rule.onNodeWithText("乙").assertDoesNotExist()
    }

    @Test
    fun aTapStaysUpForASecondTap() {
        show()
        rule.onNodeWithContentDescription("more").performClick()
        rule.waitForIdle()
        assertEquals(1, opens)
        rule.onNodeWithText("甲").performClick()
        rule.waitForIdle()
        assertEquals("甲", chosen)
    }

    @Test
    fun aSwitchLeavesItUp() {
        show()
        rule.onNodeWithContentDescription("more").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("音效").assertIsOn().performClick()
        rule.waitForIdle()
        assertEquals(false, sound)
        rule.onNodeWithText("音效").assertIsOff()
        rule.onNodeWithText("甲").assertExists()
    }
}
