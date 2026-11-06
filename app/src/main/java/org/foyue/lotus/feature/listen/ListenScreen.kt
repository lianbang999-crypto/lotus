package org.foyue.lotus.feature.listen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.data.ListenMemory
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.PageTitle
import org.foyue.lotus.ui.components.TabTopBar
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.OnTabReselected
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.nav.glideToTop
import org.foyue.lotus.ui.theme.Lotus
import android.os.SystemClock
import kotlin.math.ceil

class ListenViewModel(private val c: AppContainer) : ViewModel() {
    val series: StateFlow<List<ListenSeries>?> = c.listenCatalog.series
    val failed: StateFlow<Boolean> = c.listenCatalog.failed
    val memory: StateFlow<ListenMemory> = c.settings.listenMemory.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ListenMemory())
    val player: ListenPlayer get() = c.listenPlayer

    init {
        load()
    }

    fun load() {
        viewModelScope.launch { c.listenCatalog.load() }
    }
}

/** 12:30, or 1:02:05 past the hour. */
internal fun clock(ms: Long): String {
    val total = (ms / 1_000).coerceAtLeast(0)
    val hours = total / 3_600
    val minutes = (total % 3_600) / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

/** How long, in round words: 89 小時, or 12 分鐘 under an hour and a half. */
@Composable
private fun length(seconds: Long): String =
    if (seconds >= 5_400) {
        stringResource(R.string.listen_hours, Math.round(seconds / 3_600.0).toInt())
    } else {
        stringResource(R.string.listen_minutes, ceil(seconds / 60.0).toInt().coerceAtLeast(1))
    }

/** 1×, 1.25× */
private fun speedWords(speed: Float): String = (if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString()) + "×"

/** Where the series left off stands first; below it, every series by kind. */
@Composable
fun ListenScreen(onOpen: (Route) -> Unit) {
    val vm = lotusViewModel { ListenViewModel(it) }
    val series by vm.series.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    val memory by vm.memory.collectAsStateWithLifecycle()
    val state by vm.player.state.collectAsStateWithLifecycle()
    val script = LocalScript.current
    val list = rememberLazyListState()
    OnTabReselected(Tab.Listen) { list.glideToTop() }

    Column(Modifier.fillMaxSize()) {
        TabTopBar()
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item { PageTitle(stringResource(R.string.tab_listen)) }
            val all = series
            if (all == null) {
                item {
                    if (failed) {
                        Offline(onRetry = vm::load)
                    } else {
                        Box(Modifier.fillMaxWidth().padding(top = 64.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), color = Lotus.colors.inkFaint, strokeWidth = 2.dp)
                        }
                    }
                }
            } else {
                // Off the page while that very series is on; the small bar already holds it.
                val leftOff = memory.last?.takeIf { it != state.series?.id }?.let { id -> all.firstOrNull { it.id == id } }
                val place = leftOff?.let { memory.places[it.id] }
                val index = place?.let { p -> leftOff.episodes.indexOfFirst { it.key == p.key } } ?: -1
                if (leftOff != null && place != null && index >= 0) {
                    item(key = "continue") {
                        ContinueRow(
                            series = script(leftOff.title),
                            episode = script(leftOff.episodes[index].title),
                            at = place.at,
                            onClick = { vm.player.play(leftOff, index, resumeFrom(place.at)) },
                        )
                    }
                }
                all.groupBy { it.cat }.forEach { (kind, members) ->
                    item(key = "kind:$kind") {
                        Text(
                            script(kind),
                            style = MaterialTheme.typography.labelLarge,
                            color = Lotus.colors.inkFaint,
                            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 4.dp),
                        )
                    }
                    items(members, key = { it.id }) { s ->
                        SeriesRow(
                            title = script(s.title),
                            meta = stringResource(R.string.listen_series_meta, s.episodes.size, length(s.totalDur)),
                            onClick = { onOpen(Route.ListenSeries(s.id)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Offline(onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.listen_offline), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft, textAlign = TextAlign.Center)
        TextButton(onClick = onRetry) { Text(stringResource(R.string.listen_retry)) }
    }
}

@Composable
private fun ContinueRow(series: String, episode: String, at: Long, onClick: () -> Unit) {
    val label = stringResource(R.string.listen_continue)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = Lotus.colors.inkFaint)
            Text(series, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "$episode · " + stringResource(R.string.listen_stopped_at, clock(at)),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(LotusIcons.PlayFilled, null, tint = Lotus.colors.ink, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun SeriesRow(title: String, meta: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(meta, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    }
}

/** One series: its recordings in order, opened where it was left. A tap plays; the rest follow on their own. */
@Composable
fun ListenSeriesScreen(seriesId: String, onBack: () -> Unit) {
    val vm = lotusViewModel { ListenViewModel(it) }
    val all by vm.series.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    val memory by vm.memory.collectAsStateWithLifecycle()
    val state by vm.player.state.collectAsStateWithLifecycle()
    val script = LocalScript.current
    val series = all?.firstOrNull { it.id == seriesId }
    Column(Modifier.fillMaxSize()) {
        TopBar(series?.let { script(it.title) }.orEmpty(), onBack = onBack)
        if (series == null) {
            if (failed) Offline(onRetry = vm::load)
            return@Column
        }
        val place = memory.places[series.id]
        val list = rememberLazyListState(
            initialFirstVisibleItemIndex = place?.let { p -> series.episodes.indexOfFirst { it.key == p.key } }?.coerceAtLeast(0) ?: 0,
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(series.episodes, key = { _, e -> e.key }) { i, e ->
                val on = state.series?.id == series.id && state.index == i
                val kept = place?.takeIf { it.key == e.key && it.at > 0 }?.at
                EpisodeRow(
                    title = script(e.title),
                    meta = if (kept != null && !on) stringResource(R.string.listen_stopped_at, clock(kept)) else length(e.dur),
                    on = on,
                    playing = on && state.playing,
                    onClick = {
                        when {
                            on -> vm.player.toggle()
                            kept != null -> vm.player.play(series, i, resumeFrom(kept))
                            else -> vm.player.play(series, i)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun EpisodeRow(title: String, meta: String, on: Boolean, playing: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (on) FontWeight.SemiBold else null)
            Text(meta, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }
        if (on) {
            Icon(
                if (playing) LotusIcons.PauseFilled else LotusIcons.PlayFilled,
                stringResource(if (playing) R.string.listen_pause else R.string.listen_play),
                tint = Lotus.colors.ink,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** The small bar above the tabs while something is on: what it is, pause, close; a tap opens the whole player. */
@Composable
fun ListenMiniBar(onOpen: () -> Unit) {
    val player = LocalAppContainer.current.listenPlayer
    val state by player.state.collectAsStateWithLifecycle()
    val series = state.series ?: return
    val episode = state.episode ?: return
    val script = LocalScript.current
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Hairline()
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(onClick = onOpen)
                .padding(start = 24.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(script(episode.title), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (state.failed) stringResource(R.string.listen_offline) else script(series.title),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TipIconButton(
                if (state.playing) LotusIcons.PauseFilled else LotusIcons.PlayFilled,
                stringResource(if (state.playing) R.string.listen_pause else R.string.listen_play),
                player::toggle,
            )
            TipIconButton(LotusIcons.Close, stringResource(R.string.listen_close), player::close, tint = Lotus.colors.inkSoft)
        }
    }
}

/** The whole player. */
@Composable
fun ListenPlayerScreen(onBack: () -> Unit) {
    val player = LocalAppContainer.current.listenPlayer
    val state by player.state.collectAsStateWithLifecycle()
    val script = LocalScript.current
    // The bar's close, or the service gone: nothing left to show here.
    val episode = state.episode
    LaunchedEffect(episode == null) { if (episode == null) onBack() }
    val series = state.series
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        TopBar(series?.let { script(it.title) }.orEmpty(), onBack = onBack)
        if (series == null || episode == null) return@Column
        Spacer(Modifier.weight(1f))
        Text(
            script(episode.title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
        )
        if (state.failed) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.listen_offline),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        Timeline(state, onSeek = player::seekTo)
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            TipIconButton(LotusIcons.SkipBack, stringResource(R.string.listen_previous), player::previous, enabled = state.hasPrevious, tint = if (state.hasPrevious) Lotus.colors.ink else Lotus.colors.iconFaint)
            StepButton("−15", stringResource(R.string.listen_back_15)) { player.seekBy(-15_000) }
            PlayButton(state, player::toggle)
            StepButton("+30", stringResource(R.string.listen_forward_30)) { player.seekBy(30_000) }
            TipIconButton(LotusIcons.SkipForward, stringResource(R.string.listen_next), player::next, enabled = state.hasNext, tint = if (state.hasNext) Lotus.colors.ink else Lotus.colors.iconFaint)
        }
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SpeedChoice(state.speed, player::setSpeed)
            // Worked out here, where the state ticks, so the minutes left go down on their own.
            val left = state.sleepEnds?.let { ceil((it - SystemClock.elapsedRealtime()) / 60_000.0).toInt().coerceAtLeast(1) }
            SleepChoice(left, player::setSleep)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Timeline(state: ListenState, onSeek: (Long) -> Unit) {
    // While the thumb is held it follows the finger, and the player moves only on letting go.
    var held by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(1)
    val value = held ?: (state.positionMs.toFloat() / duration).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        // One thin line and a small round mark, as restrained as the rest of the page.
        val ink = Lotus.colors.ink
        val line = Lotus.colors.hairline
        Slider(
            value = value,
            onValueChange = { held = it },
            onValueChangeFinished = {
                held?.let { onSeek((it * duration).toLong()) }
                held = null
            },
            thumb = { Box(Modifier.size(14.dp).clip(CircleShape).background(ink)) },
            track = { slider ->
                Canvas(Modifier.fillMaxWidth().height(2.dp)) {
                    drawRect(line)
                    drawRect(ink, size = Size(size.width * slider.value, size.height))
                }
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val at = held?.let { (it * duration).toLong() } ?: state.positionMs
            Text(clock(at), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            Text(clock(state.durationMs), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }
    }
}

@Composable
private fun StepButton(words: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(56.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(words, style = MaterialTheme.typography.titleMedium, color = Lotus.colors.ink)
    }
}

@Composable
private fun PlayButton(state: ListenState, onClick: () -> Unit) {
    val label = stringResource(if (state.playing) R.string.listen_pause else R.string.listen_play)
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(72.dp).clip(CircleShape).background(Lotus.colors.accentSoft).semantics { contentDescription = label },
    ) {
        if (state.buffering) {
            CircularProgressIndicator(Modifier.size(28.dp), color = Lotus.colors.inkSoft, strokeWidth = 2.dp)
        } else {
            Icon(if (state.playing) LotusIcons.PauseFilled else LotusIcons.PlayFilled, null, tint = Lotus.colors.ink, modifier = Modifier.size(32.dp))
        }
    }
}

@Composable
private fun SpeedChoice(speed: Float, onChoose: (Float) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.listen_speed)
    Box {
        Row(
            Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .clickable(role = Role.Button) { open = true }
                .semantics { contentDescription = label + " " + speedWords(speed) }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(speedWords(speed), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
        }
        DropdownMenu(shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp, tonalElevation = 0.dp, expanded = open, onDismissRequest = { open = false }) {
            LISTEN_SPEEDS.forEach { s ->
                DropdownMenuItem(
                    text = { Text(speedWords(s), fontWeight = if (s == speed) FontWeight.SemiBold else null) },
                    onClick = {
                        open = false
                        onChoose(s)
                    },
                )
            }
        }
    }
}

@Composable
private fun SleepChoice(minutesLeft: Int?, onChoose: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.listen_sleep)
    Box {
        Row(
            Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .clickable(role = Role.Button) { open = true }
                .semantics { contentDescription = label }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(LotusIcons.Sleep, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(20.dp))
            if (minutesLeft != null) {
                Text(stringResource(R.string.listen_sleep_left, minutesLeft), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
            }
        }
        DropdownMenu(shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp, tonalElevation = 0.dp, expanded = open, onDismissRequest = { open = false }) {
            LISTEN_SLEEP.forEach { minutes ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.listen_sleep_after, minutes)) },
                    onClick = {
                        open = false
                        onChoose(minutes)
                    },
                )
            }
            if (minutesLeft != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.listen_sleep_off)) },
                    onClick = {
                        open = false
                        onChoose(null)
                    },
                )
            }
        }
    }
}

/** Said once a run, the first time a recording would play over mobile data. */
@Composable
fun ListenMeteredDialog() {
    val player = LocalAppContainer.current.listenPlayer
    val ask by player.metered.collectAsStateWithLifecycle()
    val now = ask ?: return
    AlertDialog(
        onDismissRequest = player::meteredNo,
        title = { Text(stringResource(R.string.listen_metered_title)) },
        text = { Text(stringResource(R.string.listen_metered_body, ceil(now.size / 1_048_576.0).toInt().coerceAtLeast(1))) },
        confirmButton = { TextButton(onClick = player::meteredYes) { Text(stringResource(R.string.listen_metered_go)) } },
        dismissButton = { TextButton(onClick = player::meteredNo) { Text(stringResource(R.string.cancel)) } },
    )
}
