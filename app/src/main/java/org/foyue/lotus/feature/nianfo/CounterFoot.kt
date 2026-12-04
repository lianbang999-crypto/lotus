package org.foyue.lotus.feature.nianfo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.foyue.lotus.R
import org.foyue.lotus.ui.BEAT_MS
import org.foyue.lotus.ui.BREATH_MS
import org.foyue.lotus.ui.Decelerate
import org.foyue.lotus.ui.beat
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.theme.Lotus

/*
 * What the counter's foot holds, drawn as things on a low table rather than buttons: a censer at its left for a timed
 * sitting and an oil lamp at its right for counting in the dark. They lie outside the counting page, so a tap meant
 * for a count never lands on them. Drawn about (0, 0) in units, within 24 of it.
 */

/** The censer: a tap offers three sticks, short, middling and long; one lit burns down as the sitting goes. */
@Composable
internal fun CenserFoot(
    endsAt: Long?,
    length: Long?,
    now: Long,
    animate: Boolean,
    onLight: (minutes: Int) -> Unit,
    onPutOut: () -> Unit,
    /** The first counter of all: the three sticks rise out of the censer once by themselves, so it is seen to hold them. */
    showOnce: Boolean = false,
    onShown: () -> Unit = {},
) {
    val tones = stageTones()
    var open by remember { mutableStateOf(false) }
    val burning = endsAt != null
    val left = if (endsAt != null && length != null && length > 0) ((endsAt - now).toFloat() / length).coerceIn(0f, 1f) else 1f
    // A stick just lit flares once at its tip.
    val flare = remember { Animatable(0f) }
    LaunchedEffect(endsAt) {
        if (endsAt != null && animate) {
            flare.snapTo(1f)
            flare.animateTo(0f, tween(BREATH_MS * 2, easing = Decelerate))
        }
    }
    val peek = remember { Animatable(0f) }
    LaunchedEffect(showOnce) {
        if (!showOnce) return@LaunchedEffect
        if (animate && !burning) {
            delay(BREATH_MS * 2L)
            peek.animateTo(1f, tween(BREATH_MS, easing = Decelerate))
            delay(BREATH_MS.toLong())
            peek.animateTo(0f, tween(BREATH_MS, easing = Decelerate))
        }
        onShown()
    }
    val leftWords = if (endsAt != null) stringResource(R.string.nianfo_timer_left, SittingTimer.minutesLeft(endsAt, now)) else null
    val label = leftWords ?: stringResource(R.string.nianfo_timer)
    Box {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            FootThing(label, onClick = { open = true }) {
                Canvas(Modifier.size(56.dp)) {
                    scale(density, density, Offset.Zero) { translate(28f, 30f) { paintCenser(tones, if (burning) left else null, flare.value, peek.value) } }
                }
            }
            // Under the censer, in the foot's quiet ink, what it is for (定時) and, while a stick burns, what is left; the
            // line is always there, so the table never moves.
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = Lotus.colors.inkFaint,
                maxLines = 1,
                modifier = Modifier.heightIn(min = 20.dp).clearAndSetSemantics {},
            )
        }
        // The sticks to choose from stand up out of a paper tray, one after another; with one burning, a fourth puts it out.
        LotusMenu(expanded = open, onDismissRequest = { open = false }, paper = { paintPaper(tones, size) }) {
            // One plain line over the sticks says what lighting one does, as nothing on the page shows the bell before it rings.
            Text(
                stringResource(R.string.nianfo_timer_how),
                style = MaterialTheme.typography.labelSmall,
                color = Lotus.colors.inkFaint,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp),
            )
            Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                SittingTimer.STICKS.forEachIndexed { i, minutes ->
                    StickChoice(minutes, i, animate) {
                        open = false
                        onLight(minutes)
                    }
                }
                if (burning) {
                    FootThing(stringResource(R.string.nianfo_timer_cancel), onClick = { open = false; onPutOut() }) {
                        Box(Modifier.size(width = 56.dp, height = 96.dp), contentAlignment = Alignment.Center) { StageMark(Cross, size = 28.dp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StickChoice(minutes: Int, order: Int, animate: Boolean, onClick: () -> Unit) {
    val tones = stageTones()
    val rise = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (animate) {
            delay(40L * order)
            rise.animateTo(1f, tween(BEAT_MS, easing = Decelerate))
        }
    }
    FootThing(stringResource(R.string.nianfo_timer_minutes, minutes), onClick = onClick) {
        Column(Modifier.width(56.dp).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(
                Modifier
                    .size(width = 32.dp, height = 70.dp)
                    .graphicsLayer {
                        translationY = (1f - rise.value) * 18.dp.toPx()
                        alpha = rise.value
                    },
            ) {
                scale(density, density, Offset.Zero) {
                    // A stick as long as its sitting, standing in a little heap of ash.
                    val h = 18f + 44f * minutes / SittingTimer.STICKS.last()
                    translate(16f, 64f) {
                        wash(oval(0f, 0f, 9f, 3f, n = 20, wob = 0.3f, p = minutes.toFloat()), tones.clay(0xFFD8D0C4))
                        brush(listOf(Offset(0f, -1f), Offset(0.3f, -1f - h)), 1.8f, tones.clay(0xFF9A6A3E), taper = 60f)
                        brush(listOf(Offset(0f, -1f), Offset(0.1f, -9f)), 1.9f, tones.clay(0xFFC24E3A), taper = 60f)
                    }
                }
            }
            Text(stringResource(R.string.nianfo_timer_stick, minutes), style = MaterialTheme.typography.labelSmall, color = Lotus.colors.inkFaint)
        }
    }
}

/** The lamp: a tap turns its flame down, and the page goes dark to count by; its name (熄燈) stands under it, as the censer's does. */
@Composable
internal fun LampFoot(animate: Boolean, onDark: () -> Unit) {
    val tones = stageTones()
    var lowering by remember { mutableStateOf(false) }
    val flame by animateFloatAsState(if (lowering) 0.12f else 1f, if (animate) tween(BREATH_MS, easing = Decelerate) else tween(0), label = "flame") {
        if (lowering) {
            lowering = false
            onDark()
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FootThing(stringResource(R.string.nianfo_quiet), onClick = { lowering = true }) {
            Canvas(Modifier.size(56.dp)) {
                scale(density, density, Offset.Zero) { translate(28f, 30f) { paintLamp(tones, flame) } }
            }
        }
        Text(
            stringResource(R.string.nianfo_lamp_off),
            style = MaterialTheme.typography.labelSmall,
            color = Lotus.colors.inkFaint,
            maxLines = 1,
            modifier = Modifier.heightIn(min = 20.dp).clearAndSetSemantics {},
        )
    }
}

/**
 * The same lamp on the dark page, out, where it stood on the table: barely there, so that the hand knows where the
 * light went. [flame] rises from nothing as a long press lights it again, just before the page comes back.
 */
@Composable
internal fun DarkLamp(flame: Float, modifier: Modifier = Modifier) {
    val tones = remember { Tones(dark = true) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(56.dp).graphicsLayer { alpha = 0.32f + 0.68f * flame }) {
            scale(density, density, Offset.Zero) { translate(28f, 30f) { paintLamp(tones, flame) } }
        }
        // Where 熄燈 stood under it on the table, how to light it again stays said the whole time it is dark, barely lit.
        Text(
            stringResource(R.string.nianfo_lamp_on),
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF6E6E6E),
            maxLines = 1,
            modifier = Modifier.heightIn(min = 20.dp).clearAndSetSemantics {},
        )
    }
}

/** Something on the foot's table: it gives a little under the finger and keeps its name for TalkBack. */
@Composable
private fun FootThing(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val give by animateFloatAsState(if (pressed) 0.92f else 1f, beat(), label = "give")
    Tip(label) {
        Box(
            Modifier
                .graphicsLayer {
                    scaleX = give
                    scaleY = give
                }
                .clip(RoundedCornerShape(16.dp))
                .clickable(interactionSource = touch, indication = null, role = Role.Button, onClickLabel = label, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

/**
 * A celadon censer on three feet, its ash pale. [left] is the stick burning in it, from 1 down to 0, or none; [flare]
 * brightens its tip as it is lit.
 */
internal fun DrawScope.paintCenser(t: Tones, left: Float?, flare: Float = 0f, peek: Float = 0f) {
    wash(oval(1f, 19.5f, 15f, 2.6f, n = 30), t.shadow, 0.12f)
    for (x in listOf(-9f, 0f, 9f)) brush(listOf(Offset(x, 14f), Offset(x * 1.12f, 19f)), 2.4f, t.line, alpha = 0.85f, taper = 6f)
    if (left != null) {
        val top = 4f - 26f * left.coerceIn(0.05f, 1f)
        brush(listOf(Offset(0f, 5f), Offset(0.4f, top)), 1.6f, t.clay(0xFF9A6A3E), taper = 60f)
        if (flare > 0f) wash(oval(0.4f, top, 4f + 3f * flare, 4f + 3f * flare, n = 16), t.clay(0xFFF2B65A), 0.35f * flare)
        wash(oval(0.4f, top, 1.3f, 1.6f, n = 12), t.clay(0xFFD9744A))
        brush(curve(Offset(0.4f, top - 2f), Offset(-3.5f, top - 6f), Offset(3.5f, top - 10f), Offset(0.5f, top - 15f), 14), 1f, t.line, alpha = 0.28f, taper = 5f)
    } else if (peek > 0f) {
        // Shown once: the three sticks, short, middling and long, stand up out of the ash.
        listOf(-4.5f to 10f, 0f to 17f, 4.5f to 25f).forEach { (x, h) ->
            brush(listOf(Offset(x, 5f), Offset(x * 1.1f, 4f - h * peek)), 1.5f, t.clay(0xFF9A6A3E), alpha = 0.85f * peek, taper = 60f)
            brush(listOf(Offset(x, 5f), Offset(x, 0.5f)), 1.6f, t.clay(0xFFC24E3A), alpha = 0.85f * peek, taper = 60f)
        }
        // The stick that leans in the ash gives way to them and comes back as they sink.
        brush(listOf(Offset(-1f, 5f), Offset(3.5f, -11f)), 1.6f, t.clay(0xFF9A6A3E), alpha = 0.8f * (1f - peek), taper = 60f)
        brush(listOf(Offset(-1f, 5f), Offset(0.2f, 0.5f)), 1.7f, t.clay(0xFFC24E3A), alpha = 0.8f * (1f - peek), taper = 60f)
    } else {
        // At rest, a stick not yet lit leans in the ash.
        brush(listOf(Offset(-1f, 5f), Offset(3.5f, -11f)), 1.6f, t.clay(0xFF9A6A3E), alpha = 0.8f, taper = 60f)
        brush(listOf(Offset(-1f, 5f), Offset(0.2f, 0.5f)), 1.7f, t.clay(0xFFC24E3A), alpha = 0.8f, taper = 60f)
    }
    val body = curve(Offset(-14f, 4f), Offset(-14f, 15f), Offset(14f, 15f), Offset(14f, 4f), 20)
    wash(body, t.clay(0xFFBFD6CC))
    wash(curve(Offset(-11f, 7f), Offset(-10f, 12f), Offset(-4f, 13f), Offset(-2f, 13f), 10) + Offset(-11f, 7f), Color.White, if (t.dark) 0.08f else 0.3f)
    brush(body + body.first(), 1.4f, t.line, alpha = 0.9f, taper = 30f)
    val rim = oval(0f, 4f, 14f, 3f, n = 32)
    wash(rim, t.clay(0xFFD8D0C4))
    brush(rim, 1.2f, t.line, closed = true, alpha = 0.85f)
}

/** An oil lamp: a celadon saucer on a stem, its wick lit; [flame] from 1 down to nothing as it is turned down. */
internal fun DrawScope.paintLamp(t: Tones, flame: Float) {
    wash(oval(0f, 19.5f, 11f, 2.4f, n = 24), t.shadow, 0.12f)
    if (flame > 0f) {
        wash(oval(0f, -6f, 15f * flame, 15f * flame, n = 30), t.clay(0xFFF2B65A), 0.12f * flame)
        val h = 13f * flame
        val w = 3.6f * flame + 0.6f
        val outer = curve(Offset(0f, 2f), Offset(-w * 1.6f, 0f), Offset(-w, -h * 0.6f), Offset(0.6f, -h), 12) +
            curve(Offset(0.6f, -h), Offset(w, -h * 0.6f), Offset(w * 1.6f, 0f), Offset(0f, 2f), 12)
        wash(outer, t.clay(0xFFEDA046))
        val inner = outer.map { Offset(it.x * 0.5f, 2f + (it.y - 2f) * 0.55f) }
        wash(inner, t.clay(0xFFFDE7A8))
    }
    brush(listOf(Offset(0f, 4f), Offset(0.2f, 1.5f)), 1.4f, t.blackRing, taper = 20f)
    val dish = curve(Offset(-13f, 3f), Offset(-11f, 9f), Offset(11f, 9f), Offset(13f, 3f), 20)
    wash(dish, t.clay(0xFFBFD6CC))
    brush(dish + dish.first(), 1.3f, t.line, alpha = 0.9f, taper = 30f)
    brush(oval(0f, 3f, 13f, 2.4f, n = 30), 1.1f, t.line, closed = true, alpha = 0.8f)
    brush(listOf(Offset(0f, 9f), Offset(0f, 17f)), 3f, t.clay(0xFFBFD6CC), taper = 60f)
    brush(listOf(Offset(-1.6f, 9f), Offset(-1.6f, 17f)), 0.9f, t.line, alpha = 0.8f, taper = 30f)
    brush(listOf(Offset(1.6f, 9f), Offset(1.6f, 17f)), 0.9f, t.line, alpha = 0.8f, taper = 30f)
    val base = oval(0f, 18f, 8f, 2.2f, n = 24)
    wash(base, t.clay(0xFFBFD6CC))
    brush(base, 1.1f, t.line, closed = true, alpha = 0.85f)
}
