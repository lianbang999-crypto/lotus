package org.foyue.lotus.ui.lotus

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.foyue.lotus.R

/** A layer's picture and where it lies, in its picture's own pixels (the master's 800 at 0.8). */
internal class RigLayer(val bitmap: Bitmap, val x: Float, val y: Float)

/**
 * The child's layers, cut from the one master by tools/art/RigLayers.java. Read once, off the main
 * thread, and kept: every 蓮寶 on the screen shares them. The face and the flower are not pictures.
 */
internal class LotusArt private constructor(
    val head: RigLayer, val hair: RigLayer, val body: RigLayer, val arms: RigLayer,
    val handLeft: RigLayer, val handRight: RigLayer, val footLeft: RigLayer, val footRight: RigLayer,
    /** The seated bib: its cloth as plain shade, the gold on it, and its straps, likewise plain. */
    val cloth: RigLayer, val trim: RigLayer, val straps: RigLayer,
    /** Each other posture is a body with holes where its cloth shows through. */
    val palmsBody: RigLayer, val palmsCloth: RigLayer, val stillBody: RigLayer, val stillCloth: RigLayer,
    val standTorso: RigLayer, val standCloth: RigLayer, val legLeft: RigLayer, val legRight: RigLayer,
) {
    companion object {
        private val lock = Mutex()

        @Volatile
        var loaded: LotusArt? = null
            private set

        /**
         * The layers, decoded side by side rather than one after another: 19 pictures, 8 MB once decoded, which the
         * launch screen waits for. [LotusApp] begins this as the app starts, so the page usually finds them ready.
         */
        suspend fun load(context: Context): LotusArt = loaded ?: lock.withLock {
            loaded ?: withContext(Dispatchers.Default) {
                val app = context.applicationContext
                fun layer(id: Int, x: Int, y: Int): Deferred<RigLayer> = async {
                    val options = BitmapFactory.Options().apply {
                        inScaled = false
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    val b = BitmapFactory.decodeResource(app.resources, id, options)
                    // The bar's small face is a tenth of this: without these levels it would shimmer.
                    b.setHasMipMap(true)
                    RigLayer(b, x.toFloat(), y.toFloat())
                }
                // The largest first, so the cores finish together.
                val palmsBody = layer(R.drawable.lotus_rig_palms_body, 65, 293)
                val stillBody = layer(R.drawable.lotus_rig_still_body, 65, 303)
                val body = layer(R.drawable.lotus_rig_body, 64, 384)
                val standTorso = layer(R.drawable.lotus_rig_stand_torso, 67, 80)
                val arms = layer(R.drawable.lotus_rig_arms, 64, 465)
                val head = layer(R.drawable.lotus_rig_head, 71, 68)
                val legLeft = layer(R.drawable.lotus_rig_stand_leg_l, 140, 549)
                val legRight = layer(R.drawable.lotus_rig_stand_leg_r, 320, 549)
                val cloth = layer(R.drawable.lotus_rig_cloth, 176, 489)
                val standCloth = layer(R.drawable.lotus_rig_stand_cloth, 164, 222)
                val palmsCloth = layer(R.drawable.lotus_rig_palms_cloth, 159, 439)
                val stillCloth = layer(R.drawable.lotus_rig_still_cloth, 180, 442)
                val trim = layer(R.drawable.lotus_rig_trim, 177, 489)
                val hair = layer(R.drawable.lotus_rig_hair, 172, 32)
                val footLeft = layer(R.drawable.lotus_rig_foot_l, 210, 796)
                val footRight = layer(R.drawable.lotus_rig_foot_r, 310, 796)
                val handLeft = layer(R.drawable.lotus_rig_hand_l, 108, 648)
                val handRight = layer(R.drawable.lotus_rig_hand_r, 410, 648)
                val straps = layer(R.drawable.lotus_rig_straps, 233, 444)
                LotusArt(
                    head = head.await(), hair = hair.await(), body = body.await(), arms = arms.await(),
                    handLeft = handLeft.await(), handRight = handRight.await(), footLeft = footLeft.await(), footRight = footRight.await(),
                    cloth = cloth.await(), trim = trim.await(), straps = straps.await(),
                    palmsBody = palmsBody.await(), palmsCloth = palmsCloth.await(), stillBody = stillBody.await(), stillCloth = stillCloth.await(),
                    standTorso = standTorso.await(), standCloth = standCloth.await(), legLeft = legLeft.await(), legRight = legRight.await(),
                ).also { loaded = it }
            }
        }
    }
}

/**
 * A frame to draw the world in, how far the flower is drawn in, and, for the child small in a bar, where on the canvas
 * it fades out below ([fadeFrom] to [fadeTo], in px; none when [fadeFrom] is past the foot).
 */
class LotusPlaced(val frame: LotusFrame, val flower: Float, val fadeFrom: Float = Float.MAX_VALUE, val fadeTo: Float = Float.MAX_VALUE)

/** How the world, or the head, is fitted to a canvas. */
class LotusFrame(val scale: Float, val left: Float, val top: Float) {
    fun worldX(px: Float) = (px - left) / scale
    fun worldY(py: Float) = (py - top) / scale

    companion object {
        /** The child and a flower drawn in by [SMALL_FLOWER], filling a small square from the crown to the flower's foot. */
        fun small(w: Float, h: Float): LotusFrame {
            val scale = min(w, h) / SMALL_VIEW
            return LotusFrame(scale, w / 2f - WORLD_CX * scale, h - SMALL_FOOT * scale)
        }

        /** The child from the crown to the chest, as Muse shows its own small: for a bar or a list, fading out below. */
        fun bust(w: Float, h: Float): LotusFrame {
            val side = min(w, h)
            val scale = side / BUST_VIEW
            return LotusFrame(scale, w / 2f - WORLD_CX * scale, (h - side) / 2f - BUST_TOP * scale)
        }

        /** The whole flower with the child on it. */
        /** The whole child on its flower, in the painter's own units: the box [whole] fits. */
        const val WHOLE_W = 344f
        const val WHOLE_H = 330f

        fun whole(w: Float, h: Float): LotusFrame {
            val scale = min(w / WHOLE_W, h / WHOLE_H)
            return LotusFrame(scale, (w - 360f * scale) / 2f, h * .5f - 312f * scale)
        }
    }
}

/** How far the flower is drawn in round the child when both are small. */
internal const val SMALL_FLOWER = .62f
private const val SMALL_VIEW = 262f
/**
 * The bust's square, as Muse frames its own in a round place: a little air above the tuft, the head about seven
 * tenths of the width with its ears clear of a circle's edge, down to the waist, where it has faded out.
 */
private const val BUST_TOP = 141f
private const val BUST_VIEW = 214f
/** Where in a bust's square the fade begins and ends, as a part of its height: gone before a circle's foot narrows. */
internal const val BUST_FADE_FROM = .62f
internal const val BUST_FADE_TO = .9f
private const val SMALL_FOOT = 452f

private const val RIG_PER_LAYER = 1.25f

/** Where a bib lies in the master's space, for what is sewn on it: its middle, top, tip, widest row and half its width there. */
private class BibShape(val cx: Float, val top: Float, val tip: Float, val wide: Float, val half: Float)

private val SEATED_BIB = BibShape(400f, 612f, 958f, 778f, 172f)
private val PALMS_BIB = BibShape(400f, 616f, 949f, 800f, 190f)
private val STILL_BIB = BibShape(400f, 618f, 900f, 797f, 160f)
private val STAND_BIB = BibShape(400f, 354f, 702f, 553f, 172f)

/** Draws a [LotusStage]. Holds its own paths and shaders, so a frame with nothing changed allocates nothing. */
internal class LotusPainter(private val art: LotusArt) {
    private val plain = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    private inner class PetalInk(val petal: Petal) {
        val outline = Path()
        val veins = Path()
        val left = FloatArray((PETAL_STEPS + 1) * 2)
        val right = FloatArray((PETAL_STEPS + 1) * 2)
        val midrib = Path()
        var gradient: Shader? = null
        var side: Shader? = null
        var rim: Shader? = null
        var bloomRim: Shader? = null
        var op = -1f
        var press = 9f
        var tilt = 9f
        var vein = 0
        private var shownFrom: Bloom? = null
        private var shownTo: Bloom? = null
        private var shownMix = -1f

        fun refresh(nextOp: Float, nextTilt: Float, from: Bloom, to: Bloom, mix: Float) {
            val sameColour = from === shownFrom && to === shownTo && abs(mix - shownMix) < .004f
            if (sameColour && abs(nextOp - op) < .0005f && abs(petal.press - press) < .002f && abs(nextTilt - tilt) < .002f) return
            shownFrom = from
            shownTo = to
            shownMix = mix
            op = nextOp
            press = petal.press
            tilt = nextTilt
            petal.edges(op, tilt, left, right)
            outline.rewind()
            outline.moveTo(left[0], left[1])
            for (k in 1 until PETAL_STEPS) {
                outline.quadTo(left[k * 2], left[k * 2 + 1], (left[k * 2] + left[k * 2 + 2]) / 2f, (left[k * 2 + 1] + left[k * 2 + 3]) / 2f)
            }
            outline.lineTo(left[PETAL_STEPS * 2], left[PETAL_STEPS * 2 + 1])
            for (k in PETAL_STEPS - 1 downTo 1) {
                outline.quadTo(right[k * 2], right[k * 2 + 1], (right[k * 2] + right[k * 2 - 2]) / 2f, (right[k * 2 + 1] + right[k * 2 - 1]) / 2f)
            }
            outline.close()
            veins.rewind()
            for (v in -4..4) {
                val m = (v / 6.4f + 1f) / 2f
                val lim = PETAL_STEPS - 2 - abs(v) * 2
                for (k in 1..lim) {
                    val px = left[k * 2] + (right[k * 2] - left[k * 2]) * m
                    val py = left[k * 2 + 1] + (right[k * 2 + 1] - left[k * 2 + 1]) * m
                    if (k == 1) veins.moveTo(px, py) else veins.lineTo(px, py)
                }
            }
            midrib.rewind()
            for (k in 1..PETAL_STEPS * 7 / 10) {
                val px = (left[k * 2] + right[k * 2]) / 2f
                val py = (left[k * 2 + 1] + right[k * 2 + 1]) / 2f
                if (k == 1) midrib.moveTo(px, py) else midrib.lineTo(px, py)
            }
            // A bud is pink most of its length; the colour draws back to the tips as it opens.
            gradient = LinearGradient(
                left[0], left[1], left[PETAL_STEPS * 2], left[PETAL_STEPS * 2 + 1],
                intArrayOf(
                    mixColor(from.root, to.root, mix),
                    mixColor(midOf(from), midOf(to), mix),
                    mixColor(tipOf(from), tipOf(to), mix),
                    mixColor(edgeOf(from), edgeOf(to), mix),
                ),
                floatArrayOf(0f, lerp(.16f, .4f, op), lerp(.6f, .84f, op), 1f),
                Shader.TileMode.CLAMP,
            )
            vein = mixColor(from.vein, to.vein, mix)
            // Roundness: light from the upper left, the far side turning away.
            val a = (PETAL_STEPS * 3 / 7) * 2
            val litLeft = left[a] < right[a]
            side = LinearGradient(
                left[a], left[a + 1], right[a], right[a + 1],
                intArrayOf(if (litLeft) LIT else TURNED, 0x00FFFFFF, if (litLeft) TURNED else LIT),
                floatArrayOf(0f, .5f, 1f),
                Shader.TileMode.CLAMP,
            )
            // The rim: lit and thin low down, deepening to the point.
            val edge = mixColor(edgeOf(from), edgeOf(to), mix)
            bloomRim = LinearGradient(
                left[0], left[1], left[PETAL_STEPS * 2], left[PETAL_STEPS * 2 + 1],
                intArrayOf(withAlpha(edge, 0), withAlpha(edge, 0), withAlpha(edge, 150)),
                floatArrayOf(0f, .5f, 1f),
                Shader.TileMode.CLAMP,
            )
            rim = LinearGradient(
                left[0], left[1], left[PETAL_STEPS * 2], left[PETAL_STEPS * 2 + 1],
                intArrayOf(0x90FFFFFF.toInt(), 0x60FFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, .45f, .8f),
                Shader.TileMode.CLAMP,
            )
        }

        private fun midOf(b: Bloom) = if (b.seven) SEVEN[petal.index % SEVEN.size].first else b.mid
        private fun tipOf(b: Bloom) = if (b.seven) SEVEN[petal.index % SEVEN.size].second else b.tip
        private fun edgeOf(b: Bloom) = if (b.seven) SEVEN[petal.index % SEVEN.size].second else b.edge

        fun draw(c: Canvas) {
            // The one above lays a soft shadow on the one beneath: passes growing outward, no blur, the same on every phone.
            fill.shader = null
            fill.color = SHADOW
            fill.style = Paint.Style.FILL_AND_STROKE
            fill.strokeJoin = Paint.Join.ROUND
            for (o in SHADOW_REACH) {
                fill.strokeWidth = o * .9f
                c.translate(0f, o)
                c.drawPath(outline, fill)
                c.translate(0f, -o)
            }
            fill.style = Paint.Style.FILL
            fill.strokeWidth = 0f
            fill.color = Color.WHITE
            fill.shader = gradient
            c.drawPath(outline, fill)
            fill.shader = side
            c.drawPath(outline, fill)
            fill.shader = null
            line.shader = null
            line.strokeWidth = .24f
            line.color = vein
            line.alpha = 40
            c.drawPath(veins, line)
            line.strokeWidth = 1.5f
            line.color = Color.WHITE
            line.alpha = 26
            c.drawPath(midrib, line)
            line.alpha = 255
            line.strokeWidth = .55f
            line.shader = rim
            c.drawPath(outline, line)
            line.strokeWidth = .7f
            line.shader = bloomRim
            c.drawPath(outline, line)
            line.shader = null
        }
    }

    private var inks: Pair<List<PetalInk>, List<PetalInk>>? = null
    private var inksOf: LotusStage? = null

    private fun inksFor(stage: LotusStage): Pair<List<PetalInk>, List<PetalInk>> {
        val have = inks
        if (have != null && inksOf === stage) return have
        return (stage.far.map { PetalInk(it) } to stage.near.map { PetalInk(it) }).also {
            inks = it
            inksOf = stage
        }
    }

    private val unitShadow = RadialGradient(0f, 0f, 1f, intArrayOf(0x21826464, 0x0D826464, 0x00826464), floatArrayOf(0f, .7f, 1f), Shader.TileMode.CLAMP)
    private var glowOf: Bloom? = null
    private var unitGlow: Shader? = null

    private fun glowFor(b: Bloom): Shader {
        val have = unitGlow
        if (have != null && glowOf === b) return have
        glowOf = b
        return RadialGradient(
            0f, 0f, 1f,
            intArrayOf(b.glow, withAlpha(b.glow, 107), withAlpha(b.glow, 0)),
            floatArrayOf(0f, .5f, 1f),
            Shader.TileMode.CLAMP,
        ).also { unitGlow = it }
    }

    // The child's shape through the bud's petals, and the first light at its tip.
    private val unitWarm = RadialGradient(0f, 0f, 1f, intArrayOf(0x4AC8785A, 0x2EC8785A, 0x00C8785A), floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
    private val unitSeam = RadialGradient(0f, 0f, 1f, intArrayOf(0xFFFFF8E2.toInt(), 0x90FFEFC4.toInt(), 0x00FFEFC4), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
    private val unitHeart = RadialGradient(0f, 0f, 1f, intArrayOf(0x2CC47A62, 0x16C47A62, 0x00C47A62), floatArrayOf(.2f, .7f, 1f), Shader.TileMode.CLAMP)
    private val unitContact = RadialGradient(0f, 0f, 1f, intArrayOf(0x4C8A5238, 0x268A5238, 0x008A5238), floatArrayOf(.3f, .72f, 1f), Shader.TileMode.CLAMP)
    private val unitGold = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(0xFFF5CF6E.toInt(), 0x90F6DC97.toInt(), 0x00F6DC97),
        floatArrayOf(0f, .6f, 1f),
        Shader.TileMode.CLAMP,
    )
    private val pearlShade = RadialGradient(
        -.35f, -.4f, 1.3f,
        intArrayOf(Color.WHITE, Color.parseColor("#F4EFE9"), Color.parseColor("#CFC6BC")),
        floatArrayOf(.08f, .7f, 1f),
        Shader.TileMode.CLAMP,
    )
    private val blushShade = RadialGradient(0f, 0f, 74f, intArrayOf(0xFFFA9696.toInt(), 0x00FA9696), null, Shader.TileMode.CLAMP)
    private val eyeShade = RadialGradient(
        -3f, -5f, 31f,
        intArrayOf(Color.parseColor("#332420"), Color.parseColor("#120B09"), Color.parseColor("#060403")),
        floatArrayOf(0f, .62f, 1f),
        Shader.TileMode.CLAMP,
    )
    private val satin = RadialGradient(0f, 0f, 170f, intArrayOf(0x1EFFFFFF, 0x0CFFFFFF, 0x00FFFFFF), floatArrayOf(.05f, .55f, 1f), Shader.TileMode.CLAMP)
    private val satinAt = Matrix()
    private val satinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = satin
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    }
    private val bibBounds = RectF()

    // The bib is one woven sheet, drawn through a grid that hangs from its top hem.
    private val meshColumns = 8
    private val meshRows = 18
    private val mesh = FloatArray((meshColumns + 1) * (meshRows + 1) * 2)

    private fun withAlpha(color: Int, a: Int) = (color and 0xFFFFFF) or (a shl 24)

    private fun mixColor(a: Int, b: Int, m: Float): Int {
        if (m <= 0f) return a
        if (m >= 1f) return b
        fun ch(shift: Int) = lerp(((a shr shift) and 255).toFloat(), ((b shr shift) and 255).toFloat(), m).toInt()
        return (255 shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** The flower and the child, fitted by [frame]; [flower] draws the flower in round where the child sits. */
    fun drawWhole(c: Canvas, stage: LotusStage, frame: LotusFrame, flower: Float = 1f) {
        val (far, near) = inksFor(stage)
        val tv = stage.openFlower
        val t = stage.t
        c.save()
        c.translate(frame.left, frame.top)
        c.scale(frame.scale, frame.scale)
        val front = stage.near.last().openness(tv)
        flowerOnly(c, flower) { drawGroundShadow(c, ease(clamp01(tv / .85f))) }
        c.save()
        // The bud stands large, and the flower comes down to its own size as it opens.
        val zoom = if (t < .6f) lerp(BUD_ZOOM, 1f, ease(t / .6f)) else 1f
        if (zoom != 1f) c.scale(zoom, zoom, WORLD_CX, BUD_BOTTOM)
        // Knocked from inside, the bud gives round its base.
        val k = if (t < CRACK_AT + .1f) stage.knock.x else 0f
        if (k != 0f) c.scale(1f + k * .02f, 1f - k * .022f, WORLD_CX, BUD_BOTTOM)
        val shake = if (stage.born) 0f else stage.jiggle.x * 1.4f
        if (shake != 0f) c.rotate(shake * 1.15f, WORLD_CX, BUD_BOTTOM)
        flowerOnly(c, flower) {
            far.forEach { paintPetal(it, c, stage, tv) }
            drawHeartShade(c, front)
            drawHeartLight(c, stage, stage.glow.x)
            drawSeat(c, front)
            drawContact(c, stage, front)
        }
        // The child is in there from the start, the near petals hiding it. The tuft is out first, then the head rises as they fall open.
        val rise = ease(clamp01((t - .3f) / .6f))
        val peek = ease(clamp01((t - CRACK_AT) / .14f))
        val grown = lerp(.58f, 1f, rise)
        val drop = lerp(lerp(12f, -6f, peek), 0f, rise)
        // Before the bud cracks only its warm shape shows ([drawInside]); drawn, its brows and hairline would show as dark
        // marks in the gaps at the tip of the closed petals.
        if (t >= CRACK_AT) drawChild(c, stage, grown, drop)
        flowerOnly(c, flower) {
            near.forEach { paintPetal(it, c, stage, tv) }
            if (front > .85f) {
                val a = (front - .85f) / .15f
                JEWELS.forEach { (x, y) -> drawPearl(c, masterX(x), masterY(y), 2.6f, a) }
            }
        }
        if (t < .4f) drawInside(c, stage, k)
        c.restore()
        drawFlowers(c, stage)
        c.restore()
    }

    private inline fun flowerOnly(c: Canvas, flower: Float, draw: () -> Unit) {
        if (flower == 1f) return draw()
        c.save()
        c.scale(flower, flower, WORLD_CX, BASE_Y)
        draw()
        c.restore()
    }

    private fun paintPetal(ink: PetalInk, c: Canvas, stage: LotusStage, tv: Float) {
        val p = ink.petal
        val mix = if (stage.bloomWave >= 1f) 1f else ease(clamp01((stage.bloomWave - stage.waveAt(p)) / .45f))
        ink.refresh(p.openness(tv), stage.tilt, stage.bloomFrom, stage.bloom, mix)
        ink.draw(c)
    }

    /** Through the bud's thin petals, the child's shape, moving when it knocks; and the first light at the tip. */
    private fun drawInside(c: Canvas, stage: LotusStage, k: Float) {
        val t = stage.t
        val shape = (1f - clamp01((t - .16f) / .12f)) * (.7f + .3f * clamp01(abs(k)))
        if (shape > .01f) {
            fill.shader = unitWarm
            fill.alpha = (shape * 255).toInt()
            c.save()
            c.translate(WORLD_CX, 345f - k * 3f)
            c.scale(37f, 37f)
            c.drawCircle(0f, 0f, 1f, fill)
            c.restore()
            c.save()
            c.translate(WORLD_CX, 410f)
            c.scale(36f, 34f)
            c.drawCircle(0f, 0f, 1f, fill)
            c.restore()
            fill.shader = null
            fill.alpha = 255
        }
        val seam = clamp01((t - .15f) / .07f) * (1f - clamp01((t - .3f) / .1f))
        if (seam > .01f) {
            fill.shader = unitSeam
            fill.alpha = (seam * 255).toInt()
            c.save()
            c.translate(WORLD_CX, BUD_TOP + 8f)
            c.scale(12f, 26f)
            c.drawCircle(0f, 0f, 1f, fill)
            c.restore()
            fill.shader = null
            fill.alpha = 255
        }
    }

    /** Only the head, for 蓮寶 in a bar or beside words. */
    fun drawHeadOnly(c: Canvas, stage: LotusStage, w: Float, h: Float) {
        val side = min(w, h)
        val scale = side / HEAD_VIEW
        c.save()
        c.translate((w - side) / 2f, (h - side) / 2f)
        c.scale(scale, scale)
        c.translate(-80f, -12f)
        drawHead(c, stage)
        c.restore()
    }

    private fun drawGroundShadow(c: Canvas, op: Float) {
        val rx = lerp(50f, 150f, op)
        val cy = lerp(BUD_BOTTOM + 2f, masterY(650f), op)
        c.save()
        c.translate(WORLD_CX, cy)
        c.scale(rx, rx * .1f)
        fill.shader = unitShadow
        c.drawCircle(0f, 0f, 1f, fill)
        fill.shader = null
        c.restore()
    }

    /** The glow from the flower's own centre; never on the child. */
    private fun drawHeartLight(c: Canvas, stage: LotusStage, g: Float) {
        if (g < .01f) return
        c.save()
        c.translate(WORLD_CX, lerp(BUD_TOP + 30f, masterY(540f), clamp01(stage.t / .5f)))
        c.scale(118f, 118f)
        fill.shader = glowFor(stage.bloom)
        fill.alpha = (clamp01(g) * 255).toInt()
        c.drawCircle(0f, 0f, 1f, fill)
        fill.alpha = 255
        fill.shader = null
        c.restore()
    }

    /** The flower's heart, deepening behind the child, so that it sits in the flower and not on a picture of one. */
    private fun drawHeartShade(c: Canvas, op: Float) {
        if (op < .2f) return
        c.save()
        c.translate(WORLD_CX, masterY(528f))
        c.scale(112f, 62f)
        fill.shader = unitHeart
        fill.alpha = (clamp01((op - .2f) * 1.6f) * 255).toInt()
        c.drawCircle(0f, 0f, 1f, fill)
        fill.shader = null
        fill.alpha = 255
        c.restore()
    }

    /** The stamens between the feet: a ring of gold threads, each ending in a grain. */
    private fun drawSeat(c: Canvas, op: Float) {
        if (op < .25f) return
        val a = clamp01((op - .25f) * 2.2f)
        val alpha = (a * 255).toInt()
        val cy = masterY(566f)
        val rx = 42f
        c.save()
        c.translate(WORLD_CX, cy)
        c.scale(rx * 1.15f, 13f)
        fill.shader = unitGold
        fill.alpha = alpha
        c.drawCircle(0f, 0f, 1f, fill)
        fill.shader = null
        fill.alpha = 255
        c.restore()
        line.strokeWidth = .42f
        line.color = GOLD_LINE
        line.alpha = (a * 190).toInt()
        fill.color = GOLD_DOT
        fill.alpha = alpha
        for (i in 0 until STAMENS) {
            val angle = i * 2.39996f
            val r = rx * (.42f + (i * 7 % 11) / 11f * .58f)
            val px = WORLD_CX + cos(angle) * r
            val py = cy + sin(angle) * r * .34f - 1.6f
            c.drawLine(WORLD_CX + cos(angle) * 5f, cy + sin(angle) * 1.8f, px, py, line)
            c.drawCircle(px, py, .72f, fill)
        }
        line.alpha = 255
        fill.alpha = 255
    }

    /** Where the child's weight rests on the flower. */
    private fun drawContact(c: Canvas, stage: LotusStage, op: Float) {
        if (op < .6f) return
        val standing = when {
            stage.postureMix >= 1f -> if (stage.posture == LotusPosture.Standing) 1f else 0f
            stage.posture == LotusPosture.Standing -> stage.postureMix
            stage.postureFrom == LotusPosture.Standing -> 1f - stage.postureMix
            else -> 0f
        }
        c.save()
        c.translate(WORLD_CX, BASE_Y - lerp(4f, 1f, standing))
        c.scale(lerp(84f, 52f, standing), lerp(16f, 9f, standing))
        fill.shader = unitContact
        fill.alpha = (clamp01((op - .6f) * 2.5f) * 255).toInt()
        c.drawCircle(0f, 0f, 1f, fill)
        fill.shader = null
        fill.alpha = 255
        c.restore()
    }

    private fun drawPearl(c: Canvas, x: Float, y: Float, r: Float, a: Float) {
        c.save()
        c.translate(x, y)
        c.scale(r, r)
        fill.shader = pearlShade
        fill.alpha = (a * 255).toInt()
        c.drawCircle(0f, 0f, 1f, fill)
        fill.shader = null
        fill.alpha = 255
        c.restore()
    }

    /** What comes down: small five-lobed flowers. */
    private fun drawFlowers(c: Canvas, stage: LotusStage) {
        if (stage.flowers.isEmpty()) return
        val lapX = WORLD_CX + stage.bibOffsetWorld
        val lapY = RIG_TOP + 880f * RIG_SCALE + stage.bibLift.x * RIG_SCALE
        stage.flowers.forEach { p ->
            val a = when (p.state) {
                // Off the crown it stays whole until it drops; out of the lap it fades as it goes.
                Falling.SLIDE -> if (p.toCrown) 1f else clamp01(1f - p.life / 1.6f)
                Falling.THROWN -> clamp01(1.3f - p.life / 1.4f)
                else -> 1f
            }
            val inLap = p.state == Falling.BIB
            c.save()
            // On the crown, and slipping off it, it goes up and down with the head (up on its feet, a nod).
            val onHead = p.state == Falling.CROWN || (p.state == Falling.SLIDE && p.toCrown)
            val headLift = if (onHead) (stage.headY.x + stage.headRise.x) * RIG_SCALE else 0f
            if (inLap) c.translate(lapX + p.x, lapY + p.y) else c.translate(p.x, p.y + headLift)
            c.rotate(Math.toDegrees(p.angle.toDouble()).toFloat())
            c.scale(1.3f, 1.3f)
            drawBlossom(c, stage.bloom.tip, stage.bloom.root, a)
            c.restore()
        }
    }

    private fun drawBlossom(c: Canvas, petal: Int, heart: Int, a: Float) {
        fill.color = petal
        fill.alpha = (a * 255).toInt()
        for (i in 0 until 5) {
            c.save()
            c.rotate(i * 72f)
            c.drawOval(-2.6f, -7.2f, 2.6f, -.6f, fill)
            c.restore()
        }
        fill.color = heart
        fill.alpha = (a * 255).toInt()
        c.drawCircle(0f, 0f, 1.7f, fill)
        fill.alpha = 255
    }

    private fun drawLayer(c: Canvas, l: RigLayer) {
        c.save()
        c.scale(RIG_PER_LAYER, RIG_PER_LAYER)
        c.drawBitmap(l.bitmap, l.x, l.y, plain)
        c.restore()
    }

    private fun drawChild(c: Canvas, stage: LotusStage, grown: Float, drop: Float) {
        c.save()
        c.translate(WORLD_CX + stage.lean.x * 3f, BASE_Y + drop)
        c.rotate(stage.lean.x * 1.2f + stage.sway.x)
        c.scale(RIG_SCALE * grown, RIG_SCALE * grown)
        c.translate(-400f, -RIG_SEAT)
        val br = stage.breath
        val j = stage.jiggle.x
        c.save()
        c.translate(400f, RIG_SEAT)
        c.scale(1f + br * .004f - j * .014f, 1f + br * .009f + j * .018f)
        c.translate(-400f, -RIG_SEAT)
        val mix = stage.postureMix
        val from = stage.postureFrom
        val to = stage.posture
        if (mix >= 1f) {
            drawPosture(c, stage, to)
        } else if (from == LotusPosture.Standing || to == LotusPosture.Standing) {
            // Getting up or sitting down the two shapes differ too much to lie over each other: each is drawn
            // on its way to the other's height, the one going out as the other comes.
            val up = if (to == LotusPosture.Standing) mix else 1f - mix
            val seatedShape = if (to == LotusPosture.Standing) from else to
            drawStretched(c, stage, seatedShape, 1f + ease(up) * .2f, 1f - clamp01((up - .3f) / .45f))
            drawStretched(c, stage, LotusPosture.Standing, lerp(.76f, 1f, ease(up)), clamp01((up - .25f) / .45f))
        } else {
            // The new one comes up over the old, which stays whole under it: no glimpse through the two.
            drawPosture(c, stage, from)
            c.saveLayerAlpha(-200f, 0f, 1000f, 1500f, (mix * 255).toInt())
            drawPosture(c, stage, to)
            c.restore()
        }
        c.restore()
        drawHead(c, stage)
        c.restore()
    }

    private fun drawStretched(c: Canvas, stage: LotusStage, posture: LotusPosture, tall: Float, alpha: Float) {
        if (alpha <= .004f) return
        c.saveLayerAlpha(-200f, -300f, 1000f, 1500f, (alpha * 255).toInt())
        c.save()
        c.scale(lerp(1f, tall, .25f).let { 2f - it }, tall, 400f, RIG_SEAT)
        drawPosture(c, stage, posture)
        c.restore()
        c.restore()
    }

    private fun drawPosture(c: Canvas, stage: LotusStage, posture: LotusPosture) {
        when (posture) {
            LotusPosture.Seated -> {
                drawLayer(c, art.body)
                drawStraps(c, stage)
                drawBib(c, stage)
                drawLayer(c, art.arms)
                turned(c, stage.footL.x, 338f, 1122f) { drawLayer(c, art.footLeft) }
                turned(c, stage.footR.x, 462f, 1122f) { drawLayer(c, art.footRight) }
                turned(c, stage.handL.x, 185f, 822f) { drawLayer(c, art.handLeft) }
                turned(c, -stage.handR.x, 615f, 822f) { drawLayer(c, art.handRight) }
            }
            LotusPosture.Palms -> drawOver(c, stage, art.palmsCloth, art.palmsBody, PALMS_BIB)
            LotusPosture.Still -> drawOver(c, stage, art.stillCloth, art.stillBody, STILL_BIB)
            LotusPosture.Standing -> {
                turned(c, stage.legL.x, HIP_L, HIP_Y) { drawLayer(c, art.legLeft) }
                turned(c, stage.legR.x, HIP_R, HIP_Y) { drawLayer(c, art.legRight) }
                drawOver(c, stage, art.standCloth, art.standTorso, STAND_BIB)
            }
        }
    }

    private fun drawOver(c: Canvas, stage: LotusStage, cloth: RigLayer, body: RigLayer, shape: BibShape) {
        c.save()
        c.scale(RIG_PER_LAYER, RIG_PER_LAYER)
        // The bib turning over shows the one before until half way, as on the seated child.
        c.drawBitmap(worn(cloth, null, shape, if (stage.bibTurn >= .5f) stage.bib else stage.bibFrom), cloth.x, cloth.y, plain)
        c.restore()
        drawLayer(c, body)
    }

    private fun drawStraps(c: Canvas, stage: LotusStage) {
        val turned = stage.bibTurn >= .5f
        strapPaint.colorFilter = tintOf(if (turned) stage.bib else stage.bibFrom)
        c.save()
        c.scale(RIG_PER_LAYER, RIG_PER_LAYER)
        c.drawBitmap(art.straps.bitmap, art.straps.x, art.straps.y, strapPaint)
        c.restore()
    }

    private val strapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tints = HashMap<Int, ColorMatrixColorFilter>()

    /** Plain shade (a plain part of it about 200) under a colour. */
    private fun tintOf(bib: Bib): ColorMatrixColorFilter = tints.getOrPut(bib.cloth) {
        val k = 255f / 200f / 255f
        ColorMatrixColorFilter(
            ColorMatrix().apply {
                setScale(Color.red(bib.cloth) * k, Color.green(bib.cloth) * k, Color.blue(bib.cloth) * k, 1f)
            },
        )
    }

    // A bib on a posture: its cloth coloured, what is sewn on it, and its gold, as one picture. Only the last few are kept.
    private val wornCache = LinkedHashMap<String, Bitmap>()

    private fun worn(cloth: RigLayer, trim: RigLayer?, shape: BibShape, bib: Bib): Bitmap {
        val key = "${cloth.bitmap.hashCode()}/${bib.key}"
        wornCache[key]?.let { return it }
        val made = Bitmap.createBitmap(cloth.bitmap.width, cloth.bitmap.height, Bitmap.Config.ARGB_8888)
        val out = Canvas(made)
        strapPaint.colorFilter = tintOf(bib)
        out.drawBitmap(cloth.bitmap, 0f, 0f, strapPaint)
        strapPaint.colorFilter = null
        out.save()
        out.translate(-cloth.x, -cloth.y)
        out.scale(1f / RIG_PER_LAYER, 1f / RIG_PER_LAYER)
        drawWork(out, bib, shape)
        out.restore()
        // Twice, so the gold stays a clean line however small it is drawn.
        if (trim != null) repeat(2) { out.drawBitmap(trim.bitmap, trim.x - cloth.x, trim.y - cloth.y, plain) }
        made.setHasMipMap(true)
        if (wornCache.size >= 4) wornCache.remove(wornCache.keys.first())
        wornCache[key] = made
        return made
    }

    private val sewn = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }

    /** What is on the cloth, in the master's space, drawn only where there is cloth. */
    private fun drawWork(c: Canvas, bib: Bib, s: BibShape) {
        sewn.color = bib.workColor
        sewn.style = Paint.Style.FILL
        sewn.strokeCap = Paint.Cap.ROUND
        when (bib.work) {
            BibWork.Plain -> Unit
            BibWork.Pearls -> {
                // A string of small pearls just inside the lower edge.
                sewn.color = 0xFFFBF3E2.toInt()
                val n = 8
                for (side in intArrayOf(-1, 1)) for (i in 0..n) {
                    val f = i.toFloat() / n
                    val x = s.cx + side * lerp(s.half - 24f, 0f, f)
                    val y = lerp(s.wide + 4f, s.tip - 30f, f)
                    c.drawCircle(x, y, 7.5f, sewn)
                }
            }
            BibWork.Scroll -> {
                // 卷草: a stem along each lower edge, curling at each leaf.
                sewn.style = Paint.Style.STROKE
                sewn.strokeWidth = 5f
                for (side in intArrayOf(-1, 1)) {
                    for (i in 0 until 3) {
                        val f = i / 3f
                        val g = (i + 1) / 3f
                        val x0 = s.cx + side * lerp(s.half - 30f, 8f, f)
                        val y0 = lerp(s.wide - 2f, s.tip - 44f, f)
                        val x1 = s.cx + side * lerp(s.half - 30f, 8f, g)
                        val y1 = lerp(s.wide - 2f, s.tip - 44f, g)
                        path.rewind()
                        path.moveTo(x0, y0)
                        path.quadTo((x0 + x1) / 2f + side * 8f, (y0 + y1) / 2f - 30f, x1, y1)
                        c.drawPath(path, sewn)
                        c.drawCircle((x0 + x1) / 2f + side * 2f, (y0 + y1) / 2f - 26f, 9f, sewn)
                    }
                }
                sewn.style = Paint.Style.FILL
            }
            BibWork.Rosette -> {
                // 寶相花: two rings of petals round a heart.
                val cy = lerp(s.wide, s.tip, .14f)
                for (ring in 0..1) {
                    val r = if (ring == 0) 44f else 25f
                    val long = if (ring == 0) 15f else 11f
                    sewn.alpha = if (ring == 0) 235 else 255
                    for (i in 0 until 8) {
                        c.save()
                        c.rotate(i * 45f + ring * 22.5f, s.cx, cy)
                        c.drawOval(s.cx - long * .62f, cy - r - long, s.cx + long * .62f, cy - r + long, sewn)
                        c.restore()
                    }
                }
                sewn.alpha = 255
                sewn.color = bib.cloth
                c.drawCircle(s.cx, cy, 15f, sewn)
                sewn.color = bib.workColor
                c.drawCircle(s.cx, cy, 8f, sewn)
            }
            BibWork.GoldLotus -> {
                val cy = lerp(s.wide, s.tip, .2f)
                for (i in -2..2) {
                    c.save()
                    c.rotate(i * 33f, s.cx, cy + 30f)
                    c.drawOval(s.cx - 15f, cy - 42f, s.cx + 15f, cy + 30f, sewn)
                    c.restore()
                }
            }
        }
    }

    private inline fun turned(c: Canvas, degrees: Float, x: Float, y: Float, draw: () -> Unit) {
        c.save()
        c.rotate(degrees, x, y)
        draw()
        c.restore()
    }

    private fun drawHead(c: Canvas, stage: LotusStage) {
        val j = stage.jiggle.x
        val rise = stage.breath * 3.2f + j * 6f
        val s = stage.headS.x
        c.save()
        c.translate(400f, 556f + stage.headY.x + stage.headRise.x - rise)
        c.rotate(stage.headR.x)
        c.scale(s * (1f + j * .012f), s * (1f - j * .012f))
        c.translate(-400f, -556f)
        drawLayer(c, art.head)
        c.save()
        c.rotate(Math.toDegrees(stage.tuft.x * .24).toFloat(), 412f, 165f)
        drawLayer(c, art.hair)
        c.restore()
        drawFace(c, stage)
        c.restore()
    }

    private fun drawBib(c: Canvas, stage: LotusStage) {
        val l = art.cloth
        val turn = stage.bibTurn
        val b = worn(l, art.trim, SEATED_BIB, if (turn >= .5f) stage.bib else stage.bibFrom)
        val w = b.width.toFloat()
        val h = b.height.toFloat()
        val sx = stage.bibX.x
        val sy = stage.bibLift.x
        val rip = stage.ripple
        val wv = stage.wave.x
        val now = stage.now
        // Turned over like a cloth, seen edge on halfway; hanging from its top hem it leans as it goes.
        val across = abs(cos(turn * PI.toFloat()))
        val lean = if (turn < 1f) sin(turn * PI.toFloat()) * 22f else 0f
        var i = 0
        for (row in 0..meshRows) {
            val v = row.toFloat() / meshRows
            val f = v
            val g = f.pow(1.7f)
            val dx = (sx * g + sin(f * 11f - now * 9f) * rip * 5.5f * f + wv * 3.5f * sin(f * 5f) * g + lean * f) / RIG_PER_LAYER
            val dy = (sy * g + sin(f * 7f - now * 7f) * rip * 1.5f * f) / RIG_PER_LAYER
            for (column in 0..meshColumns) {
                mesh[i++] = w / 2f + (column.toFloat() / meshColumns - .5f) * w * across + dx
                mesh[i++] = v * h + dy
            }
        }
        c.save()
        c.scale(RIG_PER_LAYER, RIG_PER_LAYER)
        c.translate(l.x, l.y)
        bibBounds.set(-70f, -10f, w + 70f, h + 50f)
        c.saveLayer(bibBounds, null)
        c.drawBitmapMesh(b, meshColumns, meshRows, mesh, 0, null, 0, plain)
        // Satin: a highlight that slides as it moves and as the phone tilts.
        val hx = w / 2f + (sx * .9f + stage.tilt * 60f + stage.lookX.x * 12f) / RIG_PER_LAYER
        val hy = 120f + (sy * 1.2f + stage.breath * 4f) / RIG_PER_LAYER
        satinAt.setTranslate(hx, hy)
        satin.setLocalMatrix(satinAt)
        c.drawRect(bibBounds, satinPaint)
        c.restore()
        c.restore()
    }

    private fun drawFace(c: Canvas, stage: LotusStage) {
        val lx = stage.lookX.x
        val ly = stage.lookY.x
        val eye = clamp01(stage.eye.x)
        val smile = clamp01(stage.smile.x)
        val brow = stage.brow.x
        val m = clamp01(stage.mouth.x)
        val yawn = clamp01(stage.yawn.x)
        val oh = clamp01(stage.oh.x)

        // The blush grows and fades in the skin.
        fill.shader = blushShade
        fill.alpha = (.3f * clamp01(stage.blush.x) * 255).toInt()
        for (a in BLUSH_X) {
            c.save()
            c.translate(a, 448f)
            c.drawCircle(0f, 0f, 74f, fill)
            c.restore()
        }
        fill.shader = null
        fill.alpha = 255

        c.save()
        c.translate(lx * 5f, ly * 3.5f)
        val ex = lx * 7f
        val ey = ly * 6f
        for (cx in EYE_X) {
            val cy = 385f
            if (smile > .5f) {
                line.color = EYE_LINE
                line.alpha = (((smile - .5f) * 2f) * 255).toInt()
                line.strokeWidth = 8f
                path.rewind()
                path.moveTo(cx - 25f, cy + 7f)
                path.quadTo(cx, cy - 22f, cx + 25f, cy + 7f)
                c.drawPath(path, line)
                line.alpha = 255
            }
            val open = (1f - eye) * (1f - min(1f, smile * 2f))
            if (open > .1f) {
                c.save()
                c.translate(cx + ex * .55f, cy + ey * .45f)
                c.scale(1f, open)
                fill.shader = eyeShade
                c.drawOval(-27.5f, -28.5f, 27.5f, 28.5f, fill)
                fill.shader = null
                fill.color = 0xEDFFFFFF.toInt()
                c.save()
                c.rotate(-17f, -9f + lx * 1.5f, -12f + ly)
                c.drawOval(-17.5f + lx * 1.5f, -19f + ly, -.5f + lx * 1.5f, -5f + ly, fill)
                c.restore()
                fill.color = 0x5CFFFFFF
                c.drawOval(3f, 8.4f, 13f, 15.6f, fill)
                c.restore()
                fill.color = Color.WHITE
            } else if (smile <= .5f) {
                line.color = EYE_LINE
                line.strokeWidth = 7.5f
                path.rewind()
                path.moveTo(cx - 24f, cy - 2f)
                path.quadTo(cx, cy + 16f, cx + 24f, cy - 2f)
                c.drawPath(path, line)
            }
        }

        // Brows: up with attention, the inner ends up when sorry. Soft and tapered, as in the master.
        val by = if (brow > 0f) -brow * 9f else 0f
        val inner = if (brow < 0f) -brow * 13f else 0f
        val outer = if (brow < 0f) -brow * 6f else 0f
        fill.color = BROW
        for ((a, e) in BROW_X) {
            val mid = (a + e) / 2f
            val y0 = 303f + by + outer
            val y1 = 285f + by - inner
            path.rewind()
            path.moveTo(a, y0)
            path.quadTo(mid, 257f + by, e, y1)
            path.quadTo(mid, 281f + by, a, y0)
            c.drawPath(path, fill)
        }

        // The mouth: a small smile, flatter when m is up, fuller on a happy moment, round for a yawn or an "oh".
        val round = maxOf(yawn, oh * .55f)
        if (round < .9f) {
            val w = lerp(35f, 21f, m) + smile * 9f
            val d = lerp(28f, 7f, m) + smile * 15f
            line.color = LIP
            line.alpha = ((1f - round) * 255).toInt()
            line.strokeWidth = 6f
            path.rewind()
            path.moveTo(400f - w, 447f + m * 6f)
            path.quadTo(400f, 447f + d + m * 6f, 400f + w, 447f + m * 6f)
            c.drawPath(path, line)
            line.alpha = 255
        }
        if (round > .03f) {
            val rw = 25f * round
            val rh = 31f * round
            fill.color = MOUTH
            c.drawOval(400f - rw, 458f - rh, 400f + rw, 458f + rh, fill)
        }
        fill.color = Color.WHITE
        c.restore()
    }

    private companion object {
        val LIT = 0x57FFFFFF
        val TURNED = 0x1C8A4E44
        val SHADOW = 0x0A9A5A4C
        val SHADOW_REACH = floatArrayOf(3.2f, 2f, 1.1f, .5f)
        const val STAMENS = 46
        val GOLD_LINE = Color.parseColor("#E4AB3F")
        val GOLD_DOT = Color.parseColor("#EFBB45")
        val BLUSH_X = floatArrayOf(232f, 568f)
        val EYE_X = floatArrayOf(300f, 497f)
        val EYE_LINE = Color.parseColor("#2A1A15")
        val BROW = Color.parseColor("#6A4433")
        val BROW_X = listOf(252f to 306f, 546f to 491f)
        val LIP = Color.parseColor("#A7561E")
        val MOUTH = Color.parseColor("#8C4432")

        /** The square of the master's space the head-only face shows. */
        const val HEAD_VIEW = 640f
        const val BUD_ZOOM = 1.42f

        /** Where the standing legs turn, in the master's space. */
        const val HIP_L = 281f
        const val HIP_R = 513f
        const val HIP_Y = 731f
    }
}
