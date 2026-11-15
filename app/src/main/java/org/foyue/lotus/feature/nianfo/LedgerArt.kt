package org.foyue.lotus.feature.nianfo

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * The 功過格's bowl, pond and beans, drawn in code in one hand: a line that swells and thins as a
 * brush's does, in the warm brown of the app's other pictures, over pale mineral washes. The pictures
 * are painted once into bitmaps at the page's size; only their positions change from frame to frame.
 * Everything is in the page's units, 340 wide.
 */

private const val TAU = 6.283f

internal val POND_CENTER = Offset(170f, 138f)
internal const val POND_RX = 150f
internal const val POND_RY = 100f

/** A painted piece and where on the page it belongs. */
internal class Sprite(val image: ImageBitmap, val box: Rect)

/** The pieces of the page, painted for [scale] pixels to the unit. Heavy to make, so made off the main thread. */
internal class LedgerArt(val scale: Float, dark: Boolean, drift: Drift = Drift.Petal) {
    private val tones = Tones(dark)

    /** What a bean's shadow is made of. */
    val shadow = tones.shadow

    /** The rings on the water, their light, the drops a bean throws up, and the water a sinking bean goes into. */
    val ripple = tones.ripple
    val rippleShine = tones.rippleShine
    val droplet = tones.droplet
    val underWater = tones.water(0xFFC2DADB)
    val bowl = sprite(Rect(26f, 62f, 314f, 268f)) { paintBowl(tones) }

    /** The bowl's near lip and side alone, laid over the beans; painted once rather than clipped out every frame. */
    val bowlLip = sprite(Rect(26f, 62f, 314f, 268f)) { clipPath(bowlFront()) { paintBowl(tones) } }
    val pond = sprite(Rect(8f, 28f, 332f, 250f)) { paintPond(tones) }
    val leafLarge = sprite(Rect(14f, 152f, 150f, 236f)) { paintLeaf(tones, 82f, 194f, 58f, 26f, -0.2f, 1f) }
    val leafSmall = sprite(Rect(212f, 154f, 312f, 206f)) { paintLeaf(tones, 262f, 180f, 38f, 16f, 2.7f, 4f) }
    val bloom = sprite(Rect(192f, 26f, 318f, 122f)) {
        paintLeaf(tones, 256f, 90f, 46f, 19f, 0.35f, 7f)
        paintBloom(tones, 255f, 78f, 1.12f)
    }
    /** What comes down now and then: the season's. */
    val petal = sprite(Rect(-16f, -16f, 16f, 16f)) {
        when (drift) {
            Drift.Petal -> paintPetal(tones, 9f)
            Drift.Lotus -> paintLotusPetal(tones, 11f)
            Drift.Leaf -> paintGinkgo(tones, 11f)
            Drift.Snow -> paintFlake(tones, 7f)
        }
    }

    /**
     * Beans in the bowl, one picture to each way they can lie: the bean and its scar turn, the light on them does
     * not. The larger pair wait at the foot of the page, lying one way.
     */
    val whiteSmall = List(TURNS) { bean(true, 0.75f, it * TURN) }
    val blackSmall = List(TURNS) { bean(false, 0.75f, it * TURN) }
    val whiteLarge = bean(true, 1.25f, SEED_TILT)
    val blackLarge = bean(false, 1.25f, SEED_TILT)

    /** The 琉璃甕, its glass behind and in front of the beans; drawn at its largest and made smaller at the foot of the page. */
    val jarBack = sprite(JAR_BOX, JAR_SHARP) { paintJarBack(tones) }
    val jarFront = sprite(JAR_BOX, JAR_SHARP) { paintJarFront(tones) }
    val seal = sprite(JAR_BOX, JAR_SHARP) { paintSeal(tones) }
    private val tinyWhite = List(TINY_TURNS) { tiny(true, it) }
    private val tinyBlack = List(TINY_TURNS) { tiny(false, it) }

    /** What lies in the jar, made again only when that changes. */
    val jarBeans = ImageBitmap(jarBack.image.width, jarBack.image.height)

    private val jarClip = Path().apply {
        addPath(pathOf(jarOutline(1.4f)))
    }

    private fun tiny(white: Boolean, turn: Int): Sprite {
        val sharp = JarShape.BEAN * JAR_SHARP / BEAN_BODY
        return sprite(Rect(-BEAN_BOX, -BEAN_BOX, BEAN_BOX, BEAN_BOX), sharp) { paintBean(tones, white, turn * TAU / TINY_TURNS) }
    }

