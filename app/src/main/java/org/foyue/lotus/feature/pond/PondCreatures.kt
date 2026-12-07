package org.foyue.lotus.feature.pond

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.lerp
import kotlin.math.sin
import org.foyue.lotus.feature.nianfo.Tones

/*
 * The pond's creatures as they are this frame, seen from above through clear water: a fish is a body round a spine that curves with its turning and beats toward the tail, a turtle a shell that rows, a snail
 * a shell that creeps. Everything is filled into paths kept from frame to frame, so that drawing makes nothing new.
 */

/**
 * How one kind of fish is built: its width, where the head ends, how the body narrows, how it beats, its tail and
 * fins, and [dorsal], the blade along its back as it is seen from above (0 where only the back's ridge shows).
 */
internal class Profile(
    val half: Float,
    val head: Float,
    val taper: Float,
    val amp: Float,
    val waves: Float,
    val reach: Float,
    val spread: Float,
    val swing: Float,
    val fin: Float,
    val dorsal: Float = 0f,
)

/**
 * The body a creature of [look] is drawn on. A few kinds are told apart by their own outline, not only by colour,
 * because their shape is what names them and what their card says of them: 鯽魚 and 鯿魚 are deep-bellied ("身子扁而高"),
 * 真鯛 and 黑鯛 deeper still with a steep forehead and a spiny back, 石斑魚 blunt-headed and thick to the tail.
 */
internal fun profileOf(look: FishLook): Profile = when (look) {
    FishLook.Crucian, FishLook.Bream -> DEEP
    FishLook.RedBream, FishLook.BlackBream -> BREAM
    FishLook.Grouper -> GROUPER
    else -> profileOf(look.kind)
}

internal fun profileOf(kind: Kind): Profile = when (kind) {
    Kind.Goldfish -> GOLDFISH
    Kind.Stream -> STREAM
    Kind.Loach -> LOACH
    Kind.Sea -> SEA
    else -> KOI
}

private val KOI = Profile(half = 0.15f, head = 0.24f, taper = 0.86f, amp = 0.085f, waves = 5.2f, reach = 0.36f, spread = 0.21f, swing = 0.5f, fin = 0.24f)
// Round as a pebble, with a tail like a veil, flowing behind its slow beat.
private val GOLDFISH = Profile(half = 0.25f, head = 0.3f, taper = 0.66f, amp = 0.05f, waves = 4.4f, reach = 0.66f, spread = 0.4f, swing = 0.75f, fin = 0.34f)
// A slim fish of running water: 溪石斑 and 馬口魚, quick and nearly straight-sided.
private val STREAM = Profile(half = 0.12f, head = 0.2f, taper = 0.88f, amp = 0.08f, waves = 5.6f, reach = 0.3f, spread = 0.17f, swing = 0.5f, fin = 0.2f)
// Deep-bellied and flat, as a 鯽魚 or a 鯿魚 is: broad at the shoulders, a short dorsal blade down its back.
private val DEEP = Profile(half = 0.225f, head = 0.26f, taper = 0.84f, amp = 0.065f, waves = 5f, reach = 0.3f, spread = 0.26f, swing = 0.45f, fin = 0.24f, dorsal = 0.034f)
// A sea bream: deeper again, the head short so the body rises steeply behind it, and a long spiny back.
private val BREAM = Profile(half = 0.245f, head = 0.2f, taper = 0.86f, amp = 0.055f, waves = 4.8f, reach = 0.3f, spread = 0.29f, swing = 0.42f, fin = 0.26f, dorsal = 0.042f)
// A grouper: a great blunt head, thick almost to the tail, its dorsal running most of its length.
private val GROUPER = Profile(half = 0.2f, head = 0.36f, taper = 0.52f, amp = 0.06f, waves = 4.4f, reach = 0.26f, spread = 0.23f, swing = 0.38f, fin = 0.3f, dorsal = 0.03f)
// What is left of the sea's own, where a kind has no outline of its own.
private val SEA = Profile(half = 0.21f, head = 0.26f, taper = 0.8f, amp = 0.07f, waves = 5f, reach = 0.3f, spread = 0.24f, swing = 0.45f, fin = 0.26f)
// Long and nearly even, all of it waving, with only a small round fin at the end.
private val LOACH = Profile(half = 0.065f, head = 0.1f, taper = 0.45f, amp = 0.12f, waves = 10f, reach = 0.11f, spread = 0.07f, swing = 0.4f, fin = 0.09f)

/**
 * A creature's colours, dimmed with everything else on a dark page. Its colours are worked out once for a light and
 * kept ([of]), as a page may show a dozen creatures and each would otherwise reckon them all again.
 */
internal class FishTones(private val t: Tones) {
    /**
     * Which way the light comes from, in radians, as the page lies in it this hour (`hourLight`): a creature's shaded
     * side and the glint on its back follow it, so that a fish is not lit from the left while the page is lit from
     * the right. The page sets it before it draws; by itself it is the dawn's, from the upper left.
     */
    var lightFrom: Float = LIGHT_FROM

    /**
     * The edge of a creature: not the brush's brown round it but its own darker edge, faint, as a fish seen through
     * water has no line round it (the user, 11-28: 「美術更真實」). Its alpha is in the colour, so every edge drawn
     * with it goes faint at once.
     */
    val line = if (t.dark) Color(0x44100C0A) else Color(0x3A3E3026)
    val inkLine = if (t.dark) Color(0x668C7D6E) else Color(0x662A221D)

    /** The darker tone a body's back and scales take, mixed from its own colour toward this. */
    val umber = if (t.dark) Color(0xFF0E0B09) else Color(0xFF2A1F18)
    val eye = if (t.dark) Color(0xFF1B1613) else Color(0xFF2A221D)
    val shadow = t.leafShadow
    val red = t.clay(0xFFD86A4A)
    val ink = t.clay(0xFF4A423C)
    val white = t.clay(0xFFFAF4EA)
    val shine = t.shine
    val shell = t.clay(0xFF8F8858)
    val shellDark = t.clay(0xFF6C6640)
    val shellRim = t.clay(0xFFB7AE7A)
    val skin = t.clay(0xFFB6B486)
    val snailShell = t.clay(0xFFB08458)
    val snailDark = t.clay(0xFF7E5B3B)
    val snailBody = t.clay(0xFFC2BBAE)
    val stripe = t.clay(0xFF6F8796)
    val seaShell = t.clay(0xFF7C6A45)
    val seaShellDark = t.clay(0xFF5A4B30)
    val seaShellRim = t.clay(0xFFA99567)
    val seaSkin = t.clay(0xFF9FA48A)
    val blueDot = t.clay(0xFF6FA3C8)

    /** The water a creature is seen through as it goes deeper. */
    val veil = t.water(0xFFA4C2C4)

    /** The green an old turtle's shell takes on. */
    val moss = t.clay(0xFF6F8A4C)

    /** A pond frog's greens, and the pale of its throat. */
    val frog = t.clay(0xFF8DAA62)
    val frogDark = t.clay(0xFF5E7A40)
    val frogPale = t.clay(0xFFCDD8A2)

    /** Each look's colour as its months in the water deepen it: a red richer, a white an ivory, an ink darker. */
    private val deepBodies: List<Color> = FishLook.entries.map { deepen(body(it)) }
    val deepRed = deepen(red)
    fun deepBody(look: FishLook): Color = deepBodies[look.ordinal]

