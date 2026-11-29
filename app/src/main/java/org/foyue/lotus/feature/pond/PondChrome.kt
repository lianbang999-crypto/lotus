package org.foyue.lotus.feature.pond

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.background
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.foyue.lotus.R
import org.foyue.lotus.feature.nianfo.Tones
import org.foyue.lotus.feature.nianfo.brush
import org.foyue.lotus.feature.nianfo.curve
import org.foyue.lotus.feature.nianfo.oval
import org.foyue.lotus.feature.nianfo.paintBloom
import org.foyue.lotus.feature.nianfo.wash
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.theme.Lotus

/*
 * The pond's pages wear their own bar, drawn in the pond's hand, and as little of it as can be: back, a paper disc with
 * a brush arrow on it, and on the right only what that page needs (the pond's sound, the market's coins). Everything
 * else lives in the picture itself. No words on them: each keeps its name for TalkBack and shows it on a long press.
 */

@Composable
internal fun rememberTones(): Tones {
    val dark = Lotus.colors.paper.luminance() < 0.5f
    return remember(dark) { Tones(dark) }
}

/** The pond's bar: back on the left, and [end], what the page keeps on the right. */
@Composable
internal fun PondBar(onBack: () -> Unit, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}) {
    val tones = rememberTones()
    Row(modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        DrawnButton(stringResource(R.string.back), onBack) { paintBack(tones) }
        Spacer(Modifier.weight(1f))
        end()
    }
}

/** A round paper button with a picture on it, 52dp, giving a little under the finger. */
@Composable
internal fun DrawnButton(
    label: String,
    onClick: () -> Unit,
    on: Boolean? = null,
    longLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    paint: DrawScope.() -> Unit,
) {
    val tones = rememberTones()
    // What TalkBack says of a button that is on or off, in the interface's own words, not in English.
    val state = on?.let { stringResource(if (it) R.string.stage_on else R.string.stage_off) }
    Tip(label) {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = label,
                    onLongClickLabel = longLabel,
                    onLongClick = onLongClick,
                    onClick = onClick,
                )
                .semantics {
                    contentDescription = label
                    if (state != null) stateDescription = state
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                scale(density, density, Offset.Zero) {
                    translate(26f, 26f) {
                        paintDisc(tones, 22f)
                        paint()
                    }
                }
            }
        }
    }
}

/** A round of paper with a brush ring, the ground of a drawn button. */
internal fun DrawScope.paintDisc(t: Tones, r: Float) {
    wash(oval(1.5f, 2.5f, r, r, n = 40), t.shadow, 0.12f)
    val disc = oval(0f, 0f, r, r, n = 50, wob = 0.4f, p = 2f)
    wash(disc, if (t.dark) t.clay(0xFF3A3530) else androidx.compose.ui.graphics.Color(0xFFFBF7EF))
    brush(disc, 1.6f, t.line, closed = true, phase = 1f, breath = 6f, alpha = 0.85f)
}

/** Back: an arrow written with the brush, the shaft first, then the head in two strokes. */
internal fun DrawScope.paintBack(t: Tones) {
    brush(listOf(Offset(8f, 0.5f), Offset(0f, 0f), Offset(-9f, -0.5f)), 2.6f, t.line, taper = 4f)
    brush(curve(Offset(-9f, 0f), Offset(-6f, -2.5f), Offset(-3.5f, -5f), Offset(-1.5f, -8f), 8), 2.4f, t.line, taper = 4f)
    brush(curve(Offset(-9f, 0f), Offset(-6f, 2.5f), Offset(-3.5f, 5f), Offset(-1.5f, 8f), 8), 2.4f, t.line, taper = 4f)
}

private const val TAU = (2 * PI).toFloat()

/*
 * Small pictures, each in a 48 by 48 box, its centre at (24, 24).
 */