    fun paintJarBeans(slots: List<JarSlot>) {
        val s = scale * JAR_SHARP
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(jarBeans), Size(jarBeans.width.toFloat(), jarBeans.height.toFloat())) {
            drawRect(Color.Transparent, blendMode = BlendMode.Clear)
            withTransform({
                scale(s, s, Offset.Zero)
                translate(-JAR_BOX.left, -JAR_BOX.top)
                clipPath(jarClip)
                scale(1f / s, 1f / s, Offset.Zero)
            }) {
                for (i in slots.indices.reversed()) {
                    val slot = slots[i]
                    if (slot.gone) continue
                    val list = if (slot.bean.white) tinyWhite else tinyBlack
                    val image = list[Math.floorMod((slot.rot / TAU * TINY_TURNS).toInt(), TINY_TURNS)].image
                    drawImage(image, Offset(slot.x * s - image.width / 2f, slot.y * s - image.height / 2f))
                }
            }
        }
    }

    private fun bean(white: Boolean, sharp: Float, turn: Float) =
        sprite(Rect(-BEAN_BOX, -BEAN_BOX, BEAN_BOX, BEAN_BOX), sharp) { paintBean(tones, white, turn) }

    private fun sprite(box: Rect, sharp: Float = 1f, paint: DrawScope.() -> Unit): Sprite {
        val s = scale * sharp
        val image = ImageBitmap(max(1, ceil(box.width * s).toInt()), max(1, ceil(box.height * s).toInt()))
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(image.width.toFloat(), image.height.toFloat())) {
            withTransform({
                scale(s, s, Offset.Zero)
                translate(-box.left, -box.top)
            }) { paint() }
        }
        return Sprite(image, box)
    }

    companion object {
        /** Half the width of a bean's picture; its body has radius [BEAN_BODY] within it. */
        const val BEAN_BOX = 24f
        const val BEAN_BODY = 18f
        const val SEED_TILT = -0.32f
        const val TURNS = 24
        const val TURN = TAU / TURNS
        const val JAR_SHARP = 1.22f
        private const val TINY_TURNS = 12
        val JAR_BOX = Rect(-62f, -64f, 62f, 64f)
    }
}

/** The colours, dimmed for a dark page so that nothing glares at night: water most, as there is most of it. */
internal class Tones(val dark: Boolean) {
    val line = Color(0xFF8A5233)
    val blackRing = if (dark) Color(0xFF8C7D6E) else Color(0xFF2A221D)
    val waterLine = if (dark) Color(0xFF6F9498) else Color(0xFF7FA3A6)
    private val night = Color(0xFF121212)
    private val deepWater = Color(0xFF10252B)

    /** A shadow on a dark page is darker than the page, never a glow on it. */
    val shadow = if (dark) Color.Black else Color(0xFF6E5338)
    val footShadow = if (dark) Color.Black else Color(0xFFB99F7E)
    val footShadowNear = if (dark) Color.Black else Color(0xFFA98C6B)
    val footShadowStrength = if (dark) 2.4f else 1f
    val leafShadow = if (dark) Color(0xFF071317) else Color(0xFF8FB3B3)
    val shine = if (dark) lerp(Color.White, night, 0.3f) else Color.White
    /** The wash that bleeds past the pond's line: on a dark page only a breath of it. */
    val pondEdge = if (dark) 0.45f else 1f

    /** What moves on the water, dimmed with it at night so that a ring never glows brighter than its pond. */
    val ripple = if (dark) Color(0xFF557A7E) else Color(0xFF6A9296)
    val rippleShine = if (dark) lerp(Color.White, night, 0.62f) else Color.White
    val droplet = if (dark) Color(0xFF4C7073) else Color(0xFF8FB3B6)

    fun clay(c: Long) = if (dark) lerp(Color(c), night, 0.28f) else Color(c)
    fun plant(c: Long) = if (dark) lerp(Color(c), night, 0.32f) else Color(c)
    fun water(c: Long) = if (dark) lerp(Color(c), deepWater, 0.76f) else Color(c)
    fun glass(c: Long) = if (dark) lerp(Color(c), deepWater, 0.7f) else Color(c)
}

internal fun wobble(a: Float, f: Float, p: Float): Float = sin(a * f + p) * 0.6f + sin(a * f * 2.3f + p * 1.7f) * 0.4f

