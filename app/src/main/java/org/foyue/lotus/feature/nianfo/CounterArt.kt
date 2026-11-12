package org.foyue.lotus.feature.nianfo

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import org.foyue.lotus.data.CounterMode

/*
 * The string of beads, the lotus and the wooden fish, in the same hand as the 功過格's bowl: a line that
 * swells and thins as a brush's does, over washes. Only the mode on the page is painted, once, off the main
 * thread; a flower is painted again only when it has grown, never for a frame's sake.
 */

private const val TAU = 6.283185f

internal val COUNTER_POND = Offset(170f, 262f)
internal const val COUNTER_POND_RX = 156f
internal const val COUNTER_POND_RY = 128f

/** Where the finished flowers lie about the pond. */
internal val FLOWER_PLACES = listOf(
    Offset(66f, 226f), Offset(276f, 208f), Offset(106f, 178f), Offset(232f, 170f), Offset(52f, 276f),
    Offset(288f, 280f), Offset(172f, 160f), Offset(128f, 366f), Offset(224f, 368f),
)

internal class CounterArt(val mode: CounterMode, val scale: Float, dark: Boolean) {
    private val t = Tones(dark)
    val shadow = t.shadow
    val line = t.line
    val waterLine = if (dark) Color(0xFF7AA0A3) else Color(0xFF6A9296)
    val waterShine = if (dark) Color(0xFFB5C7C8) else Color.White

    /** A bead at three sizes, each drawn for its size, so that a far one is not a large one shrunk to mud. */
    val beads = if (mode == CounterMode.Mala) BEAD_SIZES.map { bead(false, it) } else emptyList()
    val guru = if (mode == CounterMode.Mala) BEAD_SIZES.map { bead(true, it) } else emptyList()

    /** The same bead after the thumb has passed it: darker and with more sheen, as handled wood is. */
    val worn = if (mode == CounterMode.Mala) BEAD_SIZES.map { bead(false, it, worn = true) } else emptyList()
    val tassel = if (mode == CounterMode.Mala) sprite(Rect(-14f, -2f, 14f, 58f)) { paintTassel(t) } else null

    val pond = if (mode == CounterMode.Lotus) sprite(Rect(4f, 126f, 336f, 402f)) { paintCounterPond(t) } else null
    val pad = if (mode == CounterMode.Lotus) sprite(Rect(-74f, -32f, 74f, 32f)) { paintLeaf(t, 0f, 0f, 66f, 26f, 0.04f, 3f) } else null
    val bloom = if (mode == CounterMode.Lotus) sprite(FLOWER_BOX) { paintLotus(t, 0f, 0f, FULL_FLOWER, 1f) } else null
    val finished = if (mode == CounterMode.Lotus) List(3) { v ->
        sprite(Rect(-46f, -38f, 46f, 26f)) {
            paintLeaf(t, 2f, 7f, 26f, 10f, -0.28f + v * 0.28f, v + 1f)
            paintLotus(t, 0f, 0f, FINISHED_FLOWER, 1f)
        }
    } else emptyList()

    /** The flower growing now, painted when it has grown. */
    val growing = if (mode == CounterMode.Lotus) ImageBitmap(px(FLOWER_BOX.width), px(FLOWER_BOX.height)) else null
    private var growingFor = -1f

    /** The size [growing] was last painted at. */
    var growingSize = 0f
        private set

    val fish = if (mode == CounterMode.Fish) sprite(Rect(30f, 150f, 318f, 378f)) { paintWoodenFish(t) } else null
    val malletArt = if (mode == CounterMode.Fish) sprite(Rect(-146f, -22f, 8f, 22f)) { paintMallet(t) } else null

    private fun px(units: Float) = max(1, ceil(units * scale).toInt())