    private fun deepen(c: Color): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(c.toArgb(), hsv)
        return when {
            hsv[2] < 0.45f -> Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], hsv[2] * 0.78f)))
            hsv[1] < 0.12f -> androidx.compose.ui.graphics.lerp(c, t.clay(0xFFF2E2C2), 0.55f)
            else -> Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], min(1f, hsv[1] * 1.3f + 0.06f), hsv[2] * 0.9f)))
        }
    }

    fun body(look: FishLook): Color = when (look) {
        FishLook.Vermilion, FishLook.Ryukin -> red
        FishLook.Kohaku, FishLook.White, FishLook.Tricolour, FishLook.Tancho -> white
        FishLook.Ink, FishLook.Showa, FishLook.Moor -> ink
        FishLook.Gold -> t.clay(0xFFE2B24C)
        FishLook.Azure -> t.clay(0xFF7397B0)
        FishLook.Ranchu -> t.clay(0xFFE58A45)
        FishLook.Calico -> t.clay(0xFFDDE4E8)
        FishLook.Platinum -> t.clay(0xFFF1E9D2)
        FishLook.Asagi -> t.clay(0xFF7F95A6)
        FishLook.Crucian -> t.clay(0xFFA99A6A)
        FishLook.Bream -> t.clay(0xFFC5CBCD)
        FishLook.Barbel -> t.clay(0xFFBBAA78)
        FishLook.Minnow -> t.clay(0xFFD6DBDA)
        FishLook.Loach -> t.clay(0xFF9C8A62)
        FishLook.Turtle, FishLook.Snail -> skin
        FishLook.SeaTurtle -> seaSkin
        FishLook.Grouper -> t.clay(0xFF9A7B58)
        FishLook.BlackBream -> t.clay(0xFF8E959B)
        FishLook.RedBream -> t.clay(0xFFE7A79A)
    }

    companion object {
        private val kept = java.util.concurrent.ConcurrentHashMap<Boolean, FishTones>()

        /** The colours for [t]'s light, reckoned once and kept. */
        fun of(t: Tones): FishTones = kept.getOrPut(t.dark) { FishTones(t) }
    }

    fun fin(look: FishLook): Color = when (look) {
        FishLook.Vermilion, FishLook.Ryukin -> t.clay(0xFFE99C7F)
        FishLook.Kohaku, FishLook.White, FishLook.Tricolour, FishLook.Tancho, FishLook.Platinum -> t.clay(0xFFF3E7D6)
        FishLook.Ink, FishLook.Showa, FishLook.Moor -> t.clay(0xFF6E655D)
        FishLook.Gold -> t.clay(0xFFEFD08A)
        FishLook.Azure, FishLook.Calico -> t.clay(0xFFA9C2D2)
        FishLook.Ranchu -> t.clay(0xFFF0B07C)
        FishLook.Asagi -> t.clay(0xFFE3A486)
        FishLook.Crucian -> t.clay(0xFF8E8259)
        FishLook.Bream -> t.clay(0xFFA9B1B4)
        FishLook.Barbel -> t.clay(0xFFD3C08C)
        FishLook.Minnow -> t.clay(0xFFE8A06E)
        FishLook.Loach -> t.clay(0xFFB3A27A)
        FishLook.Turtle, FishLook.Snail -> skin
        FishLook.SeaTurtle -> seaSkin
        FishLook.Grouper -> t.clay(0xFF7E6247)
        FishLook.BlackBream -> t.clay(0xFF6E757B)
        FishLook.RedBream -> t.clay(0xFFEDB9AE)
    }
}

/**
 * One fish as it is this frame: its outline round a spine that curves with its turning and beats at the tail.
 * Kept and filled in again each frame, so that drawing a pond of fish makes nothing new.
 */
internal class FishShape {
    val body = Path()
    val tail = Path()
    val fins = Path()
    val back = Path()

    /** The spine from nose to tail, for the darker back a fish has seen from above. */
    val spine = Path()

    /** Whether its scales show, and where it is and how long, for laying the net of them over it (`ScaleNet`). */
    var scaled = false
        private set
    var x = 0f
        private set
    var y = 0f
        private set
    var length = 0f
        private set

    /** The rays of the two shoulder fins. */
    val finRays = Path()

    /** The blade of the dorsal fin along the back, seen edge-on from above; empty where the kind has none. */
    val dorsal = Path()

    /** The rays of the tail fin, from its root toward its edge. */
    val rays = Path()
    private val sx = FloatArray(JOINTS + 1)
    private val sy = FloatArray(JOINTS + 1)
    private val nx = FloatArray(JOINTS + 1)
    private val ny = FloatArray(JOINTS + 1)
    private val lx = FloatArray(JOINTS + 1)
    private val ly = FloatArray(JOINTS + 1)
    private val rx = FloatArray(JOINTS + 1)
    private val ry = FloatArray(JOINTS + 1)
    var eyeAX = 0f
    var eyeAY = 0f
    var eyeBX = 0f
    var eyeBY = 0f
    var eyeR = 0f
    var half = 0f

    /** Which way it faces this frame, for the light catching its back. */
    var heading = 0f
        private set
    private var profile = KOI

    /** Where along the spine, 0 at the nose to 1 at the tail's root, and how far to one side: for a patch of colour. */
    fun at(s: Float, side: Float): Offset {
        val i = (s * JOINTS).toInt().coerceIn(0, JOINTS)
        val w = width(i / JOINTS.toFloat())
        return Offset(sx[i] + nx[i] * w * side, sy[i] + ny[i] * w * side)
    }

    /** The way across the body at [s] along it, toward the fish's right. */
    fun across(s: Float): Offset {
        val i = (s * JOINTS).toInt().coerceIn(0, JOINTS)
        return Offset(nx[i], ny[i])
    }

    /** How full it is, 0 to 1: a full fish's belly is a little rounder for a while. */
    private var belly = 0f

    private fun width(u: Float) = halfWidth(u, half, profile) * (1f + BELLY * belly * bellyAt(u))

    private var strokeFor = -1f
    private var stroke = Stroke(1f)
    private var spineWide = Stroke(1f)
    private var spineNarrow = Stroke(1f)

