package org.foyue.lotus.feature.nianfo

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusRequester
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.sin
import androidx.compose.ui.graphics.drawscope.rotate
import org.foyue.lotus.feature.pond.paintBack
import org.foyue.lotus.feature.pond.paintDisc
import org.foyue.lotus.feature.pond.paintTick
import org.foyue.lotus.feature.pond.pictureSound
import org.foyue.lotus.feature.pond.pictureTalks
import org.foyue.lotus.ui.beat
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.theme.Lotus

/*
 * The counter's and the 功過格's own controls, painted in the 功過格's hand as the 放生池's are: a round of paper with a
 * brush ring, and on it a small picture written with the same brush. No icon from the app's set is used on these
 * pages; each control keeps its name for TalkBack and shows it on a long press. A picture is drawn about the point
 * (0, 0) and fits within 11 units of it, so that the same picture serves a 52dp button and a 24dp menu row.
 */

/** A picture for a control: [on] is false for a switch that is off, which draws itself paler. */
internal typealias StagePicture = DrawScope.(t: Tones, on: Boolean) -> Unit

@Composable
internal fun stageTones(): Tones {
    val dark = Lotus.colors.paper.luminance() < 0.5f
    return remember(dark) { Tones(dark) }
}

/** A round paper button with a picture on it, giving a little under the finger, on the app's beat. */
@Composable
internal fun PaperButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    on: Boolean = true,
    picture: StagePicture,
) {
    val tones = stageTones()
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val give by animateFloatAsState(if (pressed) 0.92f else 1f, beat(), label = "give")
    Tip(label) {
        Box(
            modifier
                .size(size)
                .graphicsLayer {
                    scaleX = give
                    scaleY = give
                }
                .clip(CircleShape)
                .clickable(interactionSource = touch, indication = null, role = Role.Button, onClickLabel = label, onClick = onClick)
                .semantics { contentDescription = label },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val units = size.value
                scale(density, density, Offset.Zero) {
                    translate(units / 2f, units / 2f) {
                        val r = units / 2f - 4f
                        paintDisc(tones, r)
                        val k = r / 22f
                        scale(k, k, Offset.Zero) { picture(tones, on) }
                    }
                }
            }
        }
    }
}

/** A picture on its own, with no paper under it, in a box [size] wide: a menu row's, or a line's at the foot. */
@Composable
internal fun StageMark(picture: StagePicture, modifier: Modifier = Modifier, size: Dp = 24.dp, on: Boolean = true) {
    val tones = stageTones()
    Canvas(modifier.size(size)) {
        val units = size.value
        scale(density, density, Offset.Zero) {
            translate(units / 2f, units / 2f) {
                val k = units / 24f
                scale(k, k, Offset.Zero) { picture(tones, on) }
            }
        }
    }
}

/**
 * Paper under a menu or a slip: a wash a little off true at its edges, and one brush line round it, left a little open
 * at its foot as a long closed line is in this hand.
 */
internal fun DrawScope.paintPaper(t: Tones, size: Size, radius: Float = 16f * density) {
    val w = size.width
    val h = size.height
    val r = min(radius, min(w, h) / 2f)
    val edge = roundedOutline(w, h, r)
    wash(edge.map { it + Offset(0f, 2f * density) }, t.shadow, 0.10f)
    wash(edge, paperOf(t))
    brush(edge.dropLast(4), 1.4f * density, t.line, alpha = 0.7f, breath = 5f, taper = 30f)
}

internal fun paperOf(t: Tones) = if (t.dark) t.clay(0xFF3A3530) else Color(0xFFFBF7EF)

private fun roundedOutline(w: Float, h: Float, r: Float): List<Offset> {
    val points = ArrayList<Offset>()
    val corners = listOf(Offset(w - r, r) to -Math.PI / 2, Offset(w - r, h - r) to 0.0, Offset(r, h - r) to Math.PI / 2, Offset(r, r) to Math.PI)
    for ((c, from) in corners) {
        for (i in 0..8) {
            val a = from + Math.PI / 2 * i / 8
            points += Offset(c.x + (r * Math.cos(a)).toFloat(), c.y + (r * Math.sin(a)).toFloat())
        }
    }
    // Start at the foot's middle, so that the line's open end lies there.
    val start = points.indexOfFirst { it.y >= h - 0.5f && it.x <= w / 2f }.coerceAtLeast(0)
    return points.drop(start) + points.take(start) + points[start]
}