internal fun oval(cx: Float, cy: Float, rx: Float, ry: Float, from: Float = 0f, to: Float = TAU, n: Int = 60, wob: Float = 0f, p: Float = 0f): List<Offset> =
    List(n + 1) { i ->
        val a = from + (to - from) * i / n
        val w = if (wob == 0f) 0f else wobble(a, 3f, p) * wob
        Offset(cx + (rx + w) * cos(a), cy + (ry + w * ry / rx) * sin(a))
    }

internal fun curve(a: Offset, b: Offset, c: Offset, d: Offset, n: Int = 18): List<Offset> =
    List(n + 1) { i ->
        val t = i.toFloat() / n
        val u = 1f - t
        a * (u * u * u) + b * (3 * u * u * t) + c * (3 * u * t * t) + d * (t * t * t)
    }

internal fun pathOf(points: List<Offset>) = Path().apply {
    moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
    close()
}

internal fun DrawScope.wash(points: List<Offset>, color: Color, alpha: Float = 1f) = drawPath(pathOf(points), color, alpha)

internal inline fun DrawScope.inside(points: List<Offset>, block: DrawScope.() -> Unit) = clipPath(pathOf(points), block = block)

/**
 * A line of brush: an outline around [points] whose width breathes, tapering at the ends if it is
 * open. The polygon is what makes it read as drawn by hand rather than stroked by a machine.
 */
internal fun DrawScope.brush(
    points: List<Offset>,
    width: Float,
    color: Color,
    closed: Boolean = false,
    alpha: Float = 1f,
    phase: Float = 0f,
    breath: Float = 9f,
    taper: Float = 7f,
) {
    val n = points.size
    val left = ArrayList<Offset>(n)
    val right = ArrayList<Offset>(n)
    for (i in 0 until n) {
        val a = points[max(0, i - 1)]
        val b = points[min(n - 1, i + 1)]
        val d = hypot(b.x - a.x, b.y - a.y).let { if (it == 0f) 1f else it }
        val dx = (b.x - a.x) / d
        val dy = (b.y - a.y) / d
        val t = i.toFloat() / (n - 1)
        var k = 0.84f + 0.26f * wobble(t, breath, phase)
        if (!closed) k *= min(1f, 0.28f + min(t, 1f - t) * taper)
        val h = width * k / 2f
        left += Offset(points[i].x - dy * h, points[i].y + dx * h)
        right += Offset(points[i].x + dy * h, points[i].y - dx * h)
    }
    drawPath(pathOf(left + right.asReversed()), color, alpha)
}

/** A lotus petal from its base to its tip, broad at the shoulders. */
internal fun petal(bx: Float, by: Float, tx: Float, ty: Float, w: Float): List<Offset> {
    val dx = tx - bx
    val dy = ty - by
    val d = hypot(dx, dy).let { if (it == 0f) 1f else it }
    val nx = -dy / d
    val ny = dx / d
    val base = Offset(bx, by)
    val tip = Offset(tx, ty)
    val one = curve(base, Offset(bx + nx * w * 1.25f + dx * 0.2f, by + ny * w * 1.25f + dy * 0.2f), Offset(tx - dx * 0.2f + nx * w * 1.02f, ty - dy * 0.2f + ny * w * 1.02f), tip, 14)
    val other = curve(tip, Offset(tx - dx * 0.2f - nx * w * 1.02f, ty - dy * 0.2f - ny * w * 1.02f), Offset(bx - nx * w * 1.25f + dx * 0.2f, by - ny * w * 1.25f + dy * 0.2f), base, 14)
    return one + other
}

private fun bowlBody(): List<Offset> {
    val c = BowlShape.CENTER_X
    val y = BowlShape.RIM_Y
    val h = BowlShape.HEIGHT
    val rx = BowlShape.RIM_RX
    return curve(Offset(c - rx, y), Offset(c - rx - 10f, y + 54f), Offset(c - 84f, y + h - 34f), Offset(c - 48f, y + h - 22f), 26) +
        oval(c, y + h - 11f, 45f, 11f, PI.toFloat(), 0f, 24) +
        curve(Offset(c + 48f, y + h - 22f), Offset(c + 84f, y + h - 34f), Offset(c + rx + 10f, y + 54f), Offset(c + rx, y), 26)
}

/** The part of the page that lies in front of the beans: below the bowl's near lip. */
internal fun bowlFront(): Path = Path().apply {
    val c = BowlShape.CENTER_X
    val y = BowlShape.RIM_Y
    val rx = BowlShape.RIM_RX - 8f
    val ry = BowlShape.RIM_RY - 7f
    moveTo(-40f, y)
    lineTo(c - rx, y)
    for (i in 1..48) {
        val a = PI.toFloat() * (1f - i / 48f)
        lineTo(c + rx * cos(a), y + ry * sin(a))
    }
    lineTo(420f, y)
    lineTo(420f, 460f)
    lineTo(-40f, 460f)
    close()
}

