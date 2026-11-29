package org.foyue.lotus.feature.nianfo

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.data.CounterMode
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.feature.pond.Place
import org.foyue.lotus.feature.pond.PondStill
import org.foyue.lotus.ui.nav.StageOrigin
import org.foyue.lotus.ui.theme.Lotus

/*
 * The 功課 page's area for the practices that are touched and played (the user, 11-13: 「放到同一個頁面，作為一個功能區域，
 * 因為都是交互遊戲」, and 「這個頁面全部用繪畫來呈現…未來可以設計其他遊戲加入」): each module one painted tile, two to a
 * row, its name small under its picture. Which are in sight is chosen here, on the page, from the painted ＋ at the
 * end, not in 設定. Each is its own practice: nothing done in one is counted, shown or rewarded in another. A new game
 * joins by an entry in [PracticeModule] and its tile.
 */

/** A module the 功課 page can hold. [key] is stored and never changes; [fixed] ones are always there. */
enum class PracticeModule(val key: String, @StringRes val title: Int, val fixed: Boolean = false) {
    Counter("counter", R.string.module_counter, fixed = true),
    Pond("pond", R.string.pond_title),
    Ledger("ledger", R.string.journal_section_reflection);

    companion object {
        fun of(key: String): PracticeModule? = entries.firstOrNull { it.key == key }
    }
}

/** What each tile shows, as it was left. */
internal class AreaState(
    /** The name of the 功課 being counted, as it is shown. */
    val name: String,
    val unit: PracticeUnit,
    /** The word of a unit of the user's own, if it is one. */
    val unitWord: String? = null,
    val mode: CounterMode,
    val today: Int,
    val goal: Int,
    val still: CounterStage,
    val pond: Pair<Place, String>?,
    val vessel: Vessel,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PracticeArea(
    shown: List<PracticeModule>,
    state: AreaState,
    anyLedger: Boolean,
    onOpen: (PracticeModule) -> Unit,
    onShow: (PracticeModule, Boolean) -> Unit,
    onDeleteLedger: () -> Unit,
) {
    var arranging by rememberSaveable { mutableStateOf(false) }
    val optional = PracticeModule.entries.filter { !it.fixed }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        val tile = (maxWidth - GAP) / 2
        FlowRow(horizontalArrangement = Arrangement.spacedBy(GAP), verticalArrangement = Arrangement.spacedBy(GAP)) {
            for (m in shown) ModuleTile(m, state, tile) { onOpen(m) }
            // The painted ＋: what can be put here, and taken away again.
            if (optional.isNotEmpty()) ArrangeTile(tile) { arranging = true }
        }
    }
    if (arranging) ArrangeSheet(optional, shown, state, anyLedger, onShow, onDeleteLedger) { arranging = false }
}

/** One module as a painted tile: its picture, and its name small under it; it opens out of itself. */
@Composable
private fun ModuleTile(m: PracticeModule, s: AreaState, size: Dp, onOpen: () -> Unit) {
    val number = remember { NumberFormat.getIntegerInstance() }
    val name = when (m) {
        PracticeModule.Counter -> LocalInterfaceScript.current(s.name)
        else -> stringResource(m.title)
    }
    val unitLabel = labelOf(s.unit, s.unitWord)
    val label = if (m == PracticeModule.Counter) stringResource(R.string.practice_window, name, number.format(s.today), unitLabel) else name
    Tile(size, label, onOpen, picture = { ModulePicture(m, s) }) {
        Text(name, style = MaterialTheme.typography.titleSmall, color = Lotus.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        // The counter's own: today's, only once there is some.
        if (m == PracticeModule.Counter && s.today > 0) {
            Text("${number.format(s.today)} $unitLabel", style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, maxLines = 1)
        }
    }
}

/** A module's painting, as it was left: the counter's way of telling, the pond's water with its own fish, the 功過格's empty vessel. */
@Composable
private fun BoxScope.ModulePicture(m: PracticeModule, s: AreaState) {
    when (m) {
        PracticeModule.Counter -> {
            LaunchedEffect(s.still, s.today) { s.still.setCount(s.today) }
            CounterCanvas(s.still, s.mode, animate = false, modifier = Modifier.fillMaxSize())
        }
        PracticeModule.Pond -> {
            val now = remember { java.time.LocalDateTime.now() }
            val (place, fish) = s.pond ?: (Place.Pond to org.foyue.lotus.feature.pond.stillFishOf(Place.Pond))
            Box(Modifier.size(118.dp).clip(CircleShape).border(1.5.dp, Lotus.colors.inkFaint, CircleShape)) {
                PondStill(Modifier.fillMaxSize(), place = place, fish = fish, month = now.monthValue, hour = now.hour)
            }
            // The pond's own water painted ahead, so the page opening out of this tile finds it there.
            org.foyue.lotus.feature.pond.WarmPond(place)
        }
        PracticeModule.Ledger -> {
            val dark = Lotus.colors.paper.luminance() < 0.5f
            Canvas(Modifier.fillMaxSize()) { paintEmptyVessel(s.vessel, dark) }
            // Its page's picture painted ahead, so the page opening out of this tile finds it there.
            WarmLedger()
        }
    }
}

@Composable
private fun Tile(size: Dp, label: String, onClick: () -> Unit, ground: Boolean = true, picture: @Composable BoxScope.() -> Unit, words: @Composable () -> Unit) {
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val shape = RoundedCornerShape(24.dp)
    // Pressed, the painting gives a little under the finger, as paper does, and opens on letting go; no ripple.
    val touch = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val sink by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) PRESSED_SCALE else 1f,
        androidx.compose.animation.core.tween(if (pressed) org.foyue.lotus.ui.BEAT_MS / 2 else org.foyue.lotus.ui.BEAT_MS, easing = org.foyue.lotus.ui.Decelerate),
        label = "tile",
    )
    Column(
        Modifier
            .width(size)
            .graphicsLayer {
                scaleX = sink
                scaleY = sink
            }
            .clip(shape)
            .then(if (ground) Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow) else Modifier)
            .onGloballyPositioned { placed[0] = it }
            .clickable(interactionSource = touch, indication = null, role = Role.Button) {
                // The page opens out of this tile, and goes back into it.
                placed[0]?.takeIf { it.isAttached }?.let { c ->
                    val at = c.boundsInRoot().center
                    val page = c.findRootCoordinates().size
                    StageOrigin.value = TransformOrigin(at.x / page.width, at.y / page.height)
                }
                onClick()
            }
            .semantics(mergeDescendants = true) { contentDescription = label }
            .padding(top = 12.dp, bottom = 14.dp, start = 10.dp, end = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(PICTURE), contentAlignment = Alignment.Center, content = picture)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.heightIn(min = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) { words() }
    }
}