    fun growTo(goal: Float) {
        val picture = growing ?: return
        if (goal == growingFor) return
        growingFor = goal
        growingSize = CounterStage.flowerSize(goal)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(picture), Size(picture.width.toFloat(), picture.height.toFloat())) {
            drawRect(Color.Transparent, blendMode = BlendMode.Clear)
            withTransform({
                scale(scale, scale, Offset.Zero)
                translate(-FLOWER_BOX.left, -FLOWER_BOX.top)
            }) { paintLotus(t, 0f, 0f, growingSize, CounterStage.flowerOpen(goal)) }
        }
    }

    private fun bead(isGuru: Boolean, r: Float, worn: Boolean = false): Sprite {
        // Each is painted at the size it will mostly be shown, a little over so that it stays sharp.
        val box = Rect(-r * 1.4f, -r * 1.4f, r * 1.4f, r * 1.4f)
        return sprite(box) { paintBead(t, r, isGuru, worn) }
    }

    private fun sprite(box: Rect, paint: DrawScope.() -> Unit): Sprite {
        val image = ImageBitmap(px(box.width), px(box.height))
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(image.width.toFloat(), image.height.toFloat())) {
            withTransform({
                scale(scale, scale, Offset.Zero)
                translate(-box.left, -box.top)
            }) { paint() }
        }
        return Sprite(image, box)
    }

    companion object {
        /** The sizes beads are painted at, smallest first. */
        val BEAD_SIZES = listOf(4f, 8f, 20f)
        const val FULL_FLOWER = 2.37f
        const val FINISHED_FLOWER = 0.72f
        val FLOWER_BOX = Rect(-104f, -100f, 104f, 16f)
    }
}

/** Light from the upper left, falling off smoothly: a round thing shaded by a hard-edged wash reads as a marble. */
private fun DrawScope.rounded(points: List<Offset>, at: Offset, radius: Float, vararg stops: Pair<Float, Color>) {
    drawPath(pathOf(points), Brush.radialGradient(*stops, center = at, radius = radius))
}

private fun DrawScope.paintBead(t: Tones, r: Float, guru: Boolean, worn: Boolean = false) {
    val shape = oval(0f, 0f, r, r, n = 48, wob = r * 0.012f, p = if (guru) 1f else 0f)
    val tones = when {
        guru -> longArrayOf(0xFFD2A06B, 0xFFB9824F, 0xFF96623A, 0xFF7E4F2D)
        // Handled: a warmer, deeper wood, still lighter than the guru bead's.
        worn -> longArrayOf(0xFFDDB283, 0xFFC28F5D, 0xFFA2703F, 0xFF885C35)
        else -> longArrayOf(0xFFE3C196, 0xFFCBA070, 0xFFAD7F4F, 0xFF966B41)
    }
    rounded(
        shape, Offset(-r * 0.36f, -r * 0.42f), r * 1.62f,
        0f to t.clay(tones[0]),
        0.42f to t.clay(tones[1]),
        0.8f to t.clay(tones[2]),
        1f to t.clay(tones[3]),
    )
    inside(shape) {
        // The grain of the wood, only where a bead is large enough to show it.
        if (r > 6f) {
            for (i in 0 until 4) {
                val y = -r * 0.55f + i * r * 0.42f
                brush(oval(r * 0.1f, y - r * 0.55f, r * 1.25f, r * 0.62f, 0.5f, 2.6f, 14), r * 0.045f, t.line, alpha = 0.16f, phase = i.toFloat(), taper = 3f)
            }
        }
        brush(curve(Offset(-r * 0.6f, -r * 0.26f), Offset(-r * 0.54f, -r * 0.5f), Offset(-r * 0.34f, -r * 0.64f), Offset(-r * 0.1f, -r * 0.66f), 10), r * 0.13f, t.shine, alpha = if (worn) 0.9f else 0.72f, taper = 4f)
    }
    brush(shape, max(0.5f, r * 0.1f), t.line, closed = true, phase = if (guru) 2f else 1f, breath = 6f)
}

private fun DrawScope.paintTassel(t: Tones) {
    for ((i, d) in listOf(-0.24f, 0f, 0.24f).withIndex()) {
        val c = if (i == 1) 0xFFB9604D else 0xFFA95442
        brush(curve(Offset(0f, 0f), Offset(d * 10f, 16f), Offset(d * 18f, 34f), Offset(d * 26f, 54f), 12), 3.4f, t.clay(c), phase = d * 9f, taper = 6f)
    }
}