/* The pictures. */

internal val Back: StagePicture = { t, _ -> paintBack(t) }

/** 更多: three dots of ink, one above another. */
internal val More: StagePicture = { t, _ ->
    for (y in listOf(-7f, 0f, 7f)) wash(oval(0f, y, 2.1f, 2.1f, n = 14, wob = 0.2f, p = y), t.line)
}

/** 撤銷: one stroke curling back over itself, the way it came, its end an arrowhead written in two strokes. */
internal val TakeBack: StagePicture = { t, _ ->
    val stroke = curve(Offset(8f, 7f), Offset(9.5f, -5f), Offset(-1f, -9.5f), Offset(-7.5f, -2f), 16)
    brush(stroke, 2.4f, t.line, taper = 5f, breath = 3f)
    val tip = stroke.last()
    val before = stroke[stroke.size - 3]
    val d = (before - tip).let { it / it.getDistance() }
    for (turn in listOf(0.7f, -0.7f)) {
        val c = kotlin.math.cos(turn)
        val s = kotlin.math.sin(turn)
        val arm = Offset(d.x * c - d.y * s, d.x * s + d.y * c) * 6f
        brush(listOf(tip, tip + arm), 2.2f, t.line, taper = 4f)
    }
}

/** 停止: two strokes crossed. */
internal val Cross: StagePicture = { t, _ ->
    brush(listOf(Offset(-6f, -6f), Offset(0f, 0f), Offset(6.5f, 6f)), 2.2f, t.line, taper = 4f)
    brush(listOf(Offset(6f, -6.5f), Offset(0f, 0f), Offset(-6f, 6f)), 2.2f, t.line, taper = 4f)
}

/** The way a sitting ends, drawn up: one stroke bent like a petal's tip. */
internal val Upward: StagePicture = { t, _ ->
    brush(curve(Offset(-7f, 3.5f), Offset(-4f, 1f), Offset(-2f, -2f), Offset(0f, -3.5f), 8) + curve(Offset(0f, -3.5f), Offset(2f, -2f), Offset(4f, 1f), Offset(7f, 3.5f), 8), 1.8f, t.line, taper = 4f)
}

/** Opens a list: the same stroke, bent down. */
internal val Downward: StagePicture = { t, _ -> scale(0.8f, -0.8f, Offset.Zero) { Upward(t, true) } }

/** 定時: a stick of incense standing in a small celadon censer, its tip lit. */
internal val Incense: StagePicture = { t, _ -> paintIncense(t, 1f) }

/** The incense of a timed sitting, [left] of it still to burn, from 1 down to 0: a stick in its censer, the tip lit. */
internal fun DrawScope.paintIncense(t: Tones, left: Float) {
    val top = 5f - 15f * left.coerceIn(0.06f, 1f)
    // The stick, then its glowing tip and a breath of smoke above it.
    brush(listOf(Offset(0f, 6f), Offset(0f, top)), 1.3f, t.clay(0xFF9A6A3E), taper = 60f)
    wash(oval(0f, top, 1.1f, 1.3f, n = 12), t.clay(0xFFD9744A))
    brush(curve(Offset(0f, top - 1.5f), Offset(-2.5f, top - 4f), Offset(2.5f, top - 6f), Offset(0.5f, top - 9f), 10), 0.8f, t.line, alpha = 0.3f, taper = 6f)
    // The censer: a low bowl on a foot.
    val bowl = curve(Offset(-7f, 5f), Offset(-6.5f, 10f), Offset(6.5f, 10f), Offset(7f, 5f), 14)
    wash(bowl, t.clay(0xFFBFD6CC))
    brush(bowl + bowl.first(), 1.1f, t.line, alpha = 0.85f, taper = 30f)
    brush(oval(0f, 5f, 7f, 1.4f, n = 24), 0.9f, t.line, closed = true, alpha = 0.7f)
    brush(listOf(Offset(-3f, 10.5f), Offset(3f, 10.5f)), 1.2f, t.line, alpha = 0.8f, taper = 20f)
}