internal fun DrawScope.paintBowl(t: Tones) {
    val c = BowlShape.CENTER_X
    val y = BowlShape.RIM_Y
    val h = BowlShape.HEIGHT
    val rx = BowlShape.RIM_RX
    val ry = BowlShape.RIM_RY
    wash(oval(c + 10f, y + h + 1f, 86f, 13f, wob = 1f, p = 2f), t.footShadow, 0.16f * t.footShadowStrength)
    wash(oval(c + 6f, y + h, 60f, 8f, wob = 1f, p = 4f), t.footShadowNear, 0.2f * t.footShadowStrength)
    val body = bowlBody()
    inside(body) {
        wash(body, t.clay(0xFFB7D0C2))
        translate(-13f, -5f) { wash(body, t.clay(0xFFC4DACE)) }
        translate(-26f, -9f) { wash(body, t.clay(0xFFCFE1D6)) }
        for (deg in listOf(-66f, 66f, -44f, 44f, -22f, 22f, 0f)) {
            val a = deg * PI.toFloat() / 180f
            val s = sin(a)
            val co = cos(a)
            val bx = c + 60f * s
            val by = y + h - 20f + 14f * co
            val tx = c + 114f * s
            val ty = y + 19f + 45f * co
            val w = 5f + 11.5f * co
            val p = petal(bx, by, tx, ty, w)
            wash(p, t.clay(0xFFAECABA))
            wash(petal(bx, by, bx + (tx - bx) * 0.8f, by + (ty - by) * 0.8f, w * 0.72f), t.clay(0xFFBFD7C9))
            brush(p, 1.8f, t.line, closed = true, alpha = 0.85f, phase = deg, breath = 5f)
        }
        brush(oval(c, y + 13f, rx + 3f, ry, PI.toFloat(), 0f, 60, 0.5f, 1f), 1.5f, t.line, alpha = 0.7f, taper = 4f)
        wash(oval(c, y + h - 21f, 47f, 11f, PI.toFloat(), 0f, 26) + oval(c, y + h - 11f, 45f, 11f, 0f, PI.toFloat(), 26), t.clay(0xFFC6DBCF))
        brush(curve(Offset(c - rx + 7f, y + 24f), Offset(c - rx + 7f, y + 44f), Offset(c - rx + 16f, y + 58f), Offset(c - rx + 27f, y + 70f)), 4.5f, t.shine, alpha = 0.62f, taper = 4f)
    }
    brush(oval(c, y + h - 21f, 47f, 11f, PI.toFloat(), 0f, 26, 0.3f, 2f), 1.9f, t.line, alpha = 0.9f, taper = 6f)
    brush(body, 2.9f, t.line, phase = 0.6f, taper = 60f)
    val rim = oval(c, y, rx, ry, n = 120, wob = 0.7f, p = 3f)
    val inner = oval(c, y, rx - 8f, ry - 7f, n = 120, wob = 0.5f, p = 1f)
    wash(rim, t.clay(0xFFE4EFE8))
    wash(inner, t.clay(0xFFDACDB3))
    inside(inner) {
        wash(oval(c + 5f, y + 6f, rx - 10f, ry - 9f, n = 70, wob = 1f, p = 2f), t.clay(0xFFE8DFCA))
        wash(oval(c + 9f, y + 12f, rx - 22f, ry - 14f, n = 70, wob = 1.5f, p = 3f), t.clay(0xFFF1EADA))
        wash(oval(c + 8f, y + 18f, 62f, 22f, n = 50, wob = 2f, p = 5f), t.clay(0xFFF7F2E6))
    }
    brush(inner, 1.9f, t.line, closed = true, alpha = 0.92f, phase = 1.1f, breath = 7f)
    brush(rim, 3f, t.line, closed = true, phase = 2f, breath = 6f)
    brush(oval(c, y, rx - 4f, ry - 3.5f, 3.55f, 4.35f, 24), 2f, t.shine, alpha = 0.95f, taper = 5f)
    brush(oval(c, y, rx - 4f, ry - 3.5f, 4.5f, 4.72f, 10), 1.8f, t.shine, alpha = 0.9f, taper = 5f)
}