/** The lotus at the size [s], [open] from a closed bud to full bloom: every petal the same few numbers. */
internal fun DrawScope.paintLotus(t: Tones, cx: Float, cy: Float, s: Float, open: Float) {
    val width = min(2.1f, max(0.9f, s * 1.05f))
    fun one(a0: Float, l0: Float, w0: Float, fill: Long) {
        val a = a0 * (0.1f + 0.9f * open)
        val l = l0 * (0.74f + 0.26f * open) * s
        val w = w0 * (0.58f + 0.42f * open) * s
        val tx = cx + sin(a) * l
        val ty = cy - cos(a) * l
        val bx = cx + sin(a) * 3f * s
        val by = cy + 2f * s
        val p = petal(bx, by, tx, ty, w)
        wash(p, t.plant(fill))
        inside(p) {
            wash(oval(tx, ty, w * 1.1f, l * 0.34f, n = 16), t.plant(0xFFE9A794), 0.52f)
            wash(oval(bx, by, w * 0.8f, l * 0.26f, n = 16), t.plant(0xFFFBF0E6), 0.85f)
        }
        brush(p, width, t.line, closed = true, phase = a0 * 5f + 1f, breath = 5f)
    }
    for (a in listOf(-1.35f, 1.35f, -0.92f, 0.92f)) one(a, 27f, 10f, 0xFFF4D2C4)
    for (a in listOf(-0.48f, 0.48f)) one(a, 33f, 11f, 0xFFF6D8CB)
    one(0f, 36f, 11.5f, 0xFFF8DED2)
    for (a in listOf(-0.78f, 0.78f)) one(a, 21f, 10f, 0xFFF7DCD0)
    for (a in listOf(-0.32f, 0.32f)) one(a, 20f, 9.5f, 0xFFFAE6DB)
}

private fun DrawScope.paintCounterPond(t: Tones) {
    val x = COUNTER_POND.x
    val y = COUNTER_POND.y
    val rx = COUNTER_POND_RX
    val ry = COUNTER_POND_RY
    wash(oval(x + 2f, y + 3f, rx + 6f, ry + 5f, n = 120, wob = 2.5f, p = 1f), t.water(0xFFE8F1EF), t.pondEdge)
    val shape = oval(x, y, rx, ry, n = 160, wob = 2.6f, p = 2f)
    rounded(
        shape, Offset(x - 62f, y - 74f), 300f,
        0f to t.water(0xFFEBF4F2),
        0.4f to t.water(0xFFD9E9E8),
        0.78f to t.water(0xFFC8DEDF),
        1f to t.water(0xFFBED7D9),
    )
    inside(shape) {
        fun wave(wx: Float, wy: Float, len: Float, lines: Int, amp: Float) {
            for (k in 0 until lines) {
                val points = List(27) { i ->
                    val u = i / 26f
                    Offset(wx + len * u + k * 5f, wy + k * 7f + sin(u * TAU * 1.1f + k) * amp)
                }
                brush(points, 1.5f, t.waterLine, alpha = 0.5f - 0.1f * k, phase = wx + k, taper = 4f)
            }
        }
        wave(50f, 208f, 62f, 3, 2.6f)
        wave(150f, 160f, 56f, 2, 2.2f)
        wave(226f, 246f, 66f, 3, 2.6f)
        wave(120f, 352f, 62f, 3, 2.4f)
        wave(40f, 288f, 40f, 2, 2f)
        wave(228f, 330f, 50f, 2, 2.2f)
    }
    brush(oval(x, y, rx, ry, -1.05f, 2.1f, 110, 2.6f, 2f), 2.5f, t.waterLine, phase = 1f, taper = 5f)
    brush(oval(x, y, rx, ry, 2.32f, 3.72f, 60, 2.6f, 2f), 2.2f, t.waterLine, phase = 2f, taper = 5f)
    brush(oval(x, y, rx, ry, 3.92f, 4.92f, 50, 2.6f, 2f), 1.9f, t.waterLine, phase = 3f, taper = 5f)
    paintLeaf(t, 78f, 322f, 50f, 22f, -0.2f, 1f)
    paintLeaf(t, 272f, 338f, 40f, 17f, 2.7f, 4f)
}

/**
 * A round body of dark lacquer, turned a little aside on a soft apricot cushion. Everything carved on it follows the
 * sphere: scales over the back, the long mouth as one line of latitude, two lines of gold at the foot. It is
 * turned so that the mouth never sits square under anything: this has no face, and must not seem to.
 */