/** 靜默計數: a crescent moon, washed pale gold. */
internal val Moon: StagePicture = { t, _ ->
    val outer = oval(0f, 0f, 8.5f, 8.5f, from = 0.9f, to = 6.283f - 0.9f, n = 30)
    val inner = curve(outer.last(), Offset(-0.5f, -4.5f), Offset(-0.5f, 4.5f), outer.first(), 14)
    val crescent = outer + inner
    wash(crescent, t.clay(0xFFE8D6A0))
    brush(crescent, 1.2f, t.line, closed = true, alpha = 0.85f, breath = 4f)
}

/** 改數目, or a line of one's own: a 毛筆, its bamboo shaft and its inked tip. */
internal val WritingBrush: StagePicture = { t, _ ->
    brush(listOf(Offset(8f, -9.5f), Offset(-2.5f, 3.5f)), 3.4f, t.clay(0xFFB98D58), taper = 60f)
    brush(listOf(Offset(8f, -9.5f), Offset(-2.5f, 3.5f)), 0.8f, t.line, alpha = 0.6f, taper = 60f)
    brush(listOf(Offset(7.4f, -8.8f), Offset(8.4f, -10f)), 2.8f, t.line, taper = 60f)
    val tip = curve(Offset(-0.6f, 2f), Offset(-3.5f, 4.5f), Offset(-6.5f, 8f), Offset(-9f, 11f), 8) +
        curve(Offset(-9f, 11f), Offset(-7.5f, 7f), Offset(-6f, 5.5f), Offset(-4.4f, 5.6f), 8)
    wash(tip, t.blackRing)
}

/** 計數設定: three brush lines, each with its knot of paper where it is set. */
internal val Settle: StagePicture = { t, _ ->
    for ((y, x) in listOf(-6.5f to -3f, 0f to 4f, 6.5f to -1f)) {
        brush(listOf(Offset(-9f, y), Offset(9f, y)), 1.3f, t.line, alpha = 0.85f, taper = 30f)
        val knot = oval(x, y, 2.4f, 2.4f, n = 16)
        wash(knot, paperOf(t))
        brush(knot, 1.1f, t.line, closed = true)
    }
}

/** 音效: a drop on the water and its rings; off, the drop alone, pale. */
internal val Sound: StagePicture = { t, on -> translate(-15f, -15.5f) { scale(0.62f, 0.62f, Offset.Zero) { pictureSound(t, on) } } }

/** 震動: a bean with the shiver of it either side; off, the bean alone, pale. */
internal val Shiver: StagePicture = { t, on ->
    val a = if (on) 1f else 0.35f
    val bean = oval(0f, 0f, 4.6f, 6.2f, n = 24, wob = 0.3f, p = 1f)
    wash(bean, t.clay(0xFFEFE6D2), a)
    brush(bean, 1.1f, t.line, closed = true, alpha = a)
    if (on) for (side in listOf(-1f, 1f)) for (k in 0..1) {
        val x = side * (8f + k * 3f)
        brush(curve(Offset(x, -4f + k), Offset(x + side * 1.2f, -1.5f), Offset(x + side * 1.2f, 1.5f), Offset(x, 4f - k), 8), 1f, t.line, alpha = 0.8f - k * 0.3f, taper = 6f)
    }
}

/** 換成缽: the celadon bowl, small. */
internal val SmallBowl: StagePicture = { t, _ -> translate(0f, 1f) { scale(0.084f, 0.084f, Offset.Zero) { translate(-170f, -165f) { paintBowl(t) } } } }

/** 換成水面: the still water, small. */
internal val SmallWater: StagePicture = { t, _ -> scale(0.078f, 0.078f, Offset.Zero) { translate(-170f, -139f) { paintPond(t) } } }

/** The one in use, at the head of a menu: a tick written with the brush. */
internal val Tick: StagePicture = { t, _ -> translate(-9f, -9f) { paintTick(t) } }

