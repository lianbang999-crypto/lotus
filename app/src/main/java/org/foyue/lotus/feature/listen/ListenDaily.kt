package org.foyue.lotus.feature.listen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.core.Lunar
import org.foyue.lotus.ui.components.FloatingCircle
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.components.rememberMenuPress
import org.foyue.lotus.ui.theme.Lotus
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/** The kind's name on the wall: plain words on white; under 敦煌 a serif in 赭石 and a row of beads after it. */
@Composable
internal fun KindHeader(text: String) {
    val style = LocalListenStyle.current
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (style.wall) {
            Text(text, style = MaterialTheme.typography.titleSmall.copy(fontFamily = style.face), color = style.ochre)
            Canvas(Modifier.weight(1f).height(BEAD_RULE_HEIGHT)) { beadRule(style.ochre.copy(alpha = 0.32f), density) }
        } else {
            Text(text, style = MaterialTheme.typography.labelLarge, color = Lotus.colors.inkFaint)
        }
    }
}

/** The one action in 聽's bar: a round fan that opens the looks, the one in use ticked. */
@Composable
internal fun LookChoice() {
    val settings = LocalAppContainer.current.settings
    val look = rememberListenLook()
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    val press = rememberMenuPress()
    val label = stringResource(R.string.listen_look)
    Box(Modifier.menuPress(press) { open = true }) {
        Tip(label) {
            FloatingCircle(onClick = { open = true }, Modifier.semantics { contentDescription = label }) {
                Icon(LotusIcons.Fan, null, modifier = Modifier.size(22.dp))
            }
        }
        LotusMenu(expanded = open, onDismissRequest = { open = false }, press = press) {
            listOf(ListenLook.Plain to R.string.listen_look_plain, ListenLook.Dunhuang to R.string.listen_look_dunhuang).forEach { (each, name) ->
                LotusMenuItem(
                    text = { Text(stringResource(name)) },
                    checked = each == look,
                    onClick = {
                        open = false
                        scope.launch { settings.setListenLook(each.key) }
                    },
                )
            }
        }
    }
}

/**
 * 晝夜六時 as a museum's card for the day (每日一畫): a strip of painting above, which drifts slowly while the
 * channel plays and takes the light of the watch; under it its caption, the day large with its weekday, the
 * year and the lunar date, the watch written down a framed slip as a seal is, and what is on. A tap tunes in and
 * opens the player.
 */