internal fun DrawScope.paintPond(t: Tones) {
    val x = POND_CENTER.x
    val y = POND_CENTER.y
    wash(oval(x + 2f, y + 3f, POND_RX + 6f, POND_RY + 5f, n = 120, wob = 2.5f, p = 1f), t.water(0xFFE8F1EF), t.pondEdge)
    val shape = oval(x, y, POND_RX, POND_RY, n = 160, wob = 2.6f, p = 2f)
    wash(shape, t.water(0xFFD6E7E6))
    inside(shape) {
        wash(oval(x + 30f, y + 40f, 128f, 70f, n = 70, wob = 7f, p = 3f), t.water(0xFFCCE1E1), 0.7f)
        wash(oval(x + 50f, y + 60f, 108f, 48f, n = 50, wob = 6f, p = 6f), t.water(0xFFC2DADB), 0.6f)
        wash(oval(x - 46f, y - 44f, 96f, 46f, n = 70, wob = 7f, p = 5f), t.water(0xFFE3EFED), 0.8f)
        wash(oval(x - 64f, y - 56f, 60f, 24f, n = 50, wob = 5f, p = 8f), t.water(0xFFEEF5F3), 0.8f)
        fun ripple(wx: Float, wy: Float, len: Float, lines: Int, amp: Float) {
            for (k in 0 until lines) {
                val points = List(27) { i ->
                    val u = i / 26f
                    Offset(wx + len * u + k * 5f, wy + k * 7f + sin(u * TAU * 1.1f + k) * amp)
                }
                brush(points, 1.5f, t.waterLine, alpha = 0.52f - 0.1f * k, phase = wx + k, taper = 4f)
            }
        }
        ripple(46f, 92f, 62f, 3, 2.6f)
        ripple(150f, 62f, 56f, 2, 2.2f)
        ripple(118f, 126f, 70f, 3, 2.8f)
        ripple(214f, 140f, 66f, 3, 2.6f)
        ripple(146f, 192f, 62f, 3, 2.4f)
        ripple(52f, 146f, 36f, 2, 2f)
    }
    brush(oval(x, y, POND_RX, POND_RY, -1.05f, 2.1f, 110, 2.6f, 2f), 2.5f, t.waterLine, phase = 1f, taper = 5f)
    brush(oval(x, y, POND_RX, POND_RY, 2.32f, 3.72f, 60, 2.6f, 2f), 2.2f, t.waterLine, phase = 2f, taper = 5f)
    brush(oval(x, y, POND_RX, POND_RY, 3.92f, 4.92f, 50, 2.6f, 2f), 1.9f, t.waterLine, phase = 3f, taper = 5f)
    wash(oval(84f, 201f, 58f, 25f, n = 50, wob = 2f, p = 1f), t.leafShadow, 0.32f)
    wash(oval(262f, 186f, 38f, 15f, n = 40, wob = 1f, p = 2f), t.leafShadow, 0.32f)
    wash(oval(258f, 92f, 42f, 17f, n = 40, wob = 1f, p = 3f), t.leafShadow, 0.3f)
}

internal fun DrawScope.paintLeaf(t: Tones, cx: Float, cy: Float, rx: Float, ry: Float, rot: Float, seed: Float) {
    translate(cx, cy) {
        rotate(rot * 180f / PI.toFloat(), Offset.Zero) {
            val notch = 0.15f
            val shape = List(65) { i ->
                val a = notch + (TAU - 2 * notch) * i / 64
                val w = wobble(a, 5f, seed) * 1.5f
                Offset((rx + w) * cos(a), (ry + w * 0.6f) * sin(a))
            } + Offset(rx * 0.06f, 0f)
            wash(shape, t.plant(0xFFC5D8B2))
            inside(shape) {
                wash(oval(rx * 0.28f, ry * 0.3f, rx * 0.8f, ry * 0.75f, n = 40, wob = 2f, p = seed), t.plant(0xFFB3CB9D), 0.7f)
                wash(oval(-rx * 0.42f, -ry * 0.34f, rx * 0.42f, ry * 0.42f, n = 30, wob = 1f, p = seed + 1f), t.plant(0xFFD8E6C9), 0.8f)
            }
            for (i in 0 until 9) {
                val a = notch + 0.28f + (TAU - 2 * notch - 0.56f) * i / 8
                brush(
                    curve(
                        Offset(rx * 0.06f, 0f),
                        Offset(rx * 0.3f * cos(a), ry * 0.3f * sin(a)),
                        Offset(rx * 0.6f * cos(a + 0.05f), ry * 0.6f * sin(a + 0.05f)),
                        Offset(rx * 0.86f * cos(a + 0.08f), ry * 0.86f * sin(a + 0.08f)),
                        12,
                    ),
                    1.15f, t.line, alpha = 0.42f, phase = i.toFloat(), taper = 3f,
                )
            }
            brush(shape, 2.1f, t.line, closed = true, phase = seed, breath = 7f)
        }
    }
}

