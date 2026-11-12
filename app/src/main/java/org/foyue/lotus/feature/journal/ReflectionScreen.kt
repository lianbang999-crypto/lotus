package org.foyue.lotus.feature.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import org.foyue.lotus.AppContainer
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.Virtue
import org.foyue.lotus.data.VirtueState
import org.foyue.lotus.feature.nianfo.LedgerScreen
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

private val GROUPS = listOf(
    R.string.virtue_group_body to listOf(Virtue.NoKilling, Virtue.NoStealing, Virtue.NoSexualMisconduct),
    R.string.virtue_group_speech to listOf(Virtue.NoLying, Virtue.NoDivisiveSpeech, Virtue.NoHarshSpeech, Virtue.NoIdleTalk),
    R.string.virtue_group_mind to listOf(Virtue.NoGreed, Virtue.NoAnger, Virtue.NoWrongView),
)

/**
 * A day's 功過格 is one page, the bowl's, whatever day: today's opens on its bowl; any other, or today's opened from
 * the journal or a search, opens with the day's list up, as it was opened to be read. There it is added to, put right
 * and looked through; nothing is scored.
 */
@Composable
fun ReflectionScreen(date: String, onBack: () -> Unit, onOpenArticle: (String) -> Unit, onOpenCounter: () -> Unit, lookUp: Boolean = true) {
    val time = LocalAppContainer.current.time
    val day = remember(date) { LocalDate.parse(date) }
    val today = remember(date) { day == time.now().toLocalDate() }
    LedgerScreen(onBack, onOpenArticle, onOpenCounter, day = day.takeUnless { today }, lookUp = lookUp || !today)
}

/**
 * The ten-deed marks and words of a day from before the beans, read only, as they were; it can still be let for
 * 蓮寶 to read, as it could then.
 */
@Composable
internal fun OldReflection(reflection: Record, onAiReadable: (Boolean) -> Unit) {
    val marks = remember(reflection) { Agenda.marksOf(reflection) }
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GROUPS.forEach { (title, virtues) ->
            val marked = virtues.filter { it in marks }
            if (marked.isNotEmpty()) {
                DaySection(stringResource(title)) { marked.forEach { v -> VirtueRow(v, marks.getValue(v)) } }
            }
        }
        if (reflection.body.isNotBlank()) {
            DaySection(stringResource(R.string.reflection_note_title)) {
                Text(
                    reflection.body,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = ReadingFont, lineHeight = 28.sp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                )
            }
        }
        Column(Modifier.padding(horizontal = 4.dp)) { AiReadableRow(reflection.aiReadable, onAiReadable) }
    }
}

/** One deed and the state it was marked with. Nothing is scored. */
@Composable
private fun VirtueRow(v: Virtue, state: VirtueState) {
    val (name, hint) = v.labels()
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(name), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            }
            when (state) {
                VirtueState.Kept -> Text(
                    stringResource(R.string.virtue_kept),
                    style = MaterialTheme.typography.labelLarge,
                    color = Lotus.colors.paper,
                    modifier = Modifier.clip(CircleShape).background(Lotus.colors.accent).padding(horizontal = 12.dp, vertical = 6.dp),
                )
                VirtueState.Slipped -> Text(
                    stringResource(R.string.virtue_slipped),
                    style = MaterialTheme.typography.labelLarge,
                    color = Lotus.colors.inkSoft,
                    modifier = Modifier.clip(CircleShape).border(1.dp, Lotus.colors.inkFaint, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        Hairline()
    }
}

/** A deed's name and its short gloss. */
internal fun Virtue.labels(): Pair<Int, Int> = when (this) {
    Virtue.NoKilling -> R.string.virtue_no_killing to R.string.virtue_no_killing_hint
    Virtue.NoStealing -> R.string.virtue_no_stealing to R.string.virtue_no_stealing_hint
    Virtue.NoSexualMisconduct -> R.string.virtue_no_sexual to R.string.virtue_no_sexual_hint
    Virtue.NoLying -> R.string.virtue_no_lying to R.string.virtue_no_lying_hint
    Virtue.NoDivisiveSpeech -> R.string.virtue_no_divisive to R.string.virtue_no_divisive_hint
    Virtue.NoHarshSpeech -> R.string.virtue_no_harsh to R.string.virtue_no_harsh_hint
    Virtue.NoIdleTalk -> R.string.virtue_no_idle to R.string.virtue_no_idle_hint
    Virtue.NoGreed -> R.string.virtue_no_greed to R.string.virtue_no_greed_hint
    Virtue.NoAnger -> R.string.virtue_no_anger to R.string.virtue_no_anger_hint
    Virtue.NoWrongView -> R.string.virtue_no_wrong_view to R.string.virtue_no_wrong_view_hint
}