@Composable
internal fun DailyCard(schedule: LiveSchedule, state: ListenState, player: ListenPlayer, onOpenPlayer: () -> Unit) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val spot = remember(schedule, now) { schedule.at(now) } ?: return
    val on = state.live != null
    var opening by remember { mutableStateOf(false) }
    LaunchedEffect(on, opening) {
        if (on && opening) {
            opening = false
            onOpenPlayer()
        }
    }
    val style = LocalListenStyle.current
    val script = LocalScript.current
    val words = LocalInterfaceScript.current
    val face = style.face
    val shape = RoundedCornerShape(18.dp)
    // The card is the channel's, so its day is the one its watch is in: away from China the two would otherwise part.
    val today = remember(now / 60_000) { chinaDay(now) }
    val lunar = remember(today) { Lunar.of(today) }
    val weekday = remember(today) { today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.TRADITIONAL_CHINESE) }
    val watch = watchName(spot.watch)
    val tuneIn = stringResource(R.string.listen_live)
    Column(
        Modifier
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, Lotus.colors.hairline, shape)
            .clickable(role = Role.Button) {
                if (on) {
                    onOpenPlayer()
                } else {
                    opening = true
                    player.playLive(schedule)
                }
            }
            .semantics(mergeDescendants = true) {},
    ) {
        MuralStrip(spot.watch, playing = on && state.playing, modifier = Modifier.fillMaxWidth().aspectRatio(MURAL_ASPECT))
        Column(Modifier.padding(start = 20.dp, end = 18.dp, top = 12.dp, bottom = 16.dp)) {
            Text(
                words(paintingName(Label.Birds)) + "　" + tuneIn + "　" + stringResource(R.string.listen_live_hours),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = face, fontWeight = FontWeight.Medium),
                color = Lotus.colors.inkSoft,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        // The day as the card prints it, large: the page's one figure.
                        Text(
                            today.dayOfMonth.toString(),
                            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = face, fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.Normal),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(words(weekday), style = MaterialTheme.typography.bodyLarge.copy(fontFamily = face), modifier = Modifier.padding(bottom = 6.dp))
                    }
                    Text(
                        "%d/%02d".format(today.year, today.monthValue) + (lunar?.let { "　" + words(it.yearName) + "｜" + words(it.name) } ?: ""),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = face),
                        color = style.ochre,
                    )
                }
                // The watch, written down a framed slip, as the card's own seal stands.
                Column(
                    Modifier
                        .border(1.dp, style.ochre.copy(alpha = 0.7f), RoundedCornerShape(2.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .clearAndSetSemantics { contentDescription = watch },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    watch.forEach { ch ->
                        Text(ch.toString(), style = MaterialTheme.typography.titleLarge.copy(fontFamily = face, fontWeight = FontWeight.Normal), color = style.ochre)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Lotus.colors.hairline))
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (on) SpinningDisc(LIVE_RECORD, 32.dp, player.spin, state.playing) else Disc(LIVE_RECORD, 32.dp)
                Text(
                    script(spot.series.title) + " · " + script(spot.episode.title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Lotus.colors.inkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** How wide the strip is for its height. */
internal const val MURAL_ASPECT = 2.4f

/** One drift across and back, in seconds: slow enough that it is felt rather than watched. */
private const val DRIFT_SECONDS = 90f

/**
 * Each watch its own painting of the birds of 晝夜六時 (drawn in ChatGPT in the murals' hand, `listen_mural_*`):
 * 晨朝's cranes rising in the first light, 日中's peacock under the jewelled trees, 日沒's setting sun, 初夜's new
 * moon, 中夜's full moon over the sleeping birds, 後夜's first pale line of day.
 */
internal val WATCH_MURALS = intArrayOf(
    R.drawable.listen_mural_dawn,
    R.drawable.listen_mural_noon,
    R.drawable.listen_mural_dusk,
    R.drawable.listen_mural_evening,
    R.drawable.listen_mural_midnight,
    R.drawable.listen_mural_late,
)

/** How much of the painting's width the strip shows at once, so that there is room to drift. */
private const val SHOWN = 0.84f

/**
 * The channel's painting as a strip: while it plays it drifts slowly sideways, as the camera goes along a wall;
 * still, it rests in the middle. Under "remove animations" it never moves.
 */
@Composable
internal fun MuralStrip(watch: Int, playing: Boolean, modifier: Modifier = Modifier) {
    val res = LocalContext.current.resources
    val id = WATCH_MURALS[watch.coerceIn(0, WATCH_MURALS.lastIndex)]
    val image = remember(id) { DiscImages.picture(res, id) }
    val still = rememberAnimationsOff()
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, still) {
        if (!playing || still) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos {
                if (last != 0L) phase = (phase + (it - last) / 1e9f / DRIFT_SECONDS) % 1f
                last = it
            }
        }
    }
    Canvas(modifier) {
        val drift = sin(2 * PI.toFloat() * phase)
        val (src, srcSize) = stripOf(image, size.width / size.height, drift)
        drawImage(image, srcOffset = src, srcSize = srcSize, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
    }
}

/** The part of [image] the strip shows, [aspect] wide for its height, [drift] (−1 to 1) of the way to either side. */
internal fun stripOf(image: ImageBitmap, aspect: Float, drift: Float): Pair<IntOffset, IntSize> =
    stripOf(image.width, image.height, aspect, drift)

internal fun stripOf(width: Int, height: Int, aspect: Float, drift: Float): Pair<IntOffset, IntSize> {
    var w = width * SHOWN
    var h = w / aspect
    if (h > height) {
        h = height.toFloat()
        w = h * aspect
    }
    val room = (width - w) / 2
    val left = ((width - w) / 2 + drift.coerceIn(-1f, 1f) * room).toInt().coerceIn(0, (width - w).toInt().coerceAtLeast(0))
    val top = ((height - h) / 2).toInt().coerceAtLeast(0)
    return IntOffset(left, top) to IntSize(w.toInt(), h.toInt())
}
