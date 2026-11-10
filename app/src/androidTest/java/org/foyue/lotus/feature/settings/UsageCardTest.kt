package org.foyue.lotus.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.foyue.lotus.R
import org.foyue.lotus.assistant.Quota
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UsageCardTest {
    @get:Rule
    val rule = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun show(quota: Quota?, ownKey: Boolean) = rule.setContent { LotusTheme(dark = false) { Column { UsageCard(quota, ownKey) } } }

    @Test
    fun showsWhatIsUsedAndWhenItComesBack() {
        show(Quota(used = 3, limit = 10), ownKey = false)
        rule.onNodeWithText(context.getString(R.string.settings_usage_count, 3, 10)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.settings_usage_left, 7)).assertIsDisplayed()
    }

    @Test
    fun allUsedSaysSoWithoutAlarm() {
        show(Quota(used = 10, limit = 10), ownKey = false)
        rule.onNodeWithText(context.getString(R.string.settings_usage_done)).assertIsDisplayed()
    }

    @Test
    fun aKeyOfOnesOwnHasNoCount() {
        show(null, ownKey = true)
        rule.onNodeWithText(context.getString(R.string.settings_usage_own_key)).assertIsDisplayed()
        rule.onAllNodesWithText(context.getString(R.string.settings_usage_count, 0, 10)).assertCountEquals(0)
    }

    @Test
    fun nothingKnownShowsNothing() {
        show(null, ownKey = false)
        rule.onAllNodesWithText(context.getString(R.string.settings_usage_title)).assertCountEquals(0)
    }
}