/** 市場: a little stall, its striped awning over a counter, basins on it with a fish in each, and a sack of food. */
internal fun DrawScope.pictureMarket(t: Tones, @Suppress("UNUSED_PARAMETER") on: Boolean, night: Boolean = false) {
    // At night the stall's back is dusk, and its lantern lit.
    if (night) wash(listOf(Offset(5f, 16f), Offset(43f, 16f), Offset(43f, 36f), Offset(5f, 36f)), t.clay(0xFF2E3A48), 0.22f)
    translate(4f, 8f) {
        scale(0.5f, 0.5f, Offset.Zero) {
            paintPoles(t, 80f, 18f, 58f)
            paintAwning(t, 80f, 20f)
            paintCounter(t, 80f, 56f, 14f)
        }
    }
    // Two shallow basins on the counter, seen from the side, a fish's tail flicked up out of one; then the sack of food.
    for ((x, w) in listOf(10.5f to 6.4f, 22.5f to 5.4f)) {
        val body = listOf(Offset(x - w, 34f), Offset(x - w * 0.8f, 37.4f), Offset(x, 38.4f), Offset(x + w * 0.8f, 37.4f), Offset(x + w, 34f))
        wash(body, t.clay(0xFFC9D6CE))
        brush(body, 0.8f, t.line, alpha = 0.8f, taper = 20f)
        val top = oval(x, 34f, w, 1.6f, n = 24)
        wash(top, t.water(0xFFDCEBE9))
        brush(top, 0.7f, t.line, closed = true, alpha = 0.8f)
    }
    brush(listOf(Offset(9.6f, 33.6f), Offset(10.4f, 31f), Offset(9.2f, 29.4f)), 1.3f, t.clay(0xFFD9744A), taper = 30f)
    brush(listOf(Offset(10.4f, 31f), Offset(12f, 29.6f)), 1.1f, t.clay(0xFFD9744A), taper = 30f)
    translate(34f, 35f) { paintSack(t, 13f) }
    if (night) translate(24f, 13f) { scale(0.28f, 0.28f, Offset.Zero) { paintLantern(t, 0f, 0f) } }
}

/** 為牠們念佛: a mala, its beads round a ring with the guru bead below. */
internal fun DrawScope.pictureRecite(t: Tones, @Suppress("UNUSED_PARAMETER") on: Boolean) {
    for (k in 0 until 18) {
        val a = TAU * k / 18f - PI.toFloat() / 2f
        val x = 24f + cos(a) * 15f
        val y = 22f + sin(a) * 15f
        wash(oval(x, y, 2.6f, 2.6f, n = 12), t.clay(0xFFA9774B))
        brush(oval(x, y, 2.6f, 2.6f, n = 12), 0.7f, t.line, closed = true, alpha = 0.7f)
    }
    wash(oval(24f, 40f, 3.4f, 3.4f, n = 14), t.clay(0xFF8C5A33))
    brush(listOf(Offset(24f, 43f), Offset(23f, 47f)), 1.6f, t.clay(0xFFC24E3A), taper = 20f)
}

/** 回向: a lotus open. */
internal fun DrawScope.pictureDedicate(t: Tones, @Suppress("UNUSED_PARAMETER") on: Boolean) {
    paintBloom(t, 24f, 34f, 0.6f)
}

/** 開示: a thread-bound book, closed, its title slip on the cover. */
internal fun DrawScope.pictureTalks(t: Tones, @Suppress("UNUSED_PARAMETER") on: Boolean) {
    val cover = listOf(Offset(11f, 7f), Offset(37f, 7f), Offset(37f, 41f), Offset(11f, 41f))
    wash(oval(25f, 43f, 14f, 2.5f, n = 20), t.shadow, 0.15f)
    wash(cover, t.clay(0xFF4F6E8A))
    brush(cover, 1.3f, t.line, closed = true, breath = 4f)
    wash(listOf(Offset(26f, 11f), Offset(32f, 11f), Offset(32f, 30f), Offset(26f, 30f)), t.clay(0xFFF3E9D2))
    for (y in listOf(12f, 20f, 28f, 36f)) brush(listOf(Offset(11f, y), Offset(15f, y)), 0.9f, t.clay(0xFFEDE3CE), taper = 30f)
    brush(listOf(Offset(15f, 7f), Offset(15f, 41f)), 0.8f, t.line, alpha = 0.6f, taper = 30f)
}

/** 音效: a drop on the water and its rings; off, the drop alone, pale. */
internal fun DrawScope.pictureSound(t: Tones, on: Boolean) {
    val a = if (on) 1f else 0.35f
    val drop = curve(Offset(24f, 10f), Offset(29f, 18f), Offset(30f, 24f), Offset(24f, 26f), 10) +
        curve(Offset(24f, 26f), Offset(18f, 24f), Offset(19f, 18f), Offset(24f, 10f), 10)
    wash(drop, t.water(0xFF9CC3C6), a)
    brush(drop, 1.2f, t.line, closed = true, alpha = a)
    if (on) for (k in 0..1) brush(oval(24f, 36f, 9f + k * 7f, 3f + k * 2f, n = 30), 1.1f, t.waterLine, closed = true, alpha = 0.9f - k * 0.3f)
}