private fun DrawScope.paintWoodenFish(t: Tones) {
    val c = 170f
    val y = 252f
    val rx = 111f
    val ry = 93f
    val gold = if (t.dark) Color(0xFFB0935E) else Color(0xFFC9A566)
    val carve = if (t.dark) Color(0xFF22110A) else Color(0xFF2E140A)
    val inner = if (t.dark) Color(0xFF0C0705) else Color(0xFF120905)
    val edge = if (t.dark) Color(0xFF7A4A30) else Color(0xFF2E160C)
    val deg = 0.0174533f

    /** A point on the sphere: latitude down from the equator, longitude across, both in radians. */
    fun on(lat: Float, lon: Float): Offset {
        val across = rx * cos(lat)
        return Offset(c + across * sin(lon), y + ry * sin(lat) + across * 0.14f * cos(lon))
    }

    // The cushion: one soft, full shape, not a plate.
    wash(oval(c + 4f, y + 110f, 128f, 12f, n = 50, wob = 1f, p = 2f), t.footShadow, 0.28f * t.footShadowStrength)
    val cushion = List(91) { i ->
        val a = TAU * i / 90f
        val ca = cos(a)
        val sa = sin(a)
        Offset(
            c + 125f * (if (ca < 0f) -1f else 1f) * kotlin.math.abs(ca).pow(0.72f),
            y + 83f + 26f * (if (sa < 0f) -1f else 1f) * kotlin.math.abs(sa).pow(0.82f),
        )
    }
    rounded(
        cushion, Offset(c - 26f, y + 66f), 158f,
        0f to t.plant(0xFFF0DDB4),
        0.5f to t.plant(0xFFE2C48E),
        0.86f to t.plant(0xFFC8A36A),
        1f to t.plant(0xFFB08A54),
    )
    brush(oval(c, y + 84f, 117f, 20f, 0.16f, 2.98f, 34, 0.3f, 3f), 1.2f, t.plant(0xFFA07B47), alpha = 0.75f, taper = 7f)
    brush(cushion, 2f, t.line, closed = true, phase = 1.5f, breath = 6f)
    // Where the fish presses into it: a shade with no edge.
    withTransform({ scale(1f, 0.17f, Offset(c + 3f, y + 79f)) }) {
        drawCircle(
            Brush.radialGradient(
                0f to t.plant(0xFF6E4E26).copy(alpha = 0.8f),
                0.62f to t.plant(0xFF6E4E26).copy(alpha = 0.55f),
                1f to t.plant(0xFF6E4E26).copy(alpha = 0f),
                center = Offset(c + 3f, y + 79f),
                radius = 108f,
            ),
            108f,
            Offset(c + 3f, y + 79f),
        )
    }

    val body = oval(c, y, rx, ry, n = 120, wob = 0.5f, p = 3f)
    rounded(
        body, Offset(c - 42f, y - 44f), 188f,
        0f to t.clay(0xFF9A4A32),
        0.34f to t.clay(0xFF782F20),
        0.72f to t.clay(0xFF531C14),
        1f to t.clay(0xFF36100B),
    )
    inside(body) {
        // Light coming back off the cushion, and a broad sheen, before anything is carved over them.
        drawCircle(Brush.radialGradient(0f to t.clay(0xFFB5583F).copy(alpha = 0.34f), 1f to t.clay(0xFFB5583F).copy(alpha = 0f), center = Offset(c + 66f, y + 74f), radius = 62f), 62f, Offset(c + 66f, y + 74f))
        drawCircle(Brush.radialGradient(0f to t.shine.copy(alpha = 0.16f), 1f to t.shine.copy(alpha = 0f), center = Offset(c - 46f, y - 44f), radius = 66f), 66f, Offset(c - 46f, y - 44f))
        withTransform({ rotate(-4.5f, Offset(c, y)) }) {
            // The scales: each row a line of latitude, narrowing as it turns away.
            val spacing = 24f
            for (row in 0 until 5) {
                val lat = (-64f + row * 13.6f) * deg
                val across = rx * cos(lat)
                val step = spacing / across
                val start = if (row % 2 == 0) 0f else step / 2f
                var k = -40
                while (k <= 40) {
                    val lon = start + k * step + 7f * deg
                    k++
                    if (kotlin.math.abs(lon) > 86f * deg) continue
                    val turn = cos(lon)
                    val p = on(lat, lon)
                    val w = spacing / 2f * turn.pow(0.8f)
                    brush(oval(p.x, p.y - 5f, w, 10f, 0.3f, 2.84f, 12), 1.15f, carve, alpha = 0.78f * min(1f, turn * 1.8f), phase = (k + row).toFloat(), taper = 3f)
                }
            }
            // The foot: two fine lines of gold, and nothing more.
            for ((i, lat) in listOf(37f, 42f).withIndex()) {
                brush(List(49) { on(lat * deg, (-86f + 172f * it / 48f) * deg) }, if (i == 0) 1.5f else 0.9f, gold, alpha = 0.72f, phase = i + 2f, taper = 6f)
            }
            // The mouth: one line of latitude, narrow in the middle and opening to a round end each side.
            val mouthLat = 13f * deg
            val from = -56f * deg
            val to = 62f * deg
            val along = List(61) { on(mouthLat, from + (to - from) * it / 60f) }
            fun opening(i: Int): Float {
                val e = kotlin.math.abs(i - 30) / 30f
                return 1.5f + 3.9f * e.pow(10f)
            }
            val upper = along.mapIndexed { i, p -> Offset(p.x, p.y - opening(i)) }
            val lower = along.mapIndexed { i, p -> Offset(p.x, p.y + opening(i)) }
            wash(upper + lower.reversed(), inner)
            wash(oval(along.first().x, along.first().y, 5.4f, 5.4f, n = 20), inner)
            wash(oval(along.last().x, along.last().y, 5.4f, 5.4f, n = 20), inner)
            // A thin lip below, catching the light; the upper edge stays in shadow.
            brush(lower.map { it + Offset(0f, 1.5f) }, 1.3f, t.clay(0xFFC07C58), alpha = 0.72f, taper = 7f)
        }
    }
    // One clean stroke of light where lacquer turns away.
    brush(curve(Offset(c - 50f, y - 76f), Offset(c - 72f, y - 66f), Offset(c - 92f, y - 46f), Offset(c - 102f, y - 24f), 16), 2.8f, t.shine, alpha = 0.36f, taper = 4f)
    brush(body, 2.4f, edge, closed = true, phase = 0.6f, breath = 6f)
}