/** 加一句: a plus in two strokes. */
internal val Add: StagePicture = { t, _ ->
    brush(listOf(Offset(-6.5f, 0f), Offset(6.5f, 0.3f)), 2f, t.line, taper = 4f)
    brush(listOf(Offset(0f, -6.5f), Offset(0.3f, 6.5f)), 2f, t.line, taper = 4f)
}

/** 往前, 往後: the same bent stroke, lying on its side. */
internal val Leftward: StagePicture = { t, _ -> rotate(-90f, Offset.Zero) { scale(0.8f, 0.8f, Offset.Zero) { Upward(t, true) } } }
internal val Rightward: StagePicture = { t, _ -> rotate(90f, Offset.Zero) { scale(0.8f, 0.8f, Offset.Zero) { Upward(t, true) } } }

/**
 * 回向: a lotus, [open] from a bud (0) to its petals spread (1), so that it can open where it appears. Five petals,
 * the near ones paler, on a pad of water's line.
 */
internal fun DrawScope.paintOpening(t: Tones, open: Float) = translate(0f, -1.5f) { scale(1.3f, 1.3f, Offset.Zero) { paintOpeningSmall(t, open) } }

private fun DrawScope.paintOpeningSmall(t: Tones, open: Float) {
    val o = open.coerceIn(0f, 1f)
    brush(curve(Offset(-9f, 9.5f), Offset(-3f, 10.6f), Offset(3f, 10.6f), Offset(9f, 9.5f), 12), 1f, t.waterLine, alpha = 0.7f, taper = 6f)
    fun one(a: Float, length: Float, w: Float, fill: Long) {
        val turn = a * (0.18f + 0.82f * o)
        val bx = sin(turn) * 1.4f
        val by = 7.5f
        val tx = bx + sin(turn) * length
        val ty = by - kotlin.math.cos(turn) * length
        val p = petal(bx, by, tx, ty, w)
        wash(p, t.plant(fill))
        inside(p) { wash(oval(tx, ty, w * 1.1f, length * 0.34f, n = 16), t.plant(0xFFE9A794), 0.45f) }
        brush(p, 1f, t.line, closed = true, phase = a * 5f, breath = 5f)
    }
    for (a in listOf(-1.25f, 1.25f)) one(a, 10f, 4.2f, 0xFFF4D2C4)
    for (a in listOf(-0.62f, 0.62f)) one(a, 12.5f, 4.4f, 0xFFF6D8CB)
    one(0f, 14f, 4.6f, 0xFFF8DED2)
}

/** 念佛: a string of beads, its guru bead and tassel at its foot. */
internal val Mala: StagePicture = { t, _ ->
    val n = 15
    for (i in 0 until n) {
        val a = (i + 0.5f) / n * 6.283f
        translate(sin(a) * 9.4f, -2.5f - kotlin.math.cos(a) * 9.4f) { scale(0.135f, 0.135f, Offset.Zero) { paintBead(t, 14f) } }
    }
    translate(0f, 7.6f) { scale(0.19f, 0.19f, Offset.Zero) { paintBead(t, 14f, handled = 1f) } }
    for (x in listOf(-0.8f, 0.8f)) brush(listOf(Offset(x * 0.4f, 9.8f), Offset(x * 1.2f, 13.5f)), 1f, t.clay(0xFFB0503C), taper = 8f)
}

/** 開示: a thread-bound book lying shut, its title slip pale on the cover. */
internal val BoundBook: StagePicture = { t, _ -> scale(0.56f, 0.56f, Offset.Zero) { translate(-24f, -24f) { pictureTalks(t, true) } } }