/** How far a tile gives under a finger. */
private const val PRESSED_SCALE = 0.95f

/** The painted ＋ at the area's end: a round drawn open with a brush, a cross in it. */
@Composable
private fun ArrangeTile(size: Dp, onClick: () -> Unit) {
    val label = stringResource(R.string.module_arrange)
    val dark = Lotus.colors.paper.luminance() < 0.5f
    // No ground behind it: an empty place, not another module.
    Tile(size, label, onClick, ground = false, picture = {
        Canvas(Modifier.size(84.dp)) {
            val t = Tones(dark)
            scale(density, density, Offset.Zero) {
                translate(42f, 42f) {
                    brush(oval(0f, 0f, 34f, 34f, n = 60, wob = 0.6f, p = 2f), 1.8f, t.line, closed = true, breath = 8f, alpha = 0.55f)
                    brush(listOf(Offset(-12f, 0.5f), Offset(12f, -0.5f)), 2.4f, t.line, taper = 20f, alpha = 0.7f)
                    brush(listOf(Offset(0.5f, -12f), Offset(-0.5f, 12f)), 2.4f, t.line, taper = 20f, alpha = 0.7f)
                }
            }
        }
    }) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = Lotus.colors.inkSoft, maxLines = 1)
    }
}

/**
 * What may be in the area, each as its painting: one in sight wears a ring and a tick, a tap puts it there or away.
 * Put away, the 功過格 keeps what it holds; only then can that be let go of for good (asked once).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ArrangeSheet(
    optional: List<PracticeModule>,
    shown: List<PracticeModule>,
    state: AreaState,
    anyLedger: Boolean,
    onShow: (PracticeModule, Boolean) -> Unit,
    onDeleteLedger: () -> Unit,
    onDismiss: () -> Unit,
) {
    var erasing by rememberSaveable { mutableStateOf(false) }
    val dark = Lotus.colors.paper.luminance() < 0.5f
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                for (m in optional) {
                    val on = m in shown
                    val name = stringResource(m.title)
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(role = Role.Checkbox) { onShow(m, !on) }
                            .semantics(mergeDescendants = true) { contentDescription = name; selected = on }
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(112.dp).graphicsLayer { alpha = if (on) 1f else 0.5f }, contentAlignment = Alignment.Center) {
                            ModulePicture(m, state)
                            // In sight: a tick drawn by brush at its foot.
                            if (on) {
                                val ground = MaterialTheme.colorScheme.surfaceContainerLowest
                                Canvas(Modifier.size(28.dp).align(Alignment.BottomEnd)) {
                                    val t = Tones(dark)
                                    scale(density, density, Offset.Zero) {
                                        drawCircle(ground, 13f, Offset(14f, 14f))
                                        brush(oval(14f, 14f, 12.5f, 12.5f, n = 30, wob = 0.3f), 1.2f, t.line, closed = true, alpha = 0.6f)
                                        brush(listOf(Offset(8f, 14.5f), Offset(12.5f, 19f), Offset(20.5f, 9f)), 2f, t.line, taper = 20f)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(name, style = MaterialTheme.typography.titleSmall, color = if (on) Lotus.colors.ink else Lotus.colors.inkFaint)
                    }
                }
            }
            // The 功過格 put away and still holding something: that can be let go of for good, here and only here.
            if (PracticeModule.Ledger !in shown && anyLedger) {
                Spacer(Modifier.height(18.dp))
                Text(
                    stringResource(R.string.settings_ledger_delete),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Lotus.colors.fault,
                    modifier = Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { erasing = true }.padding(12.dp),
                )
            }
        }
    }
    if (erasing) {
        AlertDialog(
            onDismissRequest = { erasing = false },
            title = { Text(stringResource(R.string.settings_ledger_delete_title)) },
            text = { Text(stringResource(R.string.settings_ledger_delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    erasing = false
                    onDeleteLedger()
                }) { Text(stringResource(R.string.delete), color = Lotus.colors.fault) }
            },
            dismissButton = { TextButton(onClick = { erasing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private val GAP = 12.dp
private val PICTURE = 128.dp