/** The mallet, its pivot at the origin and its head out to the left: a slim dark handle and a turned wooden head. */
private fun DrawScope.paintMallet(t: Tones) {
    val handle = curve(Offset(-112f, -2.4f), Offset(-70f, -2.2f), Offset(-30f, -2.5f), Offset(0f, -3f), 12) +
        oval(0f, 0f, 3f, 3f, -1.57f, 1.57f, 10) +
        curve(Offset(0f, 3f), Offset(-30f, 2.5f), Offset(-70f, 2.2f), Offset(-112f, 2.4f), 12)
    drawPath(
        pathOf(handle),
        Brush.verticalGradient(0f to t.clay(0xFFAE8056), 0.5f to t.clay(0xFF8F6339), 1f to t.clay(0xFF6E4726), startY = -3f, endY = 3f),
    )
    brush(handle, 1.2f, t.line, closed = true, phase = 1f, breath = 6f)
    val head = oval(-124f, 0f, 16f, 14.5f, n = 40, wob = 0.3f, p = 1f)
    rounded(
        head, Offset(-130f, -6f), 28f,
        0f to t.clay(0xFFE2C49A),
        0.48f to t.clay(0xFFC39868),
        1f to t.clay(0xFF8F6A3E),
    )
    inside(head) {
        brush(curve(Offset(-134f, -9f), Offset(-130f, -11.5f), Offset(-125f, -12f), Offset(-120f, -11f), 8), 1.8f, t.shine, alpha = 0.55f, taper = 4f)
    }
    brush(head, 1.8f, t.line, closed = true, phase = 2f, breath = 6f)
    // The collar where the handle meets the head.
    wash(oval(-108.5f, 0f, 2.2f, 3.8f, n = 14), t.clay(0xFF5F3B1E))
}
