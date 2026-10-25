package org.foyue.lotus.feature.home

import android.provider.Settings as SystemSettings
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.core.dates
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.feature.journal.Occurrence
import org.foyue.lotus.feature.reader.RecentArticle
import org.foyue.lotus.ui.components.BeadsIcon
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont
import java.text.NumberFormat

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    val today: StateFlow<Int> = c.counter.today.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val counter: StateFlow<CounterSettings> =
        c.settings.counter.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CounterSettings())
    val lastRead: StateFlow<RecentArticle?> = c.database.reading().recent(1)
        .map { list ->
            val p = list.firstOrNull() ?: return@map null
            c.corpus.titles(listOf(p.articleId))[p.articleId]?.let { RecentArticle(p.articleId, it.first, it.second) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Today's journal items, following the date across midnight. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val agenda: StateFlow<List<Occurrence>> = c.time.dates()
        .flatMapLatest { c.agenda.occurrences(it, it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val todayKey: String get() = c.time.now().toLocalDate().toString()

    fun greeting(): Int = when (c.time.now().hour) {
        in 4..5 -> R.string.greet_dawn
        in 6..10 -> R.string.greet_morning
        in 11..12 -> R.string.greet_noon
        in 13..17 -> R.string.greet_afternoon
        in 18..21 -> R.string.greet_evening
        else -> R.string.greet_night
    }
}

@Composable
fun HomeScreen(onOpen: (Route) -> Unit, onSelectTab: (Tab) -> Unit) {
    val vm = lotusViewModel { HomeViewModel(it) }
    val today by vm.today.collectAsStateWithLifecycle()
    val counter by vm.counter.collectAsStateWithLifecycle()
    val lastRead by vm.lastRead.collectAsStateWithLifecycle()
    val agenda by vm.agenda.collectAsStateWithLifecycle()
    val script = LocalScript.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.End) {
            IconButton(onClick = { onOpen(Route.ChatHistory()) }) {
                Icon(Icons.Outlined.History, stringResource(R.string.chat_history), tint = Lotus.colors.inkSoft)
            }
            IconButton(onClick = { onOpen(Route.Settings()) }) {
                Icon(Icons.Outlined.Settings, stringResource(R.string.settings_title), tint = Lotus.colors.inkSoft)
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Companion(Modifier.size(150.dp))
            Spacer(Modifier.height(12.dp))
            Text(stringResource(vm.greeting()), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.home_subtitle), style = MaterialTheme.typography.bodyLarge, color = Lotus.colors.inkSoft)
            Spacer(Modifier.height(28.dp))

            Text(
                stringResource(R.string.home_today),
                style = MaterialTheme.typography.titleMedium,
                color = Lotus.colors.inkSoft,
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            )
            TodayCard(
                icon = BeadsIcon,
                title = stringResource(R.string.home_nianfo_today),
                value = NumberFormat.getIntegerInstance().format(today) + " " + stringResource(R.string.home_nianfo_unit),
                progress = if (counter.dailyGoal > 0) (today.toFloat() / counter.dailyGoal).coerceAtMost(1f) else null,
                onClick = { onSelectTab(Tab.Nianfo) },
            )
            Spacer(Modifier.height(12.dp))
            val read = lastRead
            TodayCard(
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                title = stringResource(if (read != null) R.string.home_continue else R.string.home_start_reading),
                value = read?.title?.let { script(it) } ?: stringResource(R.string.home_start_reading_hint),
                caption = read?.bookTitle?.let { script(it) },
                onClick = { if (read != null) onOpen(Route.Reader(read.articleId)) else onSelectTab(Tab.Read) },
            )
            Spacer(Modifier.height(12.dp))
            val todos = agenda.filter { it.item.kind == RecordType.Todo }
            val events = agenda.count { it.item.kind == RecordType.Event }
            val open = todos.count { !it.done }
            TodayCard(
                icon = Icons.Outlined.CalendarMonth,
                title = stringResource(R.string.home_agenda),
                value = when {
                    agenda.isEmpty() -> stringResource(R.string.home_agenda_empty)
                    open == 0 && events == 0 -> stringResource(R.string.home_agenda_done)
                    else -> stringResource(R.string.home_agenda_value, open, events)
                },
                caption = agenda.firstOrNull { !it.done }?.item?.title ?: stringResource(R.string.home_agenda_hint),
                onClick = { onOpen(Route.JournalDay(vm.todayKey)) },
            )
            Spacer(Modifier.height(24.dp))
        }

        Row(
            Modifier
                .padding(16.dp)
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .clickable { onOpen(Route.Chat(null, Agent.Baolian)) }
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.chat_input_hint), color = Lotus.colors.inkFaint, modifier = Modifier.weight(1f))
        }
    }
}

/** The lotus child, breathing gently unless the system asks for reduced motion. */
@Composable
private fun Companion(modifier: Modifier) {
    val context = LocalContext.current
    val still = remember {
        SystemSettings.Global.getFloat(context.contentResolver, SystemSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val scale = if (still) 1f else {
        val t = rememberInfiniteTransition(label = "breath")
        t.animateFloat(1f, 1.035f, infiniteRepeatable(tween(2600), RepeatMode.Reverse), label = "breath").value
    }
    Image(
        painterResource(R.drawable.lotus_child),
        contentDescription = null,
        modifier = modifier.scale(scale),
    )
}

@Composable
private fun TodayCard(
    icon: ImageVector,
    title: String,
    value: String,
    caption: String? = null,
    progress: Float? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = Lotus.colors.accent, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = Lotus.colors.inkFaint)
            Text(value, style = MaterialTheme.typography.titleMedium, fontFamily = ReadingFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (caption != null) Text(caption, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1)
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = Lotus.colors.accent,
                    trackColor = Lotus.colors.hairline,
                    strokeCap = StrokeCap.Round,
                    drawStopIndicator = {},
                )
            }
        }
    }
}
