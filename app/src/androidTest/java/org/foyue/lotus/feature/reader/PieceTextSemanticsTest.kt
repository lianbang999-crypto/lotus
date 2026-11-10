package org.foyue.lotus.feature.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What TalkBack is offered on a paragraph's text. TalkBack itself is not run here. */
@RunWith(AndroidJUnit4::class)
class PieceTextSemanticsTest {
    @get:Rule
    val rule = createComposeRule()

    private val orig = "南無阿彌陀佛。"
    private val trans = "白話的一句。"
    private val note = Footnote(Layer.Orig, 2 until 6, "阿彌陀佛", "佛名")
    private val selector = Selector { _, layer -> if (layer == Layer.Orig) orig else trans }.apply {
        footnotes = mapOf(0 to listOf(note))
    }

    private fun show() = rule.setContent {
        LotusTheme(dark = false) {
            CompositionLocalProvider(LocalSelector provides selector) {
                Column {
                    PieceText(orig, TextStyle(fontSize = 16.sp), paragraph = 0, layer = Layer.Orig, base = 0)
                    PieceText(trans, TextStyle(fontSize = 16.sp), paragraph = 0, layer = Layer.Trans, base = 0)
                }
            }
        }
    }

    @Test
    fun aTermInTheTextIsANamedActionThatOpensItsNote() {
        show()
        val actions = rule.onNodeWithText(orig).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("查看註釋：阿彌陀佛"), actions.map { it.label })
        rule.runOnIdle { actions.single().action() }
        assertEquals(note, selector.footnote)
        // The vernacular has no term of its own here.
        assertFalse(rule.onNodeWithText(trans).fetchSemanticsNode().config.contains(SemanticsActions.CustomActions))
    }

    @Test
    fun eachTextSelectsThePassageInItsOwnLayer() {
        show()
        assertEquals("選取這段原文", rule.onNodeWithText(orig).fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        assertEquals("選取這段白話", rule.onNodeWithText(trans).fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        rule.onNodeWithText(trans).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(Span(Layer.Trans, Spot(0, 0), Spot(0, trans.length)), selector.span)
        rule.onNodeWithText(orig).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(Span(Layer.Orig, Spot(0, 0), Spot(0, orig.length)), selector.span)
    }
}