internal fun DrawScope.paintBloom(t: Tones, cx: Float, cy: Float, s: Float) {
    fun one(a: Float, length: Float, w: Float, fill: Long) {
        val tx = cx + sin(a) * length * s
        val ty = cy - cos(a) * length * s
        val bx = cx + sin(a) * 3f * s
        val by = cy + 2f * s
        val p = petal(bx, by, tx, ty, w * s)
        wash(p, t.plant(fill))
        inside(p) {
            wash(oval(tx, ty, w * s * 1.1f, length * s * 0.34f, n = 20), t.plant(0xFFE9A794), 0.5f)
            wash(oval(bx, by, w * s * 0.8f, length * s * 0.26f, n = 20), t.plant(0xFFFBF0E6), 0.85f)
        }
        brush(p, 2.1f, t.line, closed = true, phase = a * 5f, breath = 5f)
    }
    for (a in listOf(-1.35f, 1.35f, -0.92f, 0.92f)) one(a, 27f, 10f, 0xFFF4D2C4)
    for (a in listOf(-0.48f, 0.48f)) one(a, 33f, 11f, 0xFFF6D8CB)
    one(0f, 36f, 11.5f, 0xFFF8DED2)
    for (a in listOf(-0.78f, 0.78f)) one(a, 21f, 10f, 0xFFF7DCD0)
    for (a in listOf(-0.32f, 0.32f)) one(a, 20f, 9.5f, 0xFFFAE6DB)
}

/**
 * What comes down on the page with the season (雨天曼陀羅華, as the land's flowers rain, and as our own year turns):
 * a round petal in spring, a lotus petal in summer, a ginkgo leaf in autumn, a flake of snow in winter.
 */
internal enum class Drift {
    Petal, Lotus, Leaf, Snow;

    companion object {
        fun of(month: Int): Drift = when (month) {
            in 3..5 -> Petal
            in 6..8 -> Lotus
            in 9..11 -> Leaf
            else -> Snow
        }
    }
}

/** A lotus's own petal, long and pointed, blushing towards its tip. */
internal fun DrawScope.paintLotusPetal(t: Tones, s: Float) {
    val p = petal(0f, s, 0f, -s, s * 0.5f)
    wash(p, t.plant(0xFFF8DED2))
    inside(p) {
        wash(oval(0f, -s * 0.78f, s * 0.5f, s * 0.5f, n = 16), t.plant(0xFFE9A794), 0.6f)
        wash(oval(0f, s * 0.7f, s * 0.4f, s * 0.4f, n = 16), t.plant(0xFFFBF0E6), 0.8f)
    }
    brush(listOf(Offset(0f, s * 0.75f), Offset(0.3f, -s * 0.4f)), 0.6f, t.line, alpha = 0.3f, taper = 8f)
    brush(p, 1.05f, t.line, closed = true, alpha = 0.8f, phase = 2f, breath = 4f)
}

/** A ginkgo leaf: a fan with a notch in its edge, on its stalk. */
internal fun DrawScope.paintGinkgo(t: Tones, s: Float) {
    val base = Offset(0f, s * 0.35f)
    val edge = List(25) { i ->
        val a = -1.05f + 2.1f * i / 24f
        val notch = 1f - 0.16f * kotlin.math.exp(-(a * a) / 0.006f)
        val wave = 1f + 0.035f * sin(a * 11f)
        Offset(sin(a) * s * notch * wave, base.y - cos(a) * s * notch * wave)
    }
    val fan = listOf(base) + edge
    wash(fan, t.plant(0xFFE6BC52))
    inside(fan) { wash(oval(0f, base.y - s, s * 0.9f, s * 0.38f, n = 18), t.plant(0xFFD39A3A), 0.5f) }
    for (k in -2..2) brush(listOf(base, Offset(sin(k * 0.38f) * s * 0.8f, base.y - cos(k * 0.38f) * s * 0.8f)), 0.45f, t.line, alpha = 0.28f, taper = 8f)
    brush(fan, 1.05f, t.line, closed = true, alpha = 0.8f, phase = 3f, breath = 4f)
    brush(curve(base, Offset(0.5f, s * 0.6f), Offset(1.5f, s * 0.8f), Offset(2.6f, s), 8), 1f, t.line, alpha = 0.8f, taper = 6f)
}