/** 清掉這一天: a small broom, its handle and a fan of straw. */
internal val Broom: StagePicture = { t, _ ->
    brush(listOf(Offset(7.5f, -10f), Offset(-1f, 1.5f)), 1.6f, t.clay(0xFFB98D58), taper = 60f)
    brush(listOf(Offset(7.5f, -10f), Offset(-1f, 1.5f)), 0.6f, t.line, alpha = 0.5f, taper = 60f)
    val fan = curve(Offset(-2.2f, 0.2f), Offset(-6f, 3f), Offset(-9.5f, 7f), Offset(-10f, 10f), 8) +
        curve(Offset(-10f, 10f), Offset(-6f, 10.5f), Offset(-2f, 8f), Offset(0.6f, 2.8f), 8)
    wash(fan, t.clay(0xFFE3C98E))
    brush(fan, 1f, t.line, closed = true, breath = 4f)
    for (k in 0..2) brush(listOf(Offset(-2.5f - k * 0.8f, 2.5f + k * 0.5f), Offset(-8.5f + k * 1.6f, 9.6f - k * 0.2f)), 0.6f, t.line, alpha = 0.55f, taper = 8f)
    brush(listOf(Offset(-3.4f, 0.3f), Offset(0.4f, 3.6f)), 1.2f, t.clay(0xFFB0503C), taper = 20f)
}

/** 其他日子: a leaf torn from a day-by-day calendar, its two rings at its head and a day's line on it. */
internal val DayLeaf: StagePicture = { t, _ ->
    val leaf = roundedLeaf()
    wash(leaf, paperOf(t))
    brush(leaf, 1.1f, t.line, closed = true, breath = 4f)
    brush(listOf(Offset(-8f, -4.5f), Offset(8f, -4.3f)), 0.9f, t.clay(0xFFB0503C), alpha = 0.8f, taper = 20f)
    for (x in listOf(-4f, 4f)) brush(listOf(Offset(x, -11f), Offset(x, -7f)), 1.4f, t.line, taper = 6f)
    brush(listOf(Offset(-3.5f, 2f), Offset(3.5f, 2.2f)), 1.4f, t.line, alpha = 0.75f, taper = 6f)
    brush(listOf(Offset(-3.5f, 5.8f), Offset(1.5f, 6f)), 1.4f, t.line, alpha = 0.5f, taper = 6f)
}

private fun roundedLeaf(): List<Offset> {
    val w = 9f
    val top = -9f
    val bottom = 10f
    val r = 2.4f
    return curve(Offset(-w + r, top), Offset(0f, top - 0.4f), Offset(0f, top + 0.3f), Offset(w - r, top), 6) +
        curve(Offset(w - r, top), Offset(w, top), Offset(w, top), Offset(w, top + r), 4) +
        curve(Offset(w, top + r), Offset(w + 0.3f, 0f), Offset(w - 0.3f, 4f), Offset(w, bottom - r), 6) +
        curve(Offset(w, bottom - r), Offset(w, bottom), Offset(w, bottom), Offset(w - r, bottom), 4) +
        curve(Offset(w - r, bottom), Offset(2f, bottom + 0.4f), Offset(-2f, bottom - 0.3f), Offset(-w + r, bottom), 6) +
        curve(Offset(-w + r, bottom), Offset(-w, bottom), Offset(-w, bottom), Offset(-w, bottom - r), 4) +
        curve(Offset(-w, bottom - r), Offset(-w - 0.3f, 3f), Offset(-w + 0.3f, -3f), Offset(-w, top + r), 6) +
        curve(Offset(-w, top + r), Offset(-w, top), Offset(-w, top), Offset(-w + r, top), 4)
}

/** A picture alone as a button, with no paper under it, where paper is already under it (a row of a painted menu). */
@Composable
internal fun MarkButton(label: String, onClick: () -> Unit, picture: StagePicture, modifier: Modifier = Modifier) {
    Tip(label) {
        Box(
            modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) { StageMark(picture, size = 20.dp) }
    }
}

/* Sheets and dialogs in the same hand: paper, a brush line round it, words in the brush's brown ink. */

/** One choice among a few, a slip of paper: chosen, it is washed the pale ochre of handled wood and its line darker. */
@Composable
internal fun PaperChoice(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val tones = stageTones()
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val give by animateFloatAsState(if (pressed) 0.94f else 1f, beat(), label = "give")
    val chosen by animateFloatAsState(if (selected) 1f else 0f, beat(), label = "chosen")
    androidx.compose.foundation.layout.Row(
        Modifier
            .graphicsLayer {
                scaleX = give
                scaleY = give
            }
            .drawBehind { paintSlip(tones, size, chosen) }
            .clip(CircleShape)
            .selectable(selected = selected, enabled = enabled, interactionSource = touch, indication = null, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 18.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = when {
                selected -> Lotus.colors.ink
                !enabled -> Lotus.colors.inkFaint
                else -> Lotus.colors.inkSoft
            },
        )
    }
}

