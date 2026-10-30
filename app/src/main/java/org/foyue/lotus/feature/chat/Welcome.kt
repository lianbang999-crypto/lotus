package org.foyue.lotus.feature.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.foyue.lotus.R
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.ui.look
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.Lotus

/** The tabs in the bar's order, each with what it holds. */
private val WELCOME_TABS = listOf(
    Tab.Home to R.string.welcome_tab_home,
    Tab.Nianfo to R.string.welcome_tab_practice,
    Tab.Journal to R.string.welcome_tab_journal,
    Tab.Read to R.string.welcome_tab_read,
)

/**
 * The first open's guide is the empty main conversation itself: 蓮寶 says what it does in
 * its own voice, names the four wordless icons of the bar (a tap goes there), and offers a
 * few sentences to try. Nothing is stored and no model is asked; once the user has said
 * something it is simply gone, as an empty page's words are.
 */
@Composable
internal fun Welcome(onTab: (Tab) -> Unit, onSuggest: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        // In 蓮寶's own place: plain words on the page, as its answers are.
        Text(stringResource(R.string.welcome_intro), style = MaterialTheme.typography.bodyLarge, color = Lotus.colors.ink)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.welcome_tabs), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
        Spacer(Modifier.height(4.dp))
        WELCOME_TABS.forEach { (tab, what) ->
            val look = tab.look()
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { onTab(tab) }
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(look.icon, null, tint = Lotus.colors.ink, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text(stringResource(look.label), style = MaterialTheme.typography.titleSmall, color = Lotus.colors.ink)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(what), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.welcome_try), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
        Spacer(Modifier.height(4.dp))
        Suggestions(Agent.Lotus, onSuggest)
    }
}