/** A flake of snow: six arms, each with a pair of twigs, in a pale ink that still shows on white paper. */
internal fun DrawScope.paintFlake(t: Tones, s: Float) {
    val ink = t.clay(0xFF8EA6B8)
    for (i in 0 until 6) {
        val a = i * 1.0472f
        val dir = Offset(sin(a), -cos(a))
        brush(listOf(Offset.Zero, dir * s), 1.1f, ink, alpha = 0.85f, taper = 5f)
        val at = dir * (s * 0.58f)
        for (side in listOf(-0.75f, 0.75f)) {
            val b = a + side
            brush(listOf(at, at + Offset(sin(b), -cos(b)) * (s * 0.32f)), 0.8f, ink, alpha = 0.75f, taper = 5f)
        }
    }
    wash(oval(0f, 0f, 1.2f, 1.2f, n = 10), ink, 0.8f)
}

/** A petal of the flowers that rain there: round and light, so that it is not taken for a leaf. */
internal fun DrawScope.paintPetal(t: Tones, s: Float) {
    val p = petal(0f, s, 0f, -s, s * 0.74f)
    wash(p, t.plant(0xFFF7DDD2))
    inside(p) { wash(oval(0f, -s * 0.72f, s * 0.6f, s * 0.42f, n = 16), t.plant(0xFFEFBFB0), 0.55f) }
    brush(p, 1.05f, t.line, closed = true, alpha = 0.8f, phase = 1f, breath = 4f)
}

/** The jar's outline, about its own middle, drawn in by [inset]. */
private fun jarOutline(inset: Float = 0f): List<Offset> {
    val down = List(70) { i -> -52f + 104f * i / 69f }
    return down.map { Offset(-JarShape.halfWidth(it) + inset, it) } + Offset(0f, 54f) + down.asReversed().map { Offset(JarShape.halfWidth(it) - inset, it) }
}

internal fun DrawScope.paintJarBack(t: Tones) {
    val o = jarOutline()
    // At night the glass is mostly the dark seen through it, a breath of green on it, or it reads as a stone jar.
    val body = if (t.dark) 0.2f else 0.72f
    wash(o, t.glass(0xFFE2F0EC), body)
    inside(o) {
        wash(oval(8f, 16f, 38f, 40f, n = 40, wob = 1.5f, p = 2f), t.glass(0xFFCFE4DF), if (t.dark) 0.16f else 0.7f)
        wash(oval(-10f, -6f, 24f, 26f, n = 30, wob = 1f, p = 5f), t.glass(0xFFF2F8F6), if (t.dark) 0.22f else 0.75f)
    }
}

internal fun DrawScope.paintJarFront(t: Tones) {
    val o = jarOutline()
    inside(o) {
        for (deg in listOf(-48f, 48f, -26f, 26f, 0f)) {
            val a = deg * PI.toFloat() / 180f
            val si = sin(a)
            val co = cos(a)
            brush(petal(si * 16f, 53f, si * 33f, 30f + 8f * co, 3f + 4.6f * co), 0.95f, t.line, closed = true, alpha = 0.55f, phase = deg, breath = 5f)
        }
        brush(curve(Offset(-30f, -16f), Offset(-38f, -6f), Offset(-40f, 8f), Offset(-36f, 22f), 16), 3.2f, t.shine, alpha = 0.82f, taper = 4f)
        brush(curve(Offset(-23f, -13f), Offset(-27f, -9f), Offset(-29f, -4f), Offset(-30f, 1f), 8), 1.6f, t.shine, alpha = 0.7f, taper = 4f)
    }
    val rim = oval(0f, -52f, 15.5f, 4f, n = 36, wob = 0.2f, p = 1f)
    wash(rim, t.glass(0xFFEEF6F3))
    brush(rim, 1.5f, t.line, closed = true, phase = 1f, breath = 5f)
    brush(oval(0f, -41f, 12.5f, 2.6f, 0.1f, 3.04f, 18, 0.1f, 2f), 1f, t.line, alpha = 0.6f, taper = 4f)
    val ys = List(70) { i -> -51f + 103f * i / 69f }
    brush(ys.map { Offset(-JarShape.halfWidth(it), it) }, 2.2f, t.line, phase = 0.7f, taper = 40f)
    brush(ys.map { Offset(JarShape.halfWidth(it), it) }, 2.2f, t.line, phase = 1.9f, taper = 40f)
    brush(oval(0f, 52f, 25f, 4.6f, 0f, 3.14f, 20, 0.2f, 3f), 2.2f, t.line, taper = 14f)
}