    private fun strokesFor() {
        if (kotlin.math.abs(half - strokeFor) > 0.3f) {
            strokeFor = half
            stroke = Stroke(width = half * 0.84f, join = StrokeJoin.Round)
            spineWide = Stroke(width = half * 1.15f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            spineNarrow = Stroke(width = half * 0.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        }
    }

    /** A stroke as wide as the body is, for its light and shade: made again only when the fish drawn here changes size. */
    fun roundStroke(): Stroke {
        strokesFor()
        return stroke
    }

    /** Two strokes along the spine, the broad and the narrow, that darken its back toward its middle as a fish's is. */
    fun spineStrokes(): Pair<Stroke, Stroke> {
        strokesFor()
        return spineWide to spineNarrow
    }

    /**
     * The fish as it is this frame. [fan] is how slowly it is going beside its cruising, 0 to 1: holding still, its
     * shoulder fins scull quicker to keep it there. [sweep] is how hard its tail is working, 0 to 1 ([Fish.sweep]):
     * beating, the whole body travels its wave and the tail fin spreads; gliding, the body lies all but straight.
     */
    fun set(
        x: Float, y: Float, heading: Float, length: Float, phase: Float, bend: Float,
        look: FishLook = FishLook.Vermilion, fan: Float = 0f, belly: Float = 0f, sweep: Float = 1f,
    ) {
        val kind = look.kind
        val p = profileOf(look)
        profile = p
        this.belly = belly
        this.heading = heading
        this.x = x
        this.y = y
        this.length = length
        scaled = scaled(look)
        val c = cos(heading)
        val s = sin(heading)
        half = length * p.half
        for (i in 0..JOINTS) {
            val u = i / JOINTS.toFloat()
            val along = length * (0.5f - u)
            val side = length * (p.amp * sweep * u.pow(1.6f) * sin(phase - p.waves * u) + bend * 0.3f * u * u)
            sx[i] = x + along * c - side * s
            sy[i] = y + along * s + side * c
        }
        for (i in 0..JOINTS) {
            val a = max(0, i - 1)
            val b = minOf(JOINTS, i + 1)
            // From the tail toward the nose; its normal is the fish's own right.
            val dx = sx[a] - sx[b]
            val dy = sy[a] - sy[b]
            val d = hypot(dx, dy).let { if (it == 0f) 1f else it }
            nx[i] = -dy / d
            ny[i] = dx / d
            val w = width(i / JOINTS.toFloat())
            lx[i] = sx[i] - nx[i] * w
            ly[i] = sy[i] - ny[i] * w
            rx[i] = sx[i] + nx[i] * w
            ry[i] = sy[i] + ny[i] * w
        }

        body.rewind()
        body.moveTo(sx[0], sy[0])
        for (i in 1 until JOINTS) body.quadraticTo(lx[i], ly[i], (lx[i] + lx[i + 1]) / 2f, (ly[i] + ly[i + 1]) / 2f)
        body.lineTo(lx[JOINTS], ly[JOINTS])
        body.lineTo(rx[JOINTS], ry[JOINTS])
        for (i in JOINTS - 1 downTo 1) body.quadraticTo(rx[i], ry[i], (rx[i] + rx[i - 1]) / 2f, (ry[i] + ry[i - 1]) / 2f)
        body.close()

        back.rewind()
        val from = JOINTS / 4
        back.moveTo(sx[from], sy[from])
        for (i in from + 1..JOINTS * 3 / 4) back.lineTo(sx[i], sy[i])

        spine.rewind()
        spine.moveTo(sx[1], sy[1])
        for (i in 2 until JOINTS) spine.lineTo(sx[i], sy[i])

        // The dorsal fin as it is seen from straight above: a narrow blade along the spine, widest in its middle.
        dorsal.rewind()
        if (p.dorsal > 0f) {
            val lo = DORSAL_FROM
            val hi = DORSAL_TO
            fun blade(i: Int): Float {
                val u = (i - lo) / (hi - lo).toFloat()
                return length * p.dorsal * sin(PI.toFloat() * u).pow(0.6f)
            }
            dorsal.moveTo(sx[lo], sy[lo])
            for (i in lo + 1..hi) dorsal.lineTo(sx[i] + nx[i] * blade(i), sy[i] + ny[i] * blade(i))
            for (i in hi downTo lo) dorsal.lineTo(sx[i] - nx[i] * blade(i), sy[i] - ny[i] * blade(i))
            dorsal.close()
        }

        // The tail fin, swinging a little behind the body's own beat.
        val tx = sx[JOINTS]
        val ty = sy[JOINTS]
        val backward = kotlin.math.atan2(sy[JOINTS] - sy[JOINTS - 1], sx[JOINTS] - sx[JOINTS - 1])
        val swing = backward + p.swing * sweep * sin(phase - 6.1f) + bend * 0.45f
        val fx = cos(swing)
        val fy = sin(swing)
        val reach = length * p.reach
        // The tail fin spreads as it thrusts and folds as it glides, as a fish's does.
        val spread = length * p.spread * (0.84f + 0.16f * sweep)
        // Across the fin, toward the fish's right.
        val px = fy
        val py = -fx
        tail.rewind()
        tail.moveTo(lx[JOINTS], ly[JOINTS])
        tail.quadraticTo(tx + fx * reach * 0.5f - px * spread * 0.9f, ty + fy * reach * 0.5f - py * spread * 0.9f, tx + fx * reach - px * spread, ty + fy * reach - py * spread)
        tail.quadraticTo(tx + fx * reach * 0.8f - px * spread * 0.3f, ty + fy * reach * 0.8f - py * spread * 0.3f, tx + fx * reach * 0.6f, ty + fy * reach * 0.6f)
        tail.quadraticTo(tx + fx * reach * 0.8f + px * spread * 0.3f, ty + fy * reach * 0.8f + py * spread * 0.3f, tx + fx * reach + px * spread, ty + fy * reach + py * spread)
        tail.quadraticTo(tx + fx * reach * 0.5f + px * spread * 0.9f, ty + fy * reach * 0.5f + py * spread * 0.9f, rx[JOINTS], ry[JOINTS])
        tail.close()
        // Its rays, fanning from the root and stopping short of the edge.
        rays.rewind()
        for (k in 0 until RAYS) {
            val v = k / (RAYS - 1f) * 2f - 1f
            val out = 0.88f - 0.22f * (1f - kotlin.math.abs(v))
            rays.moveTo(tx + fx * reach * 0.06f, ty + fy * reach * 0.06f)
            rays.lineTo(tx + fx * reach * out - px * spread * v * 0.86f, ty + fy * reach * out - py * spread * v * 0.86f)
        }

        // The two fins at its shoulders, rowing gently; sculling quicker, each a little apart, as it holds still; the
        // one on the outside of a turn spread, the inside one laid back.
        fins.rewind()
        finRays.rewind()
        val j = JOINTS * 3 / 10
        for (side in SIDES) {
            val row = (0.22f + 0.28f * fan) * sin(phase * (0.5f + 1.6f * fan) + side * fan * 1.3f)
            val flare = bend * 0.5f * side
            val bx = sx[j] + nx[j] * half * 0.8f * side
            val by = sy[j] + ny[j] * half * 0.8f * side
            val out = heading + PI.toFloat() - side * (0.95f + row + flare).coerceIn(0.35f, 1.7f)
            val ox = cos(out)
            val oy = sin(out)
            val len = length * p.fin
            val wide = length * p.fin * 0.3f
            fins.moveTo(bx, by)
            fins.quadraticTo(bx + ox * len * 0.5f - oy * wide, by + oy * len * 0.5f + ox * wide, bx + ox * len, by + oy * len)
            fins.quadraticTo(bx + ox * len * 0.5f + oy * wide, by + oy * len * 0.5f - ox * wide, bx, by)
            fins.close()
            for (k in -1..1) {
                finRays.moveTo(bx, by)
                finRays.lineTo(bx + ox * len * 0.82f - oy * wide * 0.45f * k, by + oy * len * 0.82f + ox * wide * 0.45f * k)
            }
        }

        val e = 1
        val ew = width(e / JOINTS.toFloat()) * 0.72f
        eyeAX = sx[e] + nx[e] * ew
        eyeAY = sy[e] + ny[e] * ew
        eyeBX = sx[e] - nx[e] * ew
        eyeBY = sy[e] - ny[e] * ew
        eyeR = length * (if (kind == Kind.Goldfish) 0.032f else 0.024f)
    }

    companion object {
        const val JOINTS = 12
        private const val RAYS = 5

        /**
         * Whether a kind's scales show from above: a loach's skin is smooth, a calico's and a moor's are the clear or
         * velvet scales that do not catch the light, and an 淺黃's net is painted as its own markings.
         */
        fun scaled(look: FishLook): Boolean = look.kind != Kind.Loach && look != FishLook.Calico && look != FishLook.Moor && look != FishLook.Asagi

        /** Where along the body the dorsal blade begins and ends: from the shoulders to short of the tail. */
        private const val DORSAL_FROM = 3
        private const val DORSAL_TO = 8
        private val SIDES = floatArrayOf(-1f, 1f)

        /** Half the body's width at [u] along it: a round head, broadest at the shoulders, narrowing to the tail. */
        fun halfWidth(u: Float, half: Float, p: Profile = KOI): Float =
            if (u < p.head) half * sin(PI.toFloat() / 2f * u / p.head).pow(0.62f)
            else half * (1f - p.taper * ((u - p.head) / (1f - p.head)).pow(1.25f))
    }
}

/** How much rounder a full fish's belly is at most, and where along it: from just behind the head to before the tail. */
private const val BELLY = 0.16f

/**
 * The head's two lines: where the edge of the gill covers runs (from behind the eyes out to the shoulders), and how
 * far back the mouth is set from the nose. They are quantized to the body's joints, so they move with its bending.
 */
private const val GILL_FROM = 0.17f
private const val GILL_TO = 0.26f
private const val MOUTH_AT = 0.09f

private fun bellyAt(u: Float): Float = if (u <= 0.15f || u >= 0.7f) 0f else sin(PI.toFloat() * (u - 0.15f) / 0.55f)

private val SIDES = floatArrayOf(-1f, 1f)
private val THIN = Stroke(width = 1.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val BACK = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val BAR = Stroke(width = 1.6f, cap = StrokeCap.Round)
private val RAY = Stroke(width = 0.6f, cap = StrokeCap.Round)

/**
 * A fish's scales as one small tile of their rear edges, repeated over its body (11-28: drawn as some hundred separate
 * curves a fish, they took two thirds of all the pond's drawing). The tile is a mask: each edge an arc bulging toward
 * the tail, row on row, every other row half a scale along; laid along the fish, turned with it and as large as it is,
 * and coloured as it is drawn, so one small picture serves every fish in every colour.
 */
internal object ScaleNet {
    /** The tile, in its own pixels: a scale's spacing along the fish, the rows' spacing across it, a scale's half width. */
    private const val ALONG = 32
    private const val ACROSS = 20
    private const val RADIUS = 10f

    /** How many of the tile's pixels to the fish's length: a scale every twelfth of it, as the joints are. */
    private const val PER_LENGTH = ALONG * 12.5f

    private val shader: android.graphics.BitmapShader by lazy {
        val tile = android.graphics.Bitmap.createBitmap(ALONG, ACROSS * 2, android.graphics.Bitmap.Config.ALPHA_8)
        val c = android.graphics.Canvas(tile)
        val pen = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = RADIUS * 0.42f
            strokeCap = android.graphics.Paint.Cap.ROUND
        }
        val arc = android.graphics.Path()
        // Each scale and its neighbours across the tile's edges, so the tile repeats without a seam.
        for (row in 0..1) for (dx in -1..1) for (dy in -1..1) {
            val cx = ALONG * (0.5f + 0.5f * row + dx)
            val cy = ACROSS * (0.5f + row + 2f * dy)
            arc.rewind()
            arc.moveTo(cx + RADIUS * 0.35f, cy - RADIUS)
            arc.quadTo(cx - RADIUS * 1.15f, cy, cx + RADIUS * 0.35f, cy + RADIUS)
            c.drawPath(arc, pen)
        }
        // Seen small on the screen as most fish are, it is read from smaller copies of itself rather than shimmering.
        tile.setHasMipMap(true)
        android.graphics.BitmapShader(tile, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
    }
    private val paint by lazy { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG).apply { shader = this@ScaleNet.shader } }
    private val matrix = android.graphics.Matrix()

    /** The net over [shape]'s body in [color] at [alpha], moved [dx], [dy] (for the light catching their edges). */
    fun lay(scope: DrawScope, shape: FishShape, color: Color, alpha: Float, dx: Float, dy: Float) {
        val k = shape.length / PER_LENGTH
        matrix.setScale(k, k)
        matrix.postRotate(shape.heading * 180f / PI.toFloat())
        matrix.postTranslate(shape.x + dx, shape.y + dy)
        shader.setLocalMatrix(matrix)
        paint.color = color.copy(alpha = (color.alpha * alpha).coerceIn(0f, 1f)).toArgb()
        scope.drawContext.canvas.nativeCanvas.drawPath(shape.body.asAndroidPath(), paint)
    }
}

/** A number from 0 to 1 that is always the same for the same fish and [k]. */
internal fun chance(seed: Int, k: Int): Float {
    var h = seed * 374761393 + k * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
}

/** The shadow a fish casts on the bed of the pond, [depth] below it. */
internal fun DrawScope.drawFishShadow(shape: FishShape, t: FishTones, depth: Float, alpha: Float) {
    // The shadow's soft edge first, a little further off and fainter, then its core: a shadow through water has no hard edge.
    translate(depth * 0.7f, depth * 1.25f) {
        drawPath(shape.body, t.shadow, alpha * 0.35f, style = shape.roundStroke())
    }
    translate(depth * 0.55f, depth) {
        drawPath(shape.body, t.shadow, alpha * 0.7f)
        drawPath(shape.tail, t.shadow, alpha * 0.45f)
    }
}

/**
 * Patches of [color] along the body, the same for the same fish: each a cluster of three rounds, one large and two
 * lesser along it, so that a patch has a shape of its own, as a koi's do, and no two fish are marked alike.
 */
private fun DrawScope.patches(shape: FishShape, seed: Int, length: Float, color: Color, alpha: Float, from: Int, count: Int, size: Float, spread: Float) {
    for (k in 0 until count) {
        val s = 0.1f + 0.7f * (k + chance(seed, from + k) * 0.7f) / count
        val side = (chance(seed, from + 10 + k) - 0.5f) * spread
        val r = length * size * (0.7f + 0.6f * chance(seed, from + 20 + k))
        drawCircle(color, r, shape.at(s, side), alpha)
        // Only where the patch is large enough to have a shape at all.
        if (size < 0.07f) continue
        for (m in 0..1) {
            val along = (if (m == 0) -1f else 1f) * (0.03f + 0.05f * chance(seed, from + 30 + k * 2 + m))
            val off = (chance(seed, from + 50 + k * 2 + m) - 0.5f) * 0.7f
            drawCircle(color, r * (0.55f + 0.3f * chance(seed, from + 70 + k * 2 + m)), shape.at((s + along).coerceIn(0.05f, 0.95f), side + off), alpha)
        }
    }
}

/**
 * The fish itself, as it is seen through clear water from above (the user, 11-28: 「美術更真實」): fins under the
 * body and clear enough for the bed to show through them, their rays fine; the body in its colour, darker down the
 * back as a fish's is and paler at its sides, a fine net of scales over it where the kind's scales show, its markings
 * kept inside it; lit from where the hour's light is; no line round it but its own darker edge, faint. [ripe] deepens
 * its colours as its months in the water have; [depth] is how far down it is seen, through more of the water's colour.
 */
internal fun DrawScope.drawFish(
    shape: FishShape, look: FishLook, seed: Int, length: Float, t: FishTones, alpha: Float, ripe: Float = 0f, depth: Float = 0f,
    /** Seen deep or among very many: its shape, colour and eyes only, which is all that shows of it there. */
    plain: Boolean = false,
) {
    val fin = t.fin(look)
    val dark = look == FishLook.Ink || look == FishLook.Showa || look == FishLook.Moor
    val line = if (dark) t.inkLine else t.line
    val deep = ripe * RIPE_SHOWS
    val red = if (deep > 0f) lerp(t.red, t.deepRed, deep) else t.red
    val body = if (deep > 0f) lerp(t.body(look), t.deepBody(look), deep) else t.body(look)
    val finEdge = lerp(fin, t.umber, 0.35f)
    val clear = if (look.kind == Kind.Goldfish) 0.5f else 0.58f
    if (plain) {
        drawPath(shape.tail, fin, alpha * clear)
        drawPath(shape.body, if (depth > 0.05f) lerp(body, t.veil, depth * VEIL) else body, alpha)
        // Its markings as a round or two down the middle of its back, within the body, so nothing need be clipped.
        val mark = when (look) {
            FishLook.Kohaku, FishLook.Tricolour, FishLook.Showa, FishLook.Tancho -> red
            FishLook.Ryukin -> t.white
            else -> null
        }
        if (mark != null) {
            val r = shape.half * 0.62f
            val a = alpha * (1f - depth * VEIL)
            if (look == FishLook.Tancho) {
                drawCircle(mark, r * 0.8f, shape.at(0.16f, 0f), a)
            } else {
                drawCircle(mark, r, shape.at(0.24f + 0.12f * chance(seed, 0), 0f), a)
                drawCircle(mark, r * 0.8f, shape.at(0.5f + 0.1f * chance(seed, 1), 0f), a)
            }
            if (look == FishLook.Tricolour || look == FishLook.Showa) drawCircle(t.ink, r * 0.5f, shape.at(0.38f, 0f), a * 0.85f)
        }
        drawPath(shape.body, line, alpha * (1f - 0.5f * depth), style = THIN)
        for (e in 0..1) drawCircle(t.eye, shape.eyeR, Offset(if (e == 0) shape.eyeAX else shape.eyeBX, if (e == 0) shape.eyeAY else shape.eyeBY), alpha)
        return
    }
    drawPath(shape.fins, fin, alpha * 0.5f)
    drawPath(shape.finRays, finEdge, alpha * 0.22f, style = RAY)
    drawPath(shape.tail, fin, alpha * clear)
    // The tail's rays, so that it reads as fin and not as a flat shape, and its edge a shade deeper.
    drawPath(shape.rays, finEdge, alpha * 0.3f, style = RAY)
    drawPath(shape.tail, finEdge, alpha * 0.22f, style = THIN)
    drawPath(shape.body, body, alpha)
    clipPath(shape.body) {
        when (look) {
            FishLook.Kohaku -> patches(shape, seed, length, red, alpha, 0, 2 + (chance(seed, 0) * 2f).toInt(), 0.12f, 0.9f)
            FishLook.Tricolour -> {
                patches(shape, seed, length, red, alpha, 0, 2 + (chance(seed, 0) * 2f).toInt(), 0.12f, 0.9f)
                patches(shape, seed, length, t.ink, alpha * 0.9f, 40, 3, 0.05f, 1.5f)
            }
            // A red crown on a white fish, and nothing else.
            FishLook.Tancho -> drawCircle(red, length * 0.085f, shape.at(0.14f, 0f), alpha)
            FishLook.Showa -> {
                patches(shape, seed, length, red, alpha, 0, 3, 0.1f, 1.1f)
                patches(shape, seed, length, t.white, alpha, 70, 2, 0.08f, 1.3f)
            }
            FishLook.Ryukin -> patches(shape, seed, length, t.white, alpha, 0, 2, 0.13f, 1.2f)
            FishLook.Calico -> {
                patches(shape, seed, length, red, alpha * 0.85f, 0, 4, 0.06f, 1.4f)
                patches(shape, seed, length, t.ink, alpha * 0.85f, 40, 4, 0.04f, 1.5f)
            }
            FishLook.Asagi -> {
                // A net of pale scales over its back, and the red of its sides showing at the edges.
                for (k in 1..6) {
                    for (side in -1..1) {
                        val at = shape.at(0.2f + k * 0.1f, side * 0.45f)
                        drawCircle(t.white, length * 0.028f, at, alpha * 0.35f, style = THIN)
                    }
                }
                for (side in SIDES) for (k in 0..3) drawCircle(red, length * 0.05f, shape.at(0.3f + k * 0.12f, side * 1.05f), alpha * 0.7f)
            }
            FishLook.Barbel -> {
                for (k in 0..4) {
                    val s = 0.24f + k * 0.13f
                    val a = shape.at(s, -1.2f)
                    val b = shape.at(s, 1.2f)
                    drawLine(t.ink, a, b, BAR.width, StrokeCap.Round, alpha = alpha * 0.45f)
                }
            }
            FishLook.Minnow -> {
                val a = shape.at(0.15f, 0f)
                val b = shape.at(0.95f, 0f)
                drawLine(t.stripe, a, b, 2.2f, StrokeCap.Round, alpha = alpha * 0.6f)
            }
            FishLook.Loach -> patches(shape, seed, length, t.ink, alpha * 0.5f, 0, 8, 0.02f, 1.4f)
            // A grouper's brown spots, all over; a black bream's darker bars; a red bream's blue dots along the back.
            FishLook.Grouper -> patches(shape, seed, length, t.ink, alpha * 0.4f, 0, 10, 0.03f, 1.5f)
            FishLook.BlackBream -> for (k in 0..5) {
                val at = 0.2f + k * 0.11f
                drawLine(t.ink, shape.at(at, -1.2f), shape.at(at, 1.2f), BAR.width * 0.8f, StrokeCap.Round, alpha = alpha * 0.22f)
            }
            FishLook.RedBream -> for (k in 1..9) drawCircle(t.blueDot, length * 0.014f, shape.at(0.12f + k * 0.075f, (k % 3 - 1) * 0.5f), alpha * 0.85f)
            else -> Unit
        }
        // Darker down the back and paler toward the sides, as a fish is seen from above.
        val (wide, narrow) = shape.spineStrokes()
        val backTone = lerp(body, t.umber, if (dark) 0.25f else 0.5f)
        drawPath(shape.spine, backTone, alpha * (if (dark) 0.18f else 0.13f), style = wide)
        drawPath(shape.spine, backTone, alpha * (if (dark) 0.16f else 0.12f), style = narrow)
        // Its scales: each rear edge a shade darker than the body, and the light catching some of them.
        if (shape.scaled) {
            ScaleNet.lay(this, shape, lerp(body, t.umber, 0.55f), alpha * (if (dark) 0.3f else 0.2f), 0f, 0f)
            ScaleNet.lay(this, shape, t.shine, alpha * (if (dark) 0.12f else 0.22f), -cos(t.lightFrom) * 0.7f, -sin(t.lightFrom) * 0.7f)
        }
        if (look == FishLook.Platinum || look == FishLook.Gold) {
            drawPath(shape.back, t.shine, alpha * 0.45f, style = BACK)
        }
        // The dorsal blade, a shade over the body, where the kind is known by it (a bream's spiny back, a grouper's
        // long one): drawn before the light, so that the light lies over it too.
        if (!shape.dorsal.isEmpty) {
            drawPath(shape.dorsal, fin, alpha * 0.75f)
            drawPath(shape.dorsal, finEdge, alpha * 0.3f, style = THIN)
        }
        // The head: the edge of the gill covers, a faint line from the back of the head out and back to each side, and
        // the mouth, a short line across the snout. Both a breath of the line's colour: enough to read as a head.
        if (look.kind != Kind.Loach) {
            for (side in SIDES) {
                drawLine(line, shape.at(GILL_FROM, side * 0.26f), shape.at(GILL_TO, side * 0.95f), 0.9f, StrokeCap.Round, alpha = alpha * 0.18f)
            }
            val nose = shape.at(0f, 0f)
            val behind = shape.at(MOUTH_AT, 0f)
            val lips = Offset(nose.x + (behind.x - nose.x) * 0.3f, nose.y + (behind.y - nose.y) * 0.3f)
            val across = shape.across(MOUTH_AT) * (length * 0.028f)
            drawLine(line, lips - across, lips + across, 1f, StrokeCap.Round, alpha = alpha * 0.3f)
        }
        // A body, not a cut-out: the light from where the page's light is this hour, so the side away from it is a
        // little shaded and the side toward it a little lit, whichever way the fish is turned (as the beans are).
        val d = shape.half * 0.42f
        val round = shape.roundStroke()
        val awayX = cos(t.lightFrom) * d
        val awayY = sin(t.lightFrom) * d
        translate(awayX, awayY) { drawPath(shape.body, t.shadow, alpha * 0.2f, style = round) }
        translate(-awayX, -awayY) { drawPath(shape.body, t.shine, alpha * if (dark) 0.2f else 0.32f, style = round) }
        // Turning through the light, its back catches it for a moment, as scales do; less the deeper it is.
        val facing = abs(cos(shape.heading - t.lightFrom))
        if (facing > GLINT_FROM) drawPath(shape.back, t.shine, alpha * (facing - GLINT_FROM) / (1f - GLINT_FROM) * 0.55f * (1f - depth), style = GLINT)
        // Seen through the water, the deeper the paler and the more of its colour.
        if (depth > 0.05f) drawRect(t.veil, alpha = alpha * depth * VEIL)
    }
    if (depth > 0.05f) {
        drawPath(shape.tail, t.veil, alpha * depth * VEIL * 0.7f)
        drawPath(shape.fins, t.veil, alpha * depth * VEIL * 0.6f)
    }
    // Its own edge, faint, fainter the deeper it is.
    drawPath(shape.body, line, alpha * (1f - 0.5f * depth), style = THIN)
    val gx = -cos(t.lightFrom) * shape.eyeR * 0.4f
    val gy = -sin(t.lightFrom) * shape.eyeR * 0.4f
    if (look == FishLook.Moor) {
        // 龍睛: eyes set out from the head, each a little dome.
        for (e in 0..1) {
            val ex = if (e == 0) shape.eyeAX else shape.eyeBX
            val ey = if (e == 0) shape.eyeAY else shape.eyeBY
            val cx = ex + (ex - (shape.eyeAX + shape.eyeBX) / 2f) * 0.55f
            val cy = ey + (ey - (shape.eyeAY + shape.eyeBY) / 2f) * 0.55f
            drawCircle(t.ink, shape.eyeR * 2.1f, Offset(cx, cy), alpha)
            drawCircle(t.shine, shape.eyeR * 0.6f, Offset(cx - shape.eyeR * 0.5f, cy - shape.eyeR * 0.5f), alpha * 0.8f)
        }
    } else {
        // Each eye with the light in it.
        for (e in 0..1) {
            val ex = if (e == 0) shape.eyeAX else shape.eyeBX
            val ey = if (e == 0) shape.eyeAY else shape.eyeBY
            drawCircle(t.eye, shape.eyeR, Offset(ex, ey), alpha)
            drawCircle(t.shine, shape.eyeR * 0.34f, Offset(ex + gx, ey + gy), alpha * 0.75f * (1f - depth))
        }
    }
}

/** A turtle from above: its shell, its head and four legs rowing in turn, a little tail. [phase] is the stroke. */
internal fun DrawScope.drawTurtle(
    x: Float, y: Float, heading: Float, length: Float, phase: Float, swimming: Boolean, t: FishTones, alpha: Float, shadow: Float,
    sea: Boolean = false,
    /** How far its shell has greened with its months in the water, and the creature's own seed for where. */
    moss: Float = 0f,
    seed: Int = 0,
    depth: Float = 0f,
) {
    // A sea turtle: a browner, longer shell, and front legs grown into long flippers.
    val skin = if (sea) t.seaSkin else t.skin
    val shell = if (sea) t.seaShell else t.shell
    val shellDark = if (sea) t.seaShellDark else t.shellDark
    val shellRim = if (sea) t.seaShellRim else t.shellRim
    translate(x, y) {
        rotate(heading * 180f / PI.toFloat(), Offset.Zero) {
            val rx = length * 0.4f
            val ry = length * 0.33f
            if (shadow > 0f) drawOval(t.shadow, Offset(-rx + 4f, -ry + 6f), androidx.compose.ui.geometry.Size(rx * 2f, ry * 2f), alpha * shadow)
            // Legs: the front pair and the hind pair, opposite corners rowing together.
            val stroke = if (swimming) sin(phase) else 0.15f
            for ((k, corner) in CORNERS.withIndex()) {
                val front = corner.first > 0f
                val sway = (if ((k % 3) == 0) stroke else -stroke) * 0.45f
                val a = (if (front) 0.95f else 2.3f) * corner.second + sway * corner.second
                val bx = cos(a) * rx * 0.72f
                val by = sin(a) * ry * 0.82f
                val len = length * (if (front) (if (sea) 0.36f else 0.22f) else 0.17f)
                val ox = cos(a + corner.second * (if (front) -0.25f else 0.3f))
                val oy = sin(a + corner.second * (if (front) -0.25f else 0.3f))
                val leg = LEG.apply {
                    rewind()
                    moveTo(bx - oy * len * 0.25f, by + ox * len * 0.25f)
                    quadraticTo(bx + ox * len * 0.6f, by + oy * len * 0.6f, bx + ox * len, by + oy * len)
                    quadraticTo(bx + ox * len * 0.6f + oy * len * 0.3f, by + oy * len * 0.6f - ox * len * 0.3f, bx + oy * len * 0.25f, by - ox * len * 0.25f)
                    close()
                }
                drawPath(leg, skin, alpha)
                drawPath(leg, t.line, alpha * 0.6f, style = THIN)
            }
            // The tail and the head.
            val tail = TAIL.apply {
                rewind()
                moveTo(-rx * 0.9f, -length * 0.04f)
                lineTo(-rx - length * 0.12f, 0f)
                lineTo(-rx * 0.9f, length * 0.04f)
                close()
            }
            drawPath(tail, skin, alpha)
            val reach = rx + length * (if (swimming) 0.16f else 0.1f)
            // The neck, from under the shell to the head, so that the head is never apart from the body.
            val neck = length * (if (sea) 0.11f else 0.09f)
            drawOval(skin, Offset(rx * 0.7f, -neck / 2f), androidx.compose.ui.geometry.Size(reach - rx * 0.7f, neck), alpha)
            drawOval(t.line, Offset(rx * 0.7f, -neck / 2f), androidx.compose.ui.geometry.Size(reach - rx * 0.7f, neck), alpha * 0.5f, style = THIN)
            // A sea turtle's head is the larger.
            val hw = length * (if (sea) 0.11f else 0.1f)
            val hh = length * (if (sea) 0.085f else 0.075f)
            drawOval(skin, Offset(reach - hw, -hh), androidx.compose.ui.geometry.Size(hw * 2f, hh * 2f), alpha)
            drawOval(t.line, Offset(reach - hw, -hh), androidx.compose.ui.geometry.Size(hw * 2f, hh * 2f), alpha * 0.7f, style = THIN)
            drawCircle(t.eye, length * 0.018f, Offset(reach + length * 0.04f, -length * 0.045f), alpha)
            drawCircle(t.eye, length * 0.018f, Offset(reach + length * 0.04f, length * 0.045f), alpha)
            // The shell: its rim, then the plates of its back.
            drawOval(shellRim, Offset(-rx, -ry), androidx.compose.ui.geometry.Size(rx * 2f, ry * 2f), alpha)
            drawOval(shell, Offset(-rx * 0.86f, -ry * 0.84f), androidx.compose.ui.geometry.Size(rx * 1.72f, ry * 1.68f), alpha)
            for (k in -1..1) {
                val cx = k * rx * 0.48f
                val w = rx * 0.24f
                val h = ry * 0.32f
                val hex = PLATE.apply {
                    rewind()
                    moveTo(cx - w, 0f)
                    lineTo(cx - w * 0.5f, -h)
                    lineTo(cx + w * 0.5f, -h)
                    lineTo(cx + w, 0f)
                    lineTo(cx + w * 0.5f, h)
                    lineTo(cx - w * 0.5f, h)
                    close()
                }
                drawPath(hex, shellDark, alpha * 0.55f, style = PLATES)
                drawLine(shellDark, Offset(cx - w * 0.5f, -h), Offset(cx - w * 0.6f, -ry * 0.82f), 1.1f, alpha = alpha * 0.45f)
                drawLine(shellDark, Offset(cx - w * 0.5f, h), Offset(cx - w * 0.6f, ry * 0.82f), 1.1f, alpha = alpha * 0.45f)
            }
            // Moss on an old shell, here and there, always in the same places for the same turtle.
            if (moss > 0f) for (k in 0 until 5) {
                val a = chance(seed, 90 + k) * TAU_F
                val r = 0.25f + 0.55f * chance(seed, 95 + k)
                drawCircle(t.moss, rx * (0.08f + 0.08f * chance(seed, 100 + k)), Offset(cos(a) * rx * r, sin(a) * ry * r), alpha * moss * 0.5f)
            }
            drawOval(t.shine, Offset(-rx * 0.4f, -ry * 0.62f), androidx.compose.ui.geometry.Size(rx * 0.7f, ry * 0.3f), alpha * 0.25f * (1f - depth))
            if (depth > 0.05f) drawOval(t.veil, Offset(-rx - length * 0.2f, -ry - length * 0.2f), androidx.compose.ui.geometry.Size((rx + length * 0.2f) * 2f, (ry + length * 0.2f) * 2f), alpha * depth * VEIL * 0.8f)
            drawOval(t.line, Offset(-rx, -ry), androidx.compose.ui.geometry.Size(rx * 2f, ry * 2f), alpha * 0.8f * (1f - 0.4f * depth), style = THIN)
        }
    }
}

private val CORNERS = listOf(1f to 1f, 1f to -1f, -1f to 1f, -1f to -1f)

// Kept from frame to frame and filled in again, as the fish's are: drawing is only ever done on the main thread.
private val LEG = Path()
private val TAIL = Path()
private val PLATE = Path()
private val COIL = Path()
private val PLATES = Stroke(width = 1.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)

/** A snail on the bed: its coiled shell, and, unless it has drawn in, its foot and two horns ahead of it. */
internal fun DrawScope.drawSnail(x: Float, y: Float, heading: Float, length: Float, phase: Float, tucked: Boolean, t: FishTones, alpha: Float) {
    translate(x, y) {
        rotate(heading * 180f / PI.toFloat(), Offset.Zero) {
            val r = length * 0.42f
            if (!tucked) {
                val stretch = 1f + 0.06f * sin(phase * 1.5f)
                drawOval(t.snailBody, Offset(-r * 0.9f, -r * 0.42f), androidx.compose.ui.geometry.Size(r * 2.6f * stretch, r * 0.84f), alpha)
                drawOval(t.line, Offset(-r * 0.9f, -r * 0.42f), androidx.compose.ui.geometry.Size(r * 2.6f * stretch, r * 0.84f), alpha * 0.5f, style = THIN)
                val head = r * 1.6f * stretch
                for (side in SIDES) {
                    drawLine(t.snailBody, Offset(head, side * r * 0.15f), Offset(head + r * 0.5f, side * r * 0.42f), 1.6f, StrokeCap.Round, alpha = alpha)
                    drawCircle(t.eye, 1.1f, Offset(head + r * 0.5f, side * r * 0.42f), alpha)
                }
            }
            drawCircle(t.shadow, r, Offset(2f, 3f), alpha * 0.3f)
            drawCircle(t.snailShell, r, Offset.Zero, alpha)
            // The coil, turning in to its point.
            val coil = COIL
            coil.rewind()
            for (i in 0..40) {
                val u = i / 40f
                val a = u * 4.4f * PI.toFloat()
                val rr = r * (0.92f - 0.85f * u)
                val px = cos(a) * rr - r * 0.08f * u
                val py = sin(a) * rr
                if (i == 0) coil.moveTo(px, py) else coil.lineTo(px, py)
            }
            drawPath(coil, t.snailDark, alpha * 0.8f, style = Stroke(width = 1.3f, cap = StrokeCap.Round))
            drawCircle(t.shine, r * 0.25f, Offset(-r * 0.35f, -r * 0.35f), alpha * 0.3f)
            drawCircle(t.line, r, Offset.Zero, alpha * 0.8f, style = THIN)
        }
    }
}

/**
 * Whatever lives in the pond, drawn as it is: [shape] is the fish's own path, filled in here for a fish. In the
 * water ([deep]) it is seen at its depth: near the top its shadow lies well apart from it on the bed and soft, near
 * the bed close under it; deeper, it is a little smaller and seen through more of the water.
 */
internal fun DrawScope.drawCreature(
    f: Fish, shape: FishShape, t: FishTones, length: Float, x0: Float, y0: Float, alpha: Float, shadow: Float,
    deep: Boolean = true, blend: Float = 1f, plain: Boolean = false,
) {
    // Drawn where it is between the last two steps; put somewhere rather than swum there, simply where it is.
    val back = if (blend >= 1f || abs(f.x - f.wasX) + abs(f.y - f.wasY) > BLEND_JUMP) 0f else 1f - blend
    val x = x0 - (f.x - f.wasX) * back
    val y = y0 - (f.y - f.wasY) * back
    val heading = f.heading - angleTo(f.wasHeading, f.heading) * back
    val phase = f.phase - (f.phase - f.wasPhase) * back
    val bend = f.bend - (f.bend - f.wasBend) * back
    // Out of the water (in the pail, in the air, carried, on its way out) its tail works fully, as it always did.
    val sweep = if (f.where == Where.Water) f.sweep - (f.sweep - f.wasSweep) * back else 1f
    val d = if (deep && f.kind != Kind.Snail) f.depth else 0f
    val len = length * (1f - 0.08f * d)
    when (f.kind) {
        Kind.Turtle, Kind.SeaTurtle -> drawTurtle(x, y, heading, len, phase, f.rest <= 0f, t, alpha, shadow, sea = f.kind == Kind.SeaTurtle, moss = f.ripe, seed = f.seed, depth = d)
        Kind.Snail -> drawSnail(x, y, heading, length, phase, f.tucked > 0f || f.where != Where.Water, t, alpha)
        else -> {
            val fan = if (f.where == Where.Water) (1f - f.speed / (f.kind.cruise * 1.1f)).coerceIn(0f, 1f) else 0f
            shape.set(x, y, heading, len, phase, bend, f.look, fan, belly = smooth(f.full), sweep = sweep)
            if (shadow > 0f) {
                val off = if (deep) 9f - 6.5f * d else 5f
                val dark = shadow * alpha * (if (deep) 0.7f + 0.5f * d else 1f)
                // (Deep and plain, its shadow lies nearly under it, and is left out.)
                if (!plain) drawFishShadow(shape, t, off, dark) else if (d < 0.6f) translate(off * 0.55f, off) { drawPath(shape.body, t.shadow, dark * 0.6f) }
            }
            drawFish(shape, f.look, f.seed, len, t, alpha, f.ripe, d, plain)
        }
    }
}

/** Moved further than this in a step, it was put there, and is drawn where it is. */
private const val BLEND_JUMP = 12f

/** How far a creature's months deepen its colours at most; how much of the water's colour is over one at the bed. */
private const val RIPE_SHOWS = 0.7f
private const val VEIL = 0.34f

/**
 * Where the light comes from when the page says nothing (the dawn's, from the upper left, as on the beans), and how
 * nearly a fish must face along it for its back to glint. [lightOf] turns the page's own light into that angle.
 */
private const val LIGHT_FROM = -2.36f

/** The angle the hour's light comes from, where it stands at ([x], [y]) over the page, 0 to 1 of its width and height. */
internal fun lightOf(x: Float, y: Float): Float = kotlin.math.atan2(y - 0.5f, x - 0.5f)
private const val GLINT_FROM = 0.94f
private val GLINT = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private const val TAU_F = (2 * PI).toFloat()

/**
 * A frog from above, facing [heading]: its body and broad head, spots on its back, two eyes standing up at the front,
 * small front legs, and its long hind legs folded at its sides, or stretched out behind it in a [leaping] jump.
 * [breath] moves its throat.
 */
internal fun DrawScope.drawFrog(x: Float, y: Float, heading: Float, size: Float, breath: Float, leaping: Boolean, t: FishTones, alpha: Float, croak: Float = 0f) {
    val l = FROG_LENGTH * size
    translate(x, y) {
        rotate(heading * 180f / PI.toFloat(), Offset.Zero) {
            for (side in SIDE_PAIR) {
                if (leaping) {
                    drawLine(t.frog, Offset(-l * 0.2f, side * l * 0.18f), Offset(-l * 0.95f, side * l * 0.22f), l * 0.1f, StrokeCap.Round, alpha = alpha)
                    drawLine(t.line, Offset(-l * 0.2f, side * l * 0.18f), Offset(-l * 0.95f, side * l * 0.22f), 0.6f, StrokeCap.Round, alpha = alpha * 0.5f)
                } else {
                    // Thigh forward along its side, shin back: folded as it sits.
                    drawOval(t.frog, Offset(-l * 0.42f, side * l * 0.3f - l * 0.08f), androidx.compose.ui.geometry.Size(l * 0.42f, l * 0.16f), alpha)
                    drawOval(t.line, Offset(-l * 0.42f, side * l * 0.3f - l * 0.08f), androidx.compose.ui.geometry.Size(l * 0.42f, l * 0.16f), alpha * 0.55f, style = THIN)
                    drawLine(t.frogDark, Offset(-l * 0.4f, side * l * 0.32f), Offset(-l * 0.55f, side * l * 0.42f), 1.4f, StrokeCap.Round, alpha = alpha * 0.8f)
                }
                // The small front legs.
                drawLine(t.frog, Offset(l * 0.16f, side * l * 0.18f), Offset(l * 0.3f, side * l * 0.34f), l * 0.06f, StrokeCap.Round, alpha = alpha)
            }
            // Body, then the head, a little broader with each breath.
            drawOval(t.frog, Offset(-l * 0.38f, -l * 0.25f), androidx.compose.ui.geometry.Size(l * 0.66f, l * 0.5f), alpha)
            val swell = 1f + 0.04f * breath
            drawOval(t.frog, Offset(l * 0.06f, -l * 0.22f * swell), androidx.compose.ui.geometry.Size(l * 0.36f, l * 0.44f * swell), alpha)
            drawOval(t.frogPale, Offset(l * 0.2f, -l * 0.08f * swell), androidx.compose.ui.geometry.Size(l * 0.18f, l * 0.16f * swell), alpha * 0.35f)
            // The spots on its back and the paler line down it.
            for (k in 0 until 4) drawCircle(t.frogDark, l * (0.05f + 0.015f * (k % 2)), Offset(-l * 0.25f + k * l * 0.11f, (if (k % 2 == 0) -1f else 1f) * l * 0.09f), alpha * 0.55f)
            drawLine(t.frogPale, Offset(-l * 0.32f, 0f), Offset(l * 0.18f, 0f), 1.1f, StrokeCap.Round, alpha = alpha * 0.5f)
            drawOval(t.line, Offset(-l * 0.38f, -l * 0.25f), androidx.compose.ui.geometry.Size(l * 0.66f, l * 0.5f), alpha * 0.6f, style = THIN)
            // Calling: the sacs at the corners of its mouth swell out like two small balloons, and go down.
            if (croak > 0f) {
                val r = l * 0.11f * sin(PI.toFloat() * croak)
                for (side in SIDE_PAIR) {
                    val c = Offset(l * 0.22f, side * l * 0.25f)
                    drawCircle(t.frogPale, r, c, alpha * 0.92f)
                    drawCircle(t.line, r, c, alpha * 0.8f, style = THIN)
                    drawCircle(t.shine, r * 0.3f, c + Offset(-r * 0.3f, -r * 0.3f), alpha * 0.7f)
                }
            }
            // The eyes standing up at the front.
            for (side in SIDE_PAIR) {
                val c = Offset(l * 0.3f, side * l * 0.15f)
                drawCircle(t.frog, l * 0.08f, c, alpha)
                drawCircle(t.line, l * 0.08f, c, alpha * 0.6f, style = THIN)
                drawCircle(t.eye, l * 0.04f, c, alpha)
                drawCircle(t.shine, l * 0.015f, c + Offset(-l * 0.015f, -l * 0.015f), alpha * 0.8f)
            }
        }
    }
}

private const val FROG_LENGTH = 27f
private val SIDE_PAIR = floatArrayOf(-1f, 1f)
