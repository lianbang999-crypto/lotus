package org.foyue.lotus.feature.journal

import org.foyue.lotus.ui.components.LotusIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Virtue
import org.foyue.lotus.data.VirtueState
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

/**
 * A 功過格 written before it stopped being offered: shown as it was, never asked for
 * or added to. The writer can still let 蓮寶 read it, or remove the day's.
 */
class ReflectionViewModel(private val c: AppContainer, val day: LocalDate) : ViewModel() {
    val reflection: StateFlow<Record?> = c.agenda.reflection(day)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val marks: StateFlow<Map<Virtue, VirtueState>> = reflection
        .map { Agenda.marksOf(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val deeds: StateFlow<List<Record>> = c.agenda.deeds(day).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setAiReadable(on: Boolean) {
        val r = reflection.value ?: return
        c.appScope.launch { c.agenda.setAiReadable(r, on) }
    }

    fun deleteDay() {
        val all = listOfNotNull(reflection.value) + deeds.value
        c.appScope.launch { all.forEach { c.agenda.delete(it) } }
    }
}

private val GROUPS = listOf(
    R.string.virtue_group_body to listOf(Virtue.NoKilling, Virtue.NoStealing, Virtue.NoSexualMisconduct),
    R.string.virtue_group_speech to listOf(Virtue.NoLying, Virtue.NoDivisiveSpeech, Virtue.NoHarshSpeech, Virtue.NoIdleTalk),
    R.string.virtue_group_mind to listOf(Virtue.NoGreed, Virtue.NoAnger, Virtue.NoWrongView),
)

@Composable
fun ReflectionScreen(date: String, onBack: () -> Unit) {
    val day = LocalDate.parse(date)
    val vm = lotusViewModel(key = "reflection-$date") { ReflectionViewModel(it, day) }
    val reflection by vm.reflection.collectAsStateWithLifecycle()
    val marks by vm.marks.collectAsStateWithLifecycle()
    val deeds by vm.deeds.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf(false) }
    val body = reflection?.body.orEmpty()

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.reflection_title, shortDate(day)), onBack = onBack) {
            if (reflection != null || deeds.isNotEmpty()) {
                TipIconButton(LotusIcons.Trash, stringResource(R.string.delete), onClick = { deleting = true })
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GROUPS.forEach { (title, virtues) ->
                val marked = virtues.filter { it in marks }
                if (marked.isNotEmpty()) {
                    DaySection(stringResource(title)) { marked.forEach { v -> VirtueRow(v, marks.getValue(v)) } }
                }
            }
            if (body.isNotBlank()) {
                DaySection(stringResource(R.string.reflection_note_title)) {
                    Text(
                        body,
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = ReadingFont, lineHeight = 28.sp),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
            }
            DeedList(R.string.reflection_merits, deeds.filter { it.kind == RecordType.Merit })
            DeedList(R.string.reflection_faults, deeds.filter { it.kind == RecordType.Fault })
            if (reflection != null) {
                Column(Modifier.padding(horizontal = 4.dp)) { AiReadableRow(reflection!!.aiReadable, vm::setAiReadable) }
            }
            Spacer(Modifier.navigationBarsPadding())
        }
    }

    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.reflection_delete_title)) },
            confirmButton = {
                TextButton(onClick = { vm.deleteDay(); deleting = false; onBack() }) { Text(stringResource(R.string.delete), color = Lotus.colors.fault) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
        )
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

@Composable
private fun DeedList(title: Int, deeds: List<Record>) {
    if (deeds.isEmpty()) return
    DaySection(stringResource(title)) {
        deeds.forEach { d ->
            Text(d.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 12.dp))
        }
    }
}