/** 去商店: the shop's cloth bag, its neck tied, a coin before it. */
internal fun DrawScope.paintBag(t: Tones) {
    val body = curve(Offset(-5f, -6f), Offset(-12f, -2f), Offset(-12f, 9f), Offset(0f, 9.5f), 12) +
        curve(Offset(0f, 9.5f), Offset(12f, 9f), Offset(12f, -2f), Offset(5f, -6f), 12)
    wash(body, t.clay(0xFFE7D4AF))
    brush(body, 1.5f, t.line, closed = true, breath = 4f)
    val neck = oval(0f, -8f, 5.5f, 2.6f, n = 20, wob = 0.3f, p = 1f)
    wash(neck, t.clay(0xFFD9C29A))
    brush(neck, 1.2f, t.line, closed = true)
    brush(listOf(Offset(-4f, -6f), Offset(0f, -5f), Offset(4f, -6f)), 1.5f, t.clay(0xFFC24E3A), taper = 20f)
    translate(5.5f, 5f) { paintCoin(t, 4.2f) }
}

/** 再試一次: a ring written in one stroke, left a little open, its end turned back as an arrow. */
internal fun DrawScope.paintAgain(t: Tones) {
    val ring = oval(0f, 0f, 9f, 9f, from = -1.2f, to = 4.3f, n = 30)
    brush(ring, 2.4f, t.line, taper = 6f, breath = 3f)
    val end = ring.last()
    brush(listOf(end, Offset(end.x + 5f, end.y - 1f)), 2.2f, t.line, taper = 4f)
    brush(listOf(end, Offset(end.x + 0.5f, end.y - 5.5f)), 2.2f, t.line, taper = 4f)
}

/** The mark on a tag's back: a tick written with the brush, in a 18 by 18 box. */
internal fun DrawScope.paintTick(t: Tones) {
    brush(curve(Offset(3f, 9.5f), Offset(5f, 11f), Offset(6.5f, 13f), Offset(7.5f, 14.5f), 8) +
        curve(Offset(7.5f, 14.5f), Offset(9.5f, 10f), Offset(12.5f, 6f), Offset(16f, 3f), 10), 2.4f, t.clay(0xFFB0412E), taper = 5f)
}

/** A set's one free pail: the pail with a red cord tied in a bow on its rope, a fish's tail out of the water. */
internal fun DrawScope.paintGiftPail(t: Tones) {
    translate(0f, 9f) { paintPailSide(t, 22f) }
    val red = t.clay(0xFFC24E3A)
    for (side in listOf(-1f, 1f)) brush(oval(side * 3.6f, -18.5f, 3.6f, 2.3f, n = 20, wob = 0.2f, p = side), 1.4f, red, closed = true)
    brush(listOf(Offset(-0.8f, -17.5f), Offset(-2.8f, -12.5f)), 1.4f, red, taper = 20f)
    brush(listOf(Offset(0.8f, -17.5f), Offset(3.2f, -13f)), 1.4f, red, taper = 20f)
}

/**
 * The game's one way of saying something: one line on a paper pill, coming up and going on the beat, the last words
 * kept while it goes so that it never goes blank on the way out. The pond, the market and its cards all speak so.
 */
@androidx.compose.runtime.Composable
internal fun PondWords(text: String?, modifier: Modifier = Modifier, onTap: (() -> Unit)? = null, tapLabel: String? = null) {
    var shown by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    if (text != null) shown = text
    androidx.compose.animation.AnimatedVisibility(
        visible = text != null,
        modifier = modifier,
        enter = androidx.compose.animation.fadeIn(org.foyue.lotus.ui.beat()) + androidx.compose.animation.slideInVertically(org.foyue.lotus.ui.beat()) { it / 2 },
        exit = androidx.compose.animation.fadeOut(org.foyue.lotus.ui.beat()) + androidx.compose.animation.slideOutVertically(org.foyue.lotus.ui.beat()) { it / 2 },
    ) {
        androidx.compose.material3.Text(
            shown,
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = org.foyue.lotus.ui.theme.Lotus.colors.ink,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .shadow(6.dp, androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLowest)
                .then(
                    if (onTap != null) {
                        Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = tapLabel, onClick = onTap)
                    } else {
                        Modifier
                    },
                )
                .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }
                .padding(horizontal = 18.dp, vertical = 12.dp),
        )
    }
}