/** The bean itself, a little bent, its scar on the inner side; black and white are the same bean. */
private fun beanOutline(r: Float): List<Offset> = List(73) { i ->
    val a = TAU * i / 72
    val ca = cos(a)
    val sa = sin(a)
    Offset(r * 1.16f * ca, r * 0.86f * sa - r * 0.11f * ca * ca + r * 0.05f)
}

private fun List<Offset>.turned(a: Float): List<Offset> {
    val c = cos(a)
    val s = sin(a)
    return map { Offset(it.x * c - it.y * s, it.x * s + it.y * c) }
}

/** The bean lying turned by [turn]: its shape and scar go with it, but the light stays where it is, above and to the left. */
private fun DrawScope.paintBean(t: Tones, white: Boolean, turn: Float) {
    val r = LedgerArt.BEAN_BODY
    val shape = beanOutline(r).turned(turn)
    if (white) {
        // Light from above and to the left, falling off round the bean's body, never a line across it.
        drawPath(pathOf(shape), whiteBeanLight(r))
    } else {
        wash(shape, Color(0xFF3D342D))
    }
    inside(shape) {
        if (!white) {
            wash(oval(r * 0.1f, r, r * 1.3f, r * 0.56f, n = 30), Color(0xFF2C2520))
            brush(curve(Offset(-r * 0.92f, -r * 0.2f), Offset(-r * 0.72f, -r * 0.42f), Offset(-r * 0.5f, -r * 0.34f), Offset(-r * 0.34f, -r * 0.22f), 10), r * 0.17f, Color(0xFF85776A), alpha = 0.9f, taper = 4f)
        }
    }
    brush(curve(Offset(-r * 0.24f, -r * 0.62f), Offset(-r * 0.1f, -r * 0.54f), Offset(r * 0.12f, -r * 0.54f), Offset(r * 0.24f, -r * 0.62f), 12).turned(turn), r * 0.15f, if (white) Color(0xFFBBA886) else Color(0xFF958676), taper = 4f)
    brush(shape, r * 0.17f, if (white) t.line else t.blackRing, closed = true, phase = if (white) 1f else 2f, breath = 6f)
}

/** The white bean's light: bright where the light falls, and a warm shade round where it turns away. */
private fun whiteBeanLight(r: Float) = Brush.radialGradient(
    0f to Color(0xFFFFFDF8),
    0.45f to Color(0xFFF8F1E3),
    1f to Color(0xFFDCCCAD),
    center = Offset(-r * 0.4f, -r * 0.5f),
    radius = r * 2.1f,
)

/** A small bean for the lists: the same bean lying aslant, scar and all, ringed in the page's own ink so that either shows on any ground. */
internal fun DrawScope.smallBean(white: Boolean, ring: Color) {
    val r = size.minDimension / 2.5f
    translate(size.width / 2f, size.height / 2f) {
        rotate(-24f, Offset.Zero) {
            val outline = beanOutline(r)
            val shape = pathOf(outline)
            // Shaded as the large beans are, so that a white one reads as a bean, not an empty ring to be ticked.
            if (white) {
                drawPath(shape, whiteBeanLight(r))
            } else {
                drawPath(shape, Color(0xFF3D342D))
                clipPath(shape) {
                    drawPath(pathOf(oval(r * 0.1f, r, r * 1.3f, r * 0.56f, n = 20)), Color(0xFF2C2520))
                    brush(curve(Offset(-r * 0.92f, -r * 0.2f), Offset(-r * 0.72f, -r * 0.42f), Offset(-r * 0.5f, -r * 0.34f), Offset(-r * 0.34f, -r * 0.22f), 8), r * 0.2f, Color(0xFF85776A), alpha = 0.9f, taper = 4f)
                }
            }
            brush(
                curve(Offset(-r * 0.3f, -r * 0.56f), Offset(-r * 0.1f, -r * 0.46f), Offset(r * 0.12f, -r * 0.46f), Offset(r * 0.3f, -r * 0.56f), 8),
                r * 0.2f,
                if (white) Color(0xFFBBA886) else Color(0xFF958676),
                taper = 4f,
            )
            drawPath(shape, ring, style = androidx.compose.ui.graphics.drawscope.Stroke(max(1f, r * 0.2f)))
        }
    }
}