/** A slip's paper: [chosen] from 0 to 1 washes it the pale ochre of handled wood. */
internal fun DrawScope.paintSlip(t: Tones, size: Size, chosen: Float) {
    val edge = roundedOutline(size.width, size.height, min(size.height / 2f, 14f * density))
    wash(edge, paperOf(t))
    if (chosen > 0f) wash(edge, t.clay(0xFFEBD3A6), chosen)
    brush(edge.dropLast(3), (1.1f + 0.4f * chosen) * density, t.line, alpha = 0.45f + 0.4f * chosen, breath = 5f, taper = 30f)
}

/**
 * A line written on paper, the page's own box (no outlined Material field on these pages): a slip, one pale stroke of
 * the brush under the words, the hint in faint ink, the caret in the brush's brown, and what the number counts in at
 * its end. It takes the keyboard as it opens, as a dialog that asks for words means them to be written.
 */
@Composable
internal fun PaperField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String = "",
    suffix: String? = null,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
) {
    val tones = stageTones()
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val style = MaterialTheme.typography.bodyLarge.copy(fontFamily = org.foyue.lotus.ui.theme.ReadingFont, color = Lotus.colors.ink)
    androidx.compose.foundation.layout.Row(
        modifier
            .fillMaxWidth()
            .drawBehind { paintSlip(tones, size, 0f) }
            .padding(horizontal = 14.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        // Held as a value with its caret, so a box opened with words in it (a name to write otherwise) starts at their end.
        var field by remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(value, androidx.compose.ui.text.TextRange(value.length))) }
        if (field.text != value) field = androidx.compose.ui.text.input.TextFieldValue(value, androidx.compose.ui.text.TextRange(value.length))
        androidx.compose.foundation.text.BasicTextField(
            value = field,
            onValueChange = {
                val line = it.text.replace("\n", "")
                field = it.copy(text = line)
                onValueChange(line)
            },
            textStyle = style,
            singleLine = true,
            cursorBrush = androidx.compose.ui.graphics.SolidColor(tones.line),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 52.dp)
                .focusRequester(focus)
                // The line it is written on: one stroke of the brush, pale, under the words.
                .drawBehind {
                    val y = size.height - 12.dp.toPx()
                    brush(listOf(Offset(0f, y), Offset(size.width, y + 0.8f)), 1.1f * density, tones.line, alpha = 0.35f, taper = 40f)
                },
            decorationBox = { field ->
                Box(Modifier.padding(top = 14.dp, bottom = 16.dp), contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                    if (value.isEmpty()) Text(hint, style = style.copy(color = Lotus.colors.inkFaint), maxLines = 1)
                    field()
                }
            },
        )
        if (suffix != null) Text(suffix, style = style.copy(color = tones.line), modifier = Modifier.padding(start = 10.dp))
    }
}

/** A word to press in a dialog, in the brush's brown ink; pale while it cannot be pressed. */
@Composable
internal fun PaperWord(onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    val tones = stageTones()
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    // As the paper buttons do: it gives a little under the finger on the beat, and the slip shows under it while held.
    val give by animateFloatAsState(if (pressed) 0.94f else 1f, beat(), label = "give")
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = give
                scaleY = give
            }
            .clickable(interactionSource = touch, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .drawBehind { if (pressed) paintSlip(tones, Size(size.width, size.height - 8.dp.toPx()).let { it }, 0.5f) }
            .padding(horizontal = 14.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides if (enabled) tones.line else Lotus.colors.inkFaint,
            androidx.compose.material3.LocalTextStyle provides MaterialTheme.typography.titleSmall.copy(fontFamily = org.foyue.lotus.ui.theme.ReadingFont),
        ) { content() }
    }
}

