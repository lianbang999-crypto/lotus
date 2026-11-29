package org.foyue.lotus.feature.listen

import org.foyue.lotus.ui.theme.beadRule
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberMenuPress
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import org.foyue.lotus.ui.components.rememberAnimationsOff
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.share.Poster
import org.foyue.lotus.share.PosterBody
import org.foyue.lotus.share.PosterSheet
import org.foyue.lotus.share.Shared
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.core.ScriptDisplay
import org.foyue.lotus.core.LocalInterfaceScript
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
import org.foyue.lotus.ui.theme.LocalDarkTheme
import org.foyue.lotus.ui.theme.Lotus
import android.os.SystemClock
import kotlin.math.atan2
import kotlin.math.ceil

class ListenViewModel(private val c: AppContainer) : ViewModel() {
    val series: StateFlow<List<ListenSeries>?> = c.listenCatalog.series
    val failed: StateFlow<Boolean> = c.listenCatalog.failed
    val memory: StateFlow<ListenMemory> = c.settings.listenMemory.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ListenMemory())
    val player: ListenPlayer get() = c.listenPlayer

    /** The round-the-clock channel's timetable over the catalog, once there is one. */
    val schedule: StateFlow<LiveSchedule?> =
        series.map { all -> all?.let(::LiveSchedule)?.takeUnless { it.empty } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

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

private val WATCHES = intArrayOf(
    R.string.listen_watch_dawn,
    R.string.listen_watch_noon,
    R.string.listen_watch_dusk,
    R.string.listen_watch_evening,
    R.string.listen_watch_midnight,
    R.string.listen_watch_late,
)

/** 晨朝, 日中, 日沒, 初夜, 中夜, 後夜. */
@Composable
internal fun watchName(watch: Int): String = stringResource(WATCHES[watch.coerceIn(0, WATCHES.lastIndex)])

/**
 * The channel that is always on stands first, then where a series was left off; below them every series as
 * an album, by kind, as many to a row as the width allows.
 */
@Composable
fun ListenScreen(onOpen: (Route) -> Unit) = ListenThemed { OnWall(Modifier.fillMaxSize()) { ListenTab(onOpen) } }

@Composable
private fun ListenTab(onOpen: (Route) -> Unit) {
    val vm = lotusViewModel { ListenViewModel(it) }
    val series by vm.series.collectAsStateWithLifecycle()
    val schedule by vm.schedule.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    val memory by vm.memory.collectAsStateWithLifecycle()
    val state by vm.player.state.collectAsStateWithLifecycle()
    val script = LocalScript.current
    val list = rememberLazyListState()
    OnTabReselected(Tab.Listen) { list.glideToTop() }

    Column(Modifier.fillMaxSize()) {
        TabTopBar(ground = Lotus.colors.paper)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val columns = (maxWidth / ALBUM_CELL).toInt().coerceAtLeast(2)
            val cell = (maxWidth - ALBUM_EDGE * 2 - ALBUM_GAP * (columns - 1)) / columns
            val round = min(ALBUM_ROUND, cell - 8.dp)
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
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
                    schedule?.let { live ->
                        item(key = "live") {
                            if (LocalListenStyle.current.wall) {
                                DailyCard(live, state, vm.player, onOpenPlayer = { onOpen(Route.ListenPlayer) })
                            } else {
                                LiveCard(live, state, vm.player, onOpenPlayer = { onOpen(Route.ListenPlayer) })
                            }
                        }
                    }
                    // Off the page while that very series is on; the small bar already holds it.
                    val leftOff = memory.last?.takeIf { state.live != null || it != state.series?.id }?.let { id -> all.firstOrNull { it.id == id } }
                    val place = leftOff?.let { memory.places[it.id] }
                    val index = place?.let { p -> leftOff.episodes.indexOfFirst { it.key == p.key } } ?: -1
                    if (leftOff != null && place != null && index >= 0) {
                        item(key = "continue") {
                            ContinueRow(
                                record = leftOff.record(),
                                series = script(leftOff.title),
                                episode = script(leftOff.episodes[index].title),
                                at = place.at,
                                onClick = { vm.player.play(leftOff, index, resumeFrom(place.at)) },
                            )
                        }
                    }
                    all.groupBy { it.cat }.forEach { (kind, members) ->
                        item(key = "kind:$kind") { KindHeader(kindName(kind)?.let { stringResource(it) } ?: script(kind)) }
                        items(members.chunked(columns), key = { row -> "row:" + row.first().id }) { row ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = ALBUM_EDGE),
                                horizontalArrangement = Arrangement.spacedBy(ALBUM_GAP),
                            ) {
                                row.forEach { s ->
                                    AlbumCell(
                                        record = s.record(),
                                        title = script(s.title),
                                        meta = stringResource(R.string.listen_series_meta, s.episodes.size, length(s.totalDur)),
                                        round = round,
                                        modifier = Modifier.width(cell),
                                        onClick = { onOpen(Route.ListenSeries(s.id)) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val ALBUM_CELL = 116.dp
private val ALBUM_EDGE = 16.dp
private val ALBUM_GAP = 8.dp
private val ALBUM_ROUND = 112.dp

/**
 * 晝夜六時, the channel that is always on: its disc, which watch of the day it is, and what is on now. A tap
 * tunes in and opens the player; nobody has to choose anything.
 */
@Composable
private fun LiveCard(schedule: LiveSchedule, state: ListenState, player: ListenPlayer, onOpenPlayer: () -> Unit) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val spot = remember(schedule, now) { schedule.at(now) } ?: return
    val on = state.live != null
    // Tuning in may first ask about mobile data; the player opens once the channel is really on.
    var opening by remember { mutableStateOf(false) }
    LaunchedEffect(on, opening) {
        if (on && opening) {
            opening = false
            onOpenPlayer()
        }
    }
    val script = LocalScript.current
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, Lotus.colors.hairline, shape)
            .clickable(role = Role.Button) {
                if (on) {
                    onOpenPlayer()
                } else {
                    opening = true
                    player.playLive(schedule)
                }
            }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (on) {
            SpinningDisc(LIVE_RECORD, 72.dp, player.spin, state.playing)
        } else {
            Disc(LIVE_RECORD, 72.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(R.string.listen_live) + " · " + stringResource(R.string.listen_live_hours),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
            )
            Text(watchName(spot.watch), style = MaterialTheme.typography.titleLarge)
            Text(
                script(spot.series.title) + " · " + script(spot.episode.title),
                style = MaterialTheme.typography.bodyMedium,
                color = Lotus.colors.inkSoft,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AlbumCell(record: RecordDesign, title: String, meta: String, round: Dp, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(top = 8.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        RoundCover(record, round)
        Spacer(Modifier.height(10.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = LocalListenStyle.current.face),
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(meta, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, textAlign = TextAlign.Center)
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
private fun ContinueRow(record: RecordDesign, series: String, episode: String, at: Long, onClick: () -> Unit) {
    val label = stringResource(R.string.listen_continue)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Disc(record, 48.dp)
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

/** One series: its album, then its recordings in order, opened where it was left. A tap plays; the rest follow on their own. */
@Composable
fun ListenSeriesScreen(seriesId: String, onBack: () -> Unit) = ListenThemed { OnWall(Modifier.fillMaxSize()) { SeriesPage(seriesId, onBack) } }

@Composable
private fun SeriesPage(seriesId: String, onBack: () -> Unit) {
    val vm = lotusViewModel { ListenViewModel(it) }
    val all by vm.series.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    val memory by vm.memory.collectAsStateWithLifecycle()
    val state by vm.player.state.collectAsStateWithLifecycle()
    val script = LocalScript.current
    val series = all?.firstOrNull { it.id == seriesId }
    val style = LocalListenStyle.current
    val interfaceScript = LocalInterfaceScript.current
    var poster by remember { mutableStateOf<Poster?>(null) }
    poster?.let { PosterSheet(it, onDismiss = { poster = null }) }
    Column(Modifier.fillMaxSize()) {
        // Under 敦煌 the series' name stands under its record, as a painting's caption does; the bar only goes back.
        TopBar(series?.takeUnless { style.wall }?.let { script(it.title) }.orEmpty(), onBack = onBack, actions = {
            if (series != null) TipIconButton(LotusIcons.Share, stringResource(R.string.share), { poster = seriesPoster(series, null, script) })
        })
        if (series == null) {
            if (failed) Offline(onRetry = vm::load)
            return@Column
        }
        val place = memory.places[series.id]
        val list = rememberLazyListState(
            // The album is the first item; a series already begun opens on the recording it was left at.
            initialFirstVisibleItemIndex = place?.let { p -> series.episodes.indexOfFirst { it.key == p.key } }?.takeIf { it >= 0 }?.plus(1) ?: 0,
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "album") {
                Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Disc(series.record(), 200.dp)
                    Spacer(Modifier.height(12.dp))
                    val meta = stringResource(R.string.listen_series_meta, series.episodes.size, length(series.totalDur))
                    if (style.wall) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            script(series.title),
                            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = style.face),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 32.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(paintingName(series.record().label)) + "　·　" + meta,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = style.face),
                            color = style.ochre,
                        )
                        Spacer(Modifier.height(16.dp))
                        Canvas(Modifier.width(140.dp).height(BEAD_RULE_HEIGHT)) { beadRule(style.ochre.copy(alpha = 0.45f), density) }
                    } else {
                        Text(meta, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                    }
                }
            }
            itemsIndexed(series.episodes, key = { _, e -> e.key }) { i, e ->
                val on = state.live == null && state.series?.id == series.id && state.index == i
                val kept = place?.takeIf { it.key == e.key && it.at > 0 }?.at
                EpisodeRow(
                    title = script(e.title),
                    meta = if (kept != null && !on) stringResource(R.string.listen_stopped_at, clock(kept)) else length(e.dur),
                    on = on,
                    playing = on && state.playing,
                    heard = memory.heard(series.id, e.key),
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

/** A recording of a series: its title, how long or where it was left, and a pale tick once heard to its end. */
@Composable
private fun EpisodeRow(title: String, meta: String, on: Boolean, playing: Boolean, heard: Boolean, onClick: () -> Unit) {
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
        } else if (heard) {
            Icon(LotusIcons.Check, stringResource(R.string.listen_heard), tint = Lotus.colors.iconFaint, modifier = Modifier.size(18.dp))
        }
    }
}

/** The small bar above the tabs while something is on: its disc, turning; what it is; pause, close. A tap opens the whole player. */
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
                .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpinningDisc(if (state.live != null) LIVE_RECORD else series.record(), 40.dp, player.spin, state.playing)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(script(episode.title), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        state.waiting -> stringResource(R.string.listen_waiting_network)
                        state.failed -> stringResource(R.string.listen_offline)
                        state.live != null -> stringResource(R.string.listen_live) + " · " + script(series.title)
                        else -> script(series.title)
                    },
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

/**
 * The whole player: a white machine with the disc standing half out of its slot, turning while it plays.
 * The disc is the thing to touch: a tap plays or stops, and a finger turning it winds the recording on or
 * back, a minute to the turn. The channel that is always on cannot be wound, and has no next or speed.
 */
@Composable
fun ListenPlayerScreen(onBack: () -> Unit, onOpen: (Route) -> Unit = {}) =
    ListenThemed { OnWall(Modifier.fillMaxSize()) { PlayerPage(onBack, onOpen) } }

@Composable
private fun PlayerPage(onBack: () -> Unit, onOpen: (Route) -> Unit) {
    val player = LocalAppContainer.current.listenPlayer
    val state by player.state.collectAsStateWithLifecycle()
    // The bar's close, or the service gone: nothing left to show here.
    val episode = state.episode
    LaunchedEffect(episode == null) { if (episode == null) onBack() }
    val series = state.series
    // A breath off white, so the white machine stands out from the page.
    val quiet = Lotus.colors.quiet
    val wall = LocalListenStyle.current.wall
    Column(Modifier.fillMaxSize().then(if (wall) Modifier else Modifier.background(quiet)).navigationBarsPadding()) {
        val script = LocalScript.current
        var poster by remember { mutableStateOf<Poster?>(null) }
        poster?.let { PosterSheet(it, onDismiss = { poster = null }) }
        TopBar("", onBack = onBack, actions = {
            // The text the lecture explains, and its lectures written out, beside what is on (the channel's too).
            if (series != null) ReadAlong(series, state.index, onOpen)
            // What is on as a poster: the series at this recording, or the channel, which has no place to keep.
            if (series != null) {
                TipIconButton(LotusIcons.Share, stringResource(R.string.share), {
                    poster = seriesPoster(series, state.index.takeIf { state.live == null }, script)
                })
            }
        })
        if (series == null || episode == null) return@Column
        Spacer(Modifier.weight(1f))
        Machine(state, series, episode, player)
        Spacer(Modifier.weight(1f))
        var listing by remember { mutableStateOf(false) }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Three in a row, the list in the middle; the channel has no speed, so its place stays empty.
            Box(Modifier.width(SIDE_CHOICE), contentAlignment = Alignment.CenterStart) {
                if (state.live == null) SpeedChoice(state.speed, player::setSpeed)
            }
            TipIconButton(
                LotusIcons.Playlist,
                stringResource(if (state.live != null) R.string.listen_timetable else R.string.listen_recordings),
                { listing = true },
                tint = Lotus.colors.inkSoft,
            )
            Box(Modifier.width(SIDE_CHOICE), contentAlignment = Alignment.CenterEnd) {
                // Worked out here, where the state ticks, so the minutes left go down on their own.
                val left = state.sleepEnds?.let { ceil((it - SystemClock.elapsedRealtime()) / 60_000.0).toInt().coerceAtLeast(1) }
                SleepChoice(left, state.stopAtEnd, player::setSleep, player::setStopAtEnd)
            }
        }
        Spacer(Modifier.height(24.dp))
        if (listing) {
            if (state.live != null) {
                TimetableSheet(onDismiss = { listing = false })
            } else {
                RecordingsSheet(series, state, player, onDismiss = { listing = false })
            }
        }
    }
}

private val SIDE_CHOICE = 112.dp

/** The recordings of the series that is on, from the player: the one on is marked, a tap plays another. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordingsSheet(series: ListenSeries, state: ListenState, player: ListenPlayer, onDismiss: () -> Unit) {
    val memory by LocalAppContainer.current.settings.listenMemory.collectAsStateWithLifecycle(ListenMemory())
    val script = LocalScript.current
    val place = memory.places[series.id]
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.background) {
        Text(
            script(series.title),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
        )
        // Opens on the one that is on, with the one before it in sight.
        val list = rememberLazyListState(initialFirstVisibleItemIndex = (state.index - 1).coerceAtLeast(0))
        LazyColumn(Modifier.fillMaxWidth(), state = list, contentPadding = PaddingValues(bottom = 16.dp)) {
            itemsIndexed(series.episodes, key = { _, e -> e.key }) { i, e ->
                val on = state.index == i
                val kept = place?.takeIf { it.key == e.key && it.at > 0 }?.at
                EpisodeRow(
                    title = script(e.title),
                    meta = if (kept != null && !on) stringResource(R.string.listen_stopped_at, clock(kept)) else length(e.dur),
                    on = on,
                    playing = on && state.playing,
                    heard = memory.heard(series.id, e.key),
                    onClick = {
                        if (on) {
                            player.toggle()
                        } else {
                            player.play(series, i, kept?.let(::resumeFrom) ?: 0)
                            onDismiss()
                        }
                    },
                )
            }
            item { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}

/**
 * 晝夜六時's day ahead: the watch that is on with what is on now, then the five after it, each with the hour it
 * begins on this phone's clock and what it opens on. Nothing here is chosen: the channel is the same for everyone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimetableSheet(onDismiss: () -> Unit) {
    val vm = lotusViewModel { ListenViewModel(it) }
    val schedule by vm.schedule.collectAsStateWithLifecycle()
    val script = LocalScript.current
    val day = remember(schedule) { schedule?.ahead(System.currentTimeMillis()).orEmpty() }
    val hours = remember { java.time.format.DateTimeFormatter.ofPattern("HH:mm") }
    val zone = remember { java.time.ZoneId.systemDefault() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.background) {
        Text(
            stringResource(R.string.listen_live),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
        )
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            day.forEachIndexed { i, timed ->
                val now = i == 0
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .semantics(mergeDescendants = true) {}
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(Modifier.width(56.dp)) {
                        Text(
                            watchName(timed.spot.watch),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (now) FontWeight.SemiBold else null,
                        )
                        Text(
                            if (now) stringResource(R.string.listen_now_on) else java.time.Instant.ofEpochMilli(timed.from).atZone(zone).format(hours),
                            style = MaterialTheme.typography.bodySmall,
                            color = Lotus.colors.inkFaint,
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            script(timed.spot.episode.title),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (now) FontWeight.SemiBold else null,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            script(timed.spot.series.title),
                            style = MaterialTheme.typography.bodySmall,
                            color = Lotus.colors.inkFaint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

private val MACHINE_WIDE = 320.dp
private val SLOT_DOWN = 30.dp
private val SLOT_THICK = 5.dp

@Composable
private fun Machine(state: ListenState, series: ListenSeries, episode: ListenEpisode, player: ListenPlayer) {
    val script = LocalScript.current
    val live = state.live
    // How far the finger has wound the recording, while it is on the disc; the player moves on letting go.
    var wound by remember { mutableStateOf<Long?>(null) }
    var touched by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(state)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val wide = min(maxWidth - 48.dp, MACHINE_WIDE)
        val disc = wide * 0.8f
        // The disc's middle stands just above the slot, so the seed pod it turns on can be seen.
        val slotTop = disc / 2 + 2.dp
        val shape = RoundedCornerShape(wide * 0.19f)
        Box(Modifier.width(wide), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .padding(top = slotTop - SLOT_DOWN)
                    .fillMaxWidth()
                    .shadow(18.dp, shape, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.4f))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
                    .padding(top = SLOT_DOWN + SLOT_THICK + 28.dp, bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (live != null) stringResource(R.string.listen_live) + " · " + watchName(live) else script(series.title),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    script(episode.title),
                    style = MaterialTheme.typography.headlineMedium.copy(fontFamily = LocalListenStyle.current.face),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                )
                val under = when {
                    state.waiting -> stringResource(R.string.listen_waiting_network)
                    state.failed -> stringResource(R.string.listen_offline)
                    live != null -> script(series.title)
                    else -> null
                }
                if (under != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        under,
                        style = MaterialTheme.typography.bodySmall,
                        color = Lotus.colors.inkFaint,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                    )
                }
                Spacer(Modifier.height(16.dp))
                Timeline(state, wound = wound, onSeek = player::seekTo)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (live == null) {
                        TipIconButton(LotusIcons.SkipBack, stringResource(R.string.listen_previous), player::previous, enabled = state.hasPrevious, tint = if (state.hasPrevious) Lotus.colors.ink else Lotus.colors.iconFaint)
                    }
                    PlayButton(state, player::toggle)
                    if (live == null) {
                        TipIconButton(LotusIcons.SkipForward, stringResource(R.string.listen_next), player::next, enabled = state.hasNext, tint = if (state.hasNext) Lotus.colors.ink else Lotus.colors.iconFaint)
                    }
                }
            }
            // The disc, out of the slot as far as its middle.
            val haptics = LocalHapticFeedback.current
            val toggle = stringResource(if (state.playing) R.string.listen_pause else R.string.listen_play)
            val back = stringResource(R.string.listen_back_15)
            val forward = stringResource(R.string.listen_forward_30)
            val stage = player.spin
            Box(
                Modifier
                    .size(disc, slotTop)
                    .clipToBounds()
                    .semantics {
                        contentDescription = toggle
                        role = Role.Button
                        onClick {
                            player.toggle()
                            true
                        }
                        if (live == null) {
                            customActions = listOf(
                                CustomAccessibilityAction(back) {
                                    player.seekBy(-15_000)
                                    true
                                },
                                CustomAccessibilityAction(forward) {
                                    player.seekBy(30_000)
                                    true
                                },
                            )
                        }
                    },
                contentAlignment = Alignment.TopCenter,
            ) {
                SpinningDisc(
                    if (live != null) LIVE_RECORD else series.record(),
                    disc,
                    stage,
                    state.playing,
                    modifier = Modifier.wrapContentSize(Alignment.TopCenter, unbounded = true),
                    touched = touched,
                )
            }
            Box(
                Modifier
                    .padding(top = slotTop)
                    .width(wide - 52.dp)
                    .height(SLOT_THICK)
                    .background(if (LocalDarkTheme.current) Color.Black else Color(0xFF1C1C1C), RoundedCornerShape(3.dp)),
            )
            // The tonearm over all of it, and the one hand that takes every touch here: on the arm it carries the
            // arm, on the record it turns the record.
            val dark = LocalDarkTheme.current
            val armColors = if (dark) ARM_DARK else ARM_LIGHT
            val still = rememberAnimationsOff()
            val wants = state.playing || state.buffering
            val shown = if (wound != null) (state.positionMs + wound!!).coerceIn(0, state.durationMs.coerceAtLeast(0)) else state.positionMs
            val progress = if (state.durationMs > 0) shown.toFloat() / state.durationMs else 0f
            val arm = remember {
                TonearmStage().apply {
                    // Opened while playing, the needle is already down: nothing swings in.
                    playing = wants
                    this.progress = progress
                    settle()
                    settle()
                }
            }
            var armHeld by remember { mutableStateOf(false) }
            var armFrame by remember { mutableLongStateOf(0L) }
            LaunchedEffect(wants, progress, armHeld, still) {
                arm.playing = wants
                arm.progress = progress
                arm.wake()
                var landed = arm.landings
                while (!arm.atRest) {
                    withFrameNanos {
                        if (still) arm.settle() else arm.advanceTo(it)
                        armFrame = it
                    }
                    // The needle coming down onto the record is felt.
                    if (arm.landings != landed) {
                        landed = arm.landings
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                }
            }
            val slotPx = with(LocalDensity.current) { slotTop.toPx() }
            Canvas(
                Modifier
                    .size(wide, wide * 0.58f)
                    .pointerInput(live == null, slotPx) {
                        val winds = live == null
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val w = size.width.toFloat()
                            val onArm = Tonearm.distanceTo(down.position.x / w, down.position.y / w, arm.angle) * w < 24.dp.toPx()
                            if (onArm) {
                                arm.hold()
                                armHeld = true
                                var moved = false
                                try {
                                    while (true) {
                                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        if (!moved && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                                        if (moved) {
                                            arm.drag(Tonearm.angleToward(change.position.x / w, change.position.y / w))
                                            change.consume()
                                        }
                                    }
                                } finally {
                                    armHeld = false
                                }
                                val playing = latest.playing || latest.buffering
                                val at = Tonearm.progressOf(arm.angle)
                                when {
                                    !moved -> {
                                        arm.release(play = arm.playing)
                                        player.toggle()
                                    }
                                    // Set down on the grooves: it plays from there, as a needle does.
                                    at != null -> {
                                        arm.release(play = true)
                                        if (winds) player.seekTo((at * latest.durationMs.coerceAtLeast(0)).toLong())
                                        if (!playing) player.toggle()
                                    }
                                    // Lifted off the record: it stops.
                                    else -> {
                                        arm.release(play = false)
                                        if (playing) player.toggle()
                                    }
                                }
                                return@awaitEachGesture
                            }
                            val middle = Offset(w / 2f, w * 0.4f)
                            if (down.position.y > slotPx || (down.position - middle).getDistance() > w * 0.4f) return@awaitEachGesture
                            fun angleAt(p: Offset) = atan2(p.y - middle.y, p.x - middle.x)
                            var last = angleAt(down.position)
                            var total = 0f
                            var moved = false
                            var notch = 0
                            stage.hold()
                            touched = true
                            try {
                                while (true) {
                                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    if (!moved && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                        moved = true
                                        last = angleAt(change.position)
                                    }
                                    if (moved && winds) {
                                        val now = angleAt(change.position)
                                        val by = turned(last, now)
                                        last = now
                                        total += by
                                        stage.turn(by)
                                        wound = woundBy(total)
                                        // A tick every five seconds wound, as a ratchet gives.
                                        val at = (total / (DiscStage.TURN / 12)).toInt()
                                        if (at != notch) {
                                            notch = at
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        change.consume()
                                    }
                                }
                            } finally {
                                stage.release()
                                touched = false
                            }
                            val by = wound
                            wound = null
                            if (!moved) {
                                player.toggle()
                            } else if (by != null) {
                                player.seekTo((latest.positionMs + by).coerceIn(0, latest.durationMs.coerceAtLeast(0)))
                            }
                        }
                    },
            ) {
                // Only drawing reads the frame.
                @Suppress("UNUSED_EXPRESSION")
                armFrame
                paintTonearm(arm.angle, arm.lift, size.width, armColors, dark)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Timeline(state: ListenState, wound: Long?, onSeek: (Long) -> Unit) {
    // While the thumb is held it follows the finger, and the player moves only on letting go.
    var held by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(1)
    val position = if (wound != null) (state.positionMs + wound).coerceIn(0, duration) else state.positionMs
    val value = held ?: (position.toFloat() / duration).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp)) {
        // One thin line and a small round mark, as restrained as the rest of the page.
        val ink = Lotus.colors.ink
        val line = Lotus.colors.hairline
        if (state.live != null) {
            // The channel goes at the clock's pace: how far this recording has got is shown, and cannot be moved.
            Canvas(Modifier.fillMaxWidth().padding(vertical = 23.dp).height(2.dp)) {
                drawRect(line)
                drawRect(ink, size = Size(size.width * value, size.height))
            }
        } else {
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
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val at = held?.let { (it * duration).toLong() } ?: position
            Text(clock(at), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            Text(clock(state.durationMs), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }
    }
}

@Composable
private fun PlayButton(state: ListenState, onClick: () -> Unit) {
    val label = stringResource(if (state.playing) R.string.listen_pause else R.string.listen_play)
    val on = MaterialTheme.colorScheme.background
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(64.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(Lotus.colors.ink).semantics { contentDescription = label },
    ) {
        if (state.buffering) {
            CircularProgressIndicator(Modifier.size(26.dp), color = on, strokeWidth = 2.dp)
        } else {
            Icon(if (state.playing) LotusIcons.PauseFilled else LotusIcons.PlayFilled, null, tint = on, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
private fun SpeedChoice(speed: Float, onChoose: (Float) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.listen_speed)
    val press = rememberMenuPress()
    Box(Modifier.menuPress(press) { open = true }) {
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
        LotusMenu(expanded = open, onDismissRequest = { open = false }, press = press) {
            LISTEN_SPEEDS.forEach { s ->
                LotusMenuItem(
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
private fun SleepChoice(minutesLeft: Int?, atEnd: Boolean, onChoose: (Int?) -> Unit, onAtEnd: (Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.listen_sleep)
    val press = rememberMenuPress()
    Box(Modifier.menuPress(press) { open = true }) {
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
            when {
                atEnd -> Text(stringResource(R.string.listen_sleep_end_short), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
                minutesLeft != null -> Text(stringResource(R.string.listen_sleep_left, minutesLeft), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
            }
        }
        LotusMenu(expanded = open, onDismissRequest = { open = false }, press = press) {
            LotusMenuItem(
                text = { Text(stringResource(R.string.listen_sleep_end), fontWeight = if (atEnd) FontWeight.SemiBold else null) },
                onClick = {
                    open = false
                    onAtEnd(true)
                },
            )
            LISTEN_SLEEP.forEach { minutes ->
                LotusMenuItem(
                    text = { Text(stringResource(R.string.listen_sleep_after, minutes)) },
                    onClick = {
                        open = false
                        onChoose(minutes)
                    },
                )
            }
            if (minutesLeft != null || atEnd) {
                LotusMenuItem(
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
        text = {
            Text(
                if (now.kept) stringResource(R.string.listen_metered_kept)
                else stringResource(R.string.listen_metered_body, ceil(now.size / 1_048_576.0).toInt().coerceAtLeast(1)),
            )
        },
        confirmButton = { TextButton(onClick = player::meteredYes) { Text(stringResource(R.string.listen_metered_go)) } },
        dismissButton = { TextButton(onClick = player::meteredNo) { Text(stringResource(R.string.cancel)) } },
    )
}

/** A series as a poster: its record's painting, its name and how many recordings, and, from the player, the one on. */
private fun seriesPoster(series: ListenSeries, recording: Int?, script: ScriptDisplay): Poster = Poster(
    PosterBody.Series(
        seriesId = series.id,
        cat = script(series.cat),
        title = script(series.title),
        recordings = series.episodes.size,
        recording = recording?.let { series.episodes.getOrNull(it) }?.let { script(it.title) },
    ),
    Shared.Series(series.id, recording),
)