/** A dialog on a sheet of paper, laid out as Android's are: a title, what it holds, and its words at the foot. */
@Composable
internal fun PaperDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit = {},
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit = {},
) {
    val tones = stageTones()
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismissRequest) {
        androidx.compose.foundation.layout.Column(
            Modifier
                .drawBehind { paintPaper(tones, size, radius = 28f * density) }
                .padding(start = 24.dp, end = 16.dp, top = 24.dp, bottom = 12.dp),
        ) {
            androidx.compose.foundation.layout.Box(Modifier.padding(end = 8.dp)) {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalTextStyle provides MaterialTheme.typography.titleLarge,
                    androidx.compose.material3.LocalContentColor provides Lotus.colors.ink,
                    content = title,
                )
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp))
            androidx.compose.foundation.layout.Box(Modifier.padding(end = 8.dp)) {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalTextStyle provides MaterialTheme.typography.bodyMedium,
                    androidx.compose.material3.LocalContentColor provides Lotus.colors.inkSoft,
                    content = text,
                )
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp))
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                dismissButton()
                confirmButton()
            }
        }
    }
}

/** On or off, painted: a slip of paper with a wooden bead that rolls to the right when on, the slip washed celadon. */
@Composable
internal fun PaperSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val tones = stageTones()
    val at by animateFloatAsState(if (checked) 1f else 0f, beat(), label = "bead")
    androidx.compose.foundation.layout.Box(
        modifier
            .size(width = 60.dp, height = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        Canvas(Modifier.size(width = 52.dp, height = 30.dp)) {
            val edge = roundedOutline(size.width, size.height, size.height / 2f)
            wash(edge, paperOf(tones))
            if (at > 0f) wash(edge, tones.clay(0xFFBFD6CC), at)
            brush(edge.dropLast(3), 1.2f * density, tones.line, alpha = 0.6f, breath = 5f, taper = 30f)
            val r = size.height / 2f - 5f * density
            val x = r + 5f * density + (size.width - 2f * r - 10f * density) * at
            translate(x, size.height / 2f) { paintBead(tones, r, at) }
        }
    }
}

/** A wooden bead, shaded as the string's are, [handled] from 0 to 1 warming its wood. */
internal fun DrawScope.paintBead(t: Tones, r: Float, handled: Float = 0f) {
    val ball = oval(0f, 0f, r, r, n = 28)
    wash(oval(r * 0.12f, r * 0.2f, r, r, n = 28), t.shadow, 0.18f)
    wash(ball, androidx.compose.ui.graphics.lerp(t.clay(0xFFD6B48A), t.clay(0xFFB98757), handled))
    wash(oval(-r * 0.3f, -r * 0.35f, r * 0.38f, r * 0.26f, n = 14), Color.White, if (t.dark) 0.25f else 0.55f)
    brush(ball, r * 0.16f, t.line, closed = true, alpha = 0.8f, breath = 3f)
}

/** A slider in the same hand: a brush line, inked as far as it is set, and a wooden bead to draw along it. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun PaperSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = stageTones()
    androidx.compose.material3.Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        modifier = modifier,
        thumb = { Canvas(Modifier.size(24.dp)) { translate(size.width / 2f, size.height / 2f) { paintBead(tones, 9f * density, value) } } },
        track = {
            Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                val y = size.height / 2f
                val x = size.width * value.coerceIn(0f, 1f)
                brush(listOf(Offset(0f, y), Offset(size.width, y + 0.5f)), 1.4f * density, tones.line, alpha = 0.45f, taper = 30f)
                if (x > 0f) brush(listOf(Offset(0f, y), Offset(x, y + 0.3f)), 2.6f * density, tones.line, alpha = 0.85f, taper = 30f)
            }
        },
    )
}

/** A sheet's handle: one short stroke of the brush. */
@Composable
internal fun PaperHandle() {
    val tones = stageTones()
    Canvas(Modifier.padding(vertical = 14.dp).size(width = 40.dp, height = 6.dp)) {
        brush(listOf(Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f - 0.5f)), 3f * density, tones.line, alpha = 0.5f, taper = 4f)
    }
}
