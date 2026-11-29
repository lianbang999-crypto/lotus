package org.foyue.lotus.feature.pond

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.pow
import kotlin.math.sin
import org.foyue.lotus.feature.nianfo.Sprite
import org.foyue.lotus.feature.nianfo.Tones
import org.foyue.lotus.feature.nianfo.brush
import org.foyue.lotus.feature.nianfo.curve
import org.foyue.lotus.feature.nianfo.inside
import org.foyue.lotus.feature.nianfo.oval
import org.foyue.lotus.feature.nianfo.pathOf
import org.foyue.lotus.feature.nianfo.paintPetal
import org.foyue.lotus.feature.nianfo.petal
import org.foyue.lotus.feature.nianfo.wash
import org.foyue.lotus.feature.nianfo.wobble

/*
 * The 放生池's picture. The bank and what stands on it are in the hand of the 功過格's bowl (`LedgerArt`): a brush's
 * line in warm brown over pale mineral washes. The water and what lies on it are seen as they are (the user, 11-28:
 * 「美術更真實」): deeper toward the middle, the sky's light across it, the bed showing through at the shallows, leaves
 * and flowers in their own light with no line round them. What stays still (the water, the bank, the pail, the leaves) is painted once into bitmaps
 * for a page of this size; the fish are drawn each frame, as their bodies bend as they swim.
 */

private const val TAU = 6.2831855f

/** The still pieces, painted for [scale] pixels to the dp. Heavy to make, so made off the main thread. */
internal class PondArt(
    val width: Float,
    val height: Float,
    val bank: Float,
    val scale: Float,
    val dark: Boolean,
    leaves: List<Leaf>,
    val place: Place = Place.Pond,
    val season: Season = Season.Summer,
    reeds: List<Reed> = emptyList(),
) {
    val tones = Tones(dark)
    val fishTones = FishTones.of(tones)
    private val foot = height - bank

    /** Kept for what moves on the water every frame (the sea's waves), so that a frame allocates nothing. */
    val swash = Path()
    val swell = Path()
    val icePath = Path()

    /** Where the 七寶池's gold sand glints now and then: x, y and a phase of its own, three to a grain. */
    val glints: FloatArray = kotlin.random.Random(31).let { r -> FloatArray(GLINTS * 3) { i -> when (i % 3) { 0 -> r.nextFloat() * width; 1 -> 40f + r.nextFloat() * (foot - 60f); else -> r.nextFloat() * 6.28f } } }

    val backdrop: ImageBitmap = ImageBitmap(max(1, ceil(width * scale).toInt()), max(1, ceil(height * scale).toInt())).also { image ->
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(image.width.toFloat(), image.height.toFloat())) {
            scale(scale, scale, Offset.Zero) {
                when (place) {
                    Place.Pond -> paintWater(tones, width, foot)
                    Place.Lake -> paintLake(tones, width, foot)
                    Place.Stream -> paintStream(tones, width, foot)
                    Place.River -> paintRiver(tones, width, foot)
                    Place.Sea -> paintSea(tones, width, foot)
                    Place.Jewel -> paintJewel(tones, width, foot)
                }
                // The year on the water: winter's paler, autumn's a little warm. 極樂 has no seasons.
                if (place != Place.Jewel) {
                    when (season) {
                        Season.Winter -> drawRect(tones.shine, size = Size(width, foot + 16f), alpha = if (tones.dark) 0.05f else 0.22f)
                        Season.Autumn -> drawRect(tones.clay(0xFFE9C98F), size = Size(width, foot + 16f), alpha = if (tones.dark) 0.05f else 0.1f)
                        else -> Unit
                    }
                }
                for (l in leaves) wash(oval(l.x + 5f, l.y + 8f, l.rx, l.ry, n = 40, wob = 1f, p = l.seed), tones.leafShadow, 0.3f)
                if (bank > 0f) {
                    if (place == Place.Jewel) paintSteps(tones, width, height, foot) else paintBank(tones, width, height, foot, place)
                }
            }
        }
    }

    val leaves: List<Sprite> = leaves.map { l ->
        val r = max(l.rx, l.ry) + 6f
        sprite(Rect(-r, -r, r, r)) { paintPad(tones, l.rx, l.ry, l.turned, l.seed) }
    }

    /** The flowers standing by the leaves, by colour: 0 the pond's pink, then the 阿彌陀經's 青 黃 赤 白. */
    val blooms: Map<Int, Sprite> = leaves.map { it.bloom }.filter { it >= 0 }.distinct().associateWith { c ->
        val s = if (place == Place.Jewel) JEWEL_BLOOM else BLOOM
        sprite(Rect(-44f * s, -46f * s, 44f * s, 14f * s)) {
            if (c == 0) paintColouredBloom(tones, s, POND_LOTUS) else paintColouredBloom(tones, s, BLOOM_COLOURS[c - 1])
        }
    }

    /** Each clump of reeds on the stage, in its order, painted with its foot at the sprite's origin, so that it sways from there. */
    val reeds: List<Sprite> = reeds.map { r ->
        sprite(Rect(-REED_BOX_W * r.size, -REED_BOX_H * r.size, REED_BOX_W * r.size, 14f)) { paintReeds(tones, place, season, r) }
    }

    val pail: Sprite = sprite(PAIL_BOX) { paintPail(tones) }

    /** The pail turned over on the bank to rest, once today's given pails are done: only when the bank is drawn. */
    val pailOver: Sprite by lazy { sprite(PAIL_BOX) { paintPailOver(tones) } }

    /** The stone a turtle basks on, where the water has one, painted round its own middle. */
    val stone: Sprite? = stoneOf(place, width, foot)?.let { st ->
        sprite(Rect(-st.rx - 12f, -st.ry - 12f, st.rx + 14f, st.ry + 16f)) { paintStone(tones, st.rx, st.ry) }
    }
    val jar: Sprite = sprite(JAR_BOX) { paintJar(tones) }

    /** The jar as it is with [left] handfuls in it today: full, lower, a little, empty; nothing more to count. */
    fun jarHolding(left: Int): Sprite = if (left >= PondDay.FREE) jar else jarsLower[left.coerceIn(0, PondDay.FREE - 1)]
    private val jarsLower: List<Sprite> by lazy { List(PondDay.FREE) { k -> sprite(JAR_BOX) { paintJar(tones, k) } } }
    /** The boat moored at the water's edge, its middle at its waterline at the origin, its stake on the bank. */
    val boat: Sprite by lazy { sprite(BOAT_BOX) { scale(BOAT_SCALE, BOAT_SCALE, Offset.Zero) { paintBoat(tones) } } }

    /** The market's stall on the bank, its feet at the origin: the same little stall the map has; at night its lantern lit. */
    val stall: Sprite by lazy { sprite(STALL_BOX) { paintBankStall(tones, night = false) } }
    val stallNight: Sprite by lazy { sprite(STALL_BOX) { paintBankStall(tones, night = true) } }
    val petal: Sprite = sprite(Rect(-8f, -8f, 8f, 8f)) { paintPetal(tones, 6f) }
    val fallenLeaf: Sprite = sprite(Rect(-12f, -12f, 12f, 12f)) { paintFallenLeaf(tones) }

    private fun sprite(box: Rect, paint: DrawScope.() -> Unit): Sprite {
        val image = ImageBitmap(max(1, ceil(box.width * scale).toInt()), max(1, ceil(box.height * scale).toInt()))
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(image.width.toFloat(), image.height.toFloat())) {
            withTransform({
                scale(scale, scale, Offset.Zero)
                translate(-box.left, -box.top)
            }) { paint() }
        }
        return Sprite(image, box)
    }

    companion object {
        const val GLINTS = 22
        const val BLOOM = 0.86f
        const val JEWEL_BLOOM = 1.15f
        private const val R = PondStage.PAIL_RADIUS
        val PAIL_BOX = Rect(-R - 10f, -R - 10f, R + 10f, R * 1.42f + 10f)
        private const val J = PondStage.JAR_RADIUS
        val JAR_BOX = Rect(-J - 8f, -J - 8f, J + 8f, J + 12f)
        /** The boat drawn this much larger than its painting, so it reads as a boat at a glance. */
        const val BOAT_SCALE = 1.2f
        val BOAT_BOX = Rect(-42f * BOAT_SCALE, -22f * BOAT_SCALE, 52f * BOAT_SCALE, 40f * BOAT_SCALE)

        /** The stall: [pictureMarket]'s 48 box drawn this much larger, its feet (y 43 there) at the origin. */
        const val STALL_SCALE = 1.35f
        val STALL_BOX = Rect(-36f, -64f, 36f, 10f)
        private const val REED_BOX_W = 52f
        private const val REED_BOX_H = 150f

        /** 青 黃 赤 白: each a petal's fill, its tip and its heart. */
        /** The pond's own lotus: a blush toward the tips, white at the heart. */
        private val POND_LOTUS = longArrayOf(0xFFF3D3CB, 0xFFE59AA3, 0xFFFDF6F0)
        private val BLOOM_COLOURS = listOf(
            longArrayOf(0xFFBFD3E0, 0xFF7E9FBA, 0xFFEFF5F8),
            longArrayOf(0xFFF3DFA2, 0xFFE0B65A, 0xFFFBF3DC),
            longArrayOf(0xFFF0B9A6, 0xFFDA7F67, 0xFFFBEAE2),
            longArrayOf(0xFFF6F1E8, 0xFFDCD3C4, 0xFFFFFFFF),
        )

        /** The water inside the pail's rim, where its fish show. */
        const val PAIL_WATER = R - 8f
    }
}

/** Earth, dimmed far more than a bowl is at night: there is a whole band of it. */
private fun Tones.earth(c: Long): Color = if (dark) lerp(Color(c), Color(0xFF191613), 0.78f) else Color(c)

private fun DrawScope.paintWater(t: Tones, w: Float, foot: Float) = paintStillWater(t, w, foot, deepX = 0.56f, deepY = 0.5f)

/**
 * Still water as it is seen from above: deeper and greener toward the middle, the bed showing through at the
 * shallows by the bank, the sky's light lying across it from the upper left, and nothing drawn on it that is not
 * there (no lines for waves on a still pond). [deepX] and [deepY] are where it is deepest, as fractions of the water.
 */
private fun DrawScope.paintStillWater(t: Tones, w: Float, foot: Float, deepX: Float, deepY: Float) {
    val water = Size(w, foot + 16f)
    drawRect(
        Brush.radialGradient(
            0f to t.water(0xFF9EBFBB),
            0.45f to t.water(0xFFB6D0CB),
            1f to t.water(0xFFD3E2D8),
            center = Offset(w * deepX, foot * deepY),
            radius = max(w, foot) * 0.62f,
        ),
        size = water,
    )
    // The bed through the shallows by the bank: stones and silt, softened by the water over them.
    val r = kotlin.random.Random(17)
    repeat(18) {
        val x = r.nextFloat() * w
        val y = foot - 6f - r.nextFloat() * foot * 0.13f
        val rx = 5f + r.nextFloat() * 11f
        wash(oval(x, y, rx, rx * (0.55f + r.nextFloat() * 0.3f), n = 24, wob = 1f, p = it.toFloat()), t.water(if (it % 3 == 0) 0xFFB9C3AE else 0xFFC6CDB8), 0.16f + r.nextFloat() * 0.14f)
    }
    // Weed on the bed in the deep, dark and soft.
    repeat(7) {
        val x = w * (0.2f + r.nextFloat() * 0.65f)
        val y = foot * (0.3f + r.nextFloat() * 0.45f)
        wash(oval(x, y, 18f + r.nextFloat() * 26f, 8f + r.nextFloat() * 10f, n = 30, wob = 4f, p = it * 3f), t.water(0xFF8DAF9E), 0.16f)
    }
    // The bank's shade along the water's foot, and the far side's.
    drawRect(
        Brush.verticalGradient(0f to Color.Transparent, 1f to t.water(0xFF8FA99D), startY = foot - 46f, endY = foot + 4f),
        topLeft = Offset(0f, foot - 46f), size = Size(w, 62f), alpha = 0.32f,
    )
    // The sky in it: light from the upper left, fading across, and a second, fainter band below.
    drawRect(
        Brush.linearGradient(
            0f to t.shine.copy(alpha = if (t.dark) 0.08f else 0.42f),
            0.42f to t.shine.copy(alpha = 0f),
            start = Offset(0f, 0f), end = Offset(w * 0.9f, foot * 0.55f),
        ),
        size = water,
    )
    drawRect(
        Brush.linearGradient(
            0f to t.shine.copy(alpha = 0f),
            0.5f to t.shine.copy(alpha = if (t.dark) 0.04f else 0.16f),
            1f to t.shine.copy(alpha = 0f),
            start = Offset(0f, foot * 0.58f), end = Offset(w, foot * 0.82f),
        ),
        size = water,
    )
}

private fun DrawScope.paintBank(t: Tones, w: Float, h: Float, foot: Float, place: Place) {
    val edge = List(49) { i ->
        val u = i / 48f
        Offset(-8f + (w + 16f) * u, foot + wobble(u * TAU, 2f, 1.3f) * 3.2f)
    }
    val shape = edge + Offset(w + 8f, h + 8f) + Offset(-8f, h + 8f)
    wash(shape, t.earth(if (place == Place.Sea) 0xFFF1E6CC else 0xFFF2E8D7))
    inside(shape) {
        // Wet earth where the water laps.
        wash(edge + edge.asReversed().map { Offset(it.x, it.y + 13f) }, t.earth(0xFFE0D1B9), 0.75f)
        wash(oval(w * 0.24f, foot + 84f, w * 0.34f, 34f, n = 50, wob = 6f, p = 4f), t.earth(0xFFF8F1E4), 0.7f)
        wash(oval(w * 0.8f, foot + 110f, w * 0.3f, 30f, n = 50, wob = 6f, p = 7f), t.earth(0xFFEADFCB), 0.6f)
    }
    // Where the earth meets the water: wet and darker, no line drawn round it.
    drawPath(pathOf(edge), t.earth(0xFFB9A88E), 0.55f, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    fun pebble(x: Float, y: Float, rx: Float, ry: Float, seed: Float) {
        val stone = oval(x, y, rx, ry, n = 30, wob = 0.9f, p = seed)
        wash(oval(x + 1.5f, y + 2.5f, rx, ry, n = 20), t.footShadow, 0.35f)
        wash(stone, t.earth(0xFFDAD3C8))
        brush(stone, 1.5f, t.line, closed = true, alpha = 0.8f, phase = seed, breath = 5f)
    }
    // By running water the bank is gravel.
    if (place == Place.Stream || place == Place.River) {
        val r = kotlin.random.Random(11)
        repeat(22) { i ->
            val x = r.nextFloat() * w
            val y = foot + 18f + r.nextFloat() * (h - foot - 30f)
            if (kotlin.math.abs(x - w / 2f) < PondStage.PAIL_RADIUS + 14f && y < foot + PondStage.PAIL_DROP + 60f) return@repeat
            if (kotlin.math.abs(x - w * 0.17f) < 34f && y < foot + PondStage.PAIL_DROP + 40f) return@repeat
            if (x > w * 0.725f - 40f && y < foot + PondStage.PAIL_DROP + 40f) return@repeat
            pebble(x, y, 3f + r.nextFloat() * 6f, 2.5f + r.nextFloat() * 4f, i.toFloat())
        }
    }
    // On the shore, a few shells the sea has left.
    if (place == Place.Sea) {
        val r = kotlin.random.Random(23)
        repeat(9) { i ->
            val x = r.nextFloat() * w
            val y = foot + 22f + r.nextFloat() * (h - foot - 40f)
            if (kotlin.math.abs(x - w / 2f) < PondStage.PAIL_RADIUS + 16f && y < foot + PondStage.PAIL_DROP + 60f) return@repeat
            if (kotlin.math.abs(x - w * 0.17f) < 36f && y < foot + PondStage.PAIL_DROP + 40f) return@repeat
            if (x > w * 0.725f - 40f && y < foot + PondStage.PAIL_DROP + 40f) return@repeat
            val s = 4f + r.nextFloat() * 4f
            val a = r.nextFloat() * TAU
            // A cockle: a fan of ribs from its hinge.
            val shell = List(13) { k ->
                val u = k / 12f
                val t2 = a + (u - 0.5f) * 2.2f
                Offset(x + cos(t2) * s, y + sin(t2) * s * 0.85f)
            } + Offset(x - cos(a) * s * 0.35f, y - sin(a) * s * 0.3f)
            wash(shell, t.earth(if (i % 3 == 0) 0xFFEBC9B4 else 0xFFF6EEE2), 0.95f)
            brush(shell, 1.1f, t.line, closed = true, alpha = 0.7f, phase = i.toFloat(), breath = 3f)
            for (k in 1..3) {
                val t2 = a + (k / 4f - 0.5f) * 2.2f
                brush(listOf(Offset(x - cos(a) * s * 0.3f, y - sin(a) * s * 0.25f), Offset(x + cos(t2) * s * 0.9f, y + sin(t2) * s * 0.8f)), 0.7f, t.line, alpha = 0.45f)
            }
        }
    }
    // The jar's shadow too.
    wash(oval(w * 0.17f + 3f, foot + PondStage.PAIL_DROP + 12f, PondStage.JAR_RADIUS + 2f, PondStage.JAR_RADIUS, n = 30), t.footShadowNear, 0.32f * t.footShadowStrength.coerceAtMost(1.6f))
    // The pail's shadow on the earth.
    val r = PondStage.PAIL_RADIUS
    wash(oval(w / 2f + 5f, foot + PondStage.PAIL_DROP + 8f, r + 3f, r + 1f, n = 50), t.footShadowNear, 0.38f * t.footShadowStrength.coerceAtMost(1.6f))
}

/** A wooden pail seen from above: staves round a ring of water, its rope handle laid down toward us. */
internal fun DrawScope.paintPail(t: Tones) {
    val r = PondStage.PAIL_RADIUS
    val inner = PondArt.PAIL_WATER
    // The handle first, so the rim lies over its ends.
    val rope = curve(Offset(-r + 1f, 4f), Offset(-r * 0.92f, r * 1.5f), Offset(r * 0.92f, r * 1.5f), Offset(r - 1f, 4f), 30)
    brush(rope, 4.4f, t.clay(0xFFE7D2AE), taper = 30f, breath = 3f)
    brush(rope, 1.5f, t.line, taper = 12f, phase = 3f)
    val rim = oval(0f, 0f, r, r, n = 90, wob = 0.7f, p = 2f)
    wash(rim, t.clay(0xFFDDBB8C))
    inside(rim) {
        wash(oval(-r * 0.3f, -r * 0.34f, r * 0.9f, r * 0.8f, n = 40, wob = 2f, p = 5f), t.clay(0xFFE9CFA6), 0.7f)
    }
    for (i in 0 until 16) {
        val a = TAU * i / 16f + 0.2f
        brush(listOf(Offset(cos(a) * (inner + 0.5f), sin(a) * (inner + 0.5f)), Offset(cos(a) * (r - 0.6f), sin(a) * (r - 0.6f))), 1.1f, t.line, alpha = 0.55f, taper = 30f)
    }
    val water = oval(0f, 0f, inner, inner, n = 80, wob = 0.5f, p = 4f)
    wash(water, t.water(0xFFDCEBE9))
    inside(water) {
        wash(oval(inner * 0.2f, inner * 0.3f, inner * 0.9f, inner * 0.7f, n = 40, wob = 2f, p = 1f), t.water(0xFFCCE1E1), 0.7f)
        // The rim's shade on the water, on the far side from the light.
        brush(oval(0f, 0f, inner - 1.5f, inner - 1.5f, 3.4f, 5.6f, 30), 3.2f, t.leafShadow, alpha = 0.4f, taper = 5f)
    }
    brush(water, 1.7f, t.line, closed = true, phase = 1f, breath = 6f)
    brush(rim, 2.3f, t.line, closed = true, phase = 3f, breath = 7f)
    // The ears the rope is tied through.
    for (side in listOf(-1f, 1f)) wash(oval(side * (r - 3.5f), 3f, 2.6f, 2.6f, n = 16), t.line, 0.9f)
}

/**
 * The pail turned over on the bank to rest, seen from above: its bottom's boards, end grain and two seams, within the
 * staves sloping out to the rim, an iron hoop round them, and the rope handle laid down toward us as before.
 */
internal fun DrawScope.paintPailOver(t: Tones) {
    val r = PondStage.PAIL_RADIUS
    val inner = PondArt.PAIL_WATER
    val rope = curve(Offset(-r + 1f, 4f), Offset(-r * 0.92f, r * 1.5f), Offset(r * 0.92f, r * 1.5f), Offset(r - 1f, 4f), 30)
    brush(rope, 4.4f, t.clay(0xFFE7D2AE), taper = 30f, breath = 3f)
    brush(rope, 1.5f, t.line, taper = 12f, phase = 3f)
    val rim = oval(0f, 0f, r, r, n = 90, wob = 0.7f, p = 2f)
    wash(rim, t.clay(0xFFD8B482))
    inside(rim) {
        wash(oval(-r * 0.3f, -r * 0.34f, r * 0.9f, r * 0.8f, n = 40, wob = 2f, p = 5f), t.clay(0xFFE6C99D), 0.6f)
    }
    for (i in 0 until 16) {
        val a = TAU * i / 16f + 0.2f
        brush(listOf(Offset(cos(a) * (inner + 0.5f), sin(a) * (inner + 0.5f)), Offset(cos(a) * (r - 0.6f), sin(a) * (r - 0.6f))), 1.1f, t.line, alpha = 0.55f, taper = 30f)
    }
    // The hoop, a little in from the rim.
    val hoopR = inner + (r - inner) * 0.42f
    brush(oval(0f, 0f, hoopR, hoopR, n = 70, wob = 0.4f, p = 6f), 2.6f, t.clay(0xFF6E5A48), alpha = 0.8f, closed = true, breath = 5f)
    // The bottom: three boards side by side, the light on the far side from the shade.
    val bottom = oval(0f, 0f, inner, inner, n = 80, wob = 0.5f, p = 4f)
    wash(bottom, t.clay(0xFFCFA673))
    inside(bottom) {
        wash(oval(-inner * 0.25f, -inner * 0.3f, inner * 0.8f, inner * 0.7f, n = 40, wob = 2f, p = 1f), t.clay(0xFFE3C291), 0.65f)
        for (x in listOf(-inner / 3f, inner / 3f)) {
            brush(listOf(Offset(x, -inner), Offset(x + 0.6f, inner)), 1.1f, t.line, alpha = 0.6f, taper = 20f)
        }
        // A little end grain on each board.
        for (k in 0 until 3) {
            val cx = (k - 1) * inner * 0.66f
            brush(List(9) { i -> Offset(cx - 2.5f + sin(i * 0.8f + k) * 0.8f, -inner * 0.55f + i * inner * 0.14f) }, 0.7f, t.line, alpha = 0.25f, taper = 10f)
        }
    }
    brush(bottom, 1.7f, t.line, closed = true, phase = 1f, breath = 6f)
    brush(rim, 2.3f, t.line, closed = true, phase = 3f, breath = 7f)
    for (side in listOf(-1f, 1f)) wash(oval(side * (r - 3.5f), 3f, 2.6f, 2.6f, n = 16), t.line, 0.9f)
}

/** A celadon jar of food from above: its glazed shoulder, its mouth, and the food heaped in it, as the market's. */
internal fun DrawScope.paintJar(t: Tones, left: Int = PondDay.FREE) {
    val r = PondStage.JAR_RADIUS
    val body = oval(0f, 0f, r, r, n = 60, wob = 0.5f, p = 3f)
    wash(body, t.clay(0xFFB5C9BC))
    inside(body) {
        wash(oval(-r * 0.35f, -r * 0.4f, r * 0.7f, r * 0.55f, n = 30), t.clay(0xFFDCE7DE), 0.85f)
        wash(oval(r * 0.5f, r * 0.5f, r * 0.7f, r * 0.6f, n = 30), t.clay(0xFF97AE9F), 0.45f)
    }
    brush(body, 1.9f, t.line, closed = true, phase = 2f, breath = 6f)
    val lip = oval(0f, 0f, r * 0.6f, r * 0.6f, n = 40, wob = 0.3f, p = 1f)
    wash(lip, t.clay(0xFFC3D4C8))
    val mouth = oval(0f, 0f, r * 0.5f, r * 0.5f, n = 40, wob = 0.3f, p = 1f)
    wash(mouth, t.clay(0xFF55473A))
    // The food heaped in it, seen from above: pellets over the whole mouth, the near ones last.
    val food = kotlin.random.Random(4)
    // Lower as the day's handfuls go: fewer, deeper down, so the pellets lie nearer the middle; none at the last.
    val share = left.coerceIn(0, PondDay.FREE) / PondDay.FREE.toFloat()
    inside(mouth) {
        if (share < 1f) wash(oval(0f, 0f, r * 0.42f, r * 0.42f, n = 30), t.clay(0xFF3A3029), 0.5f + 0.3f * (1f - share))
        val grains = List((16 * share).toInt()) {
            val a = food.nextFloat() * TAU
            val d = kotlin.math.sqrt(food.nextFloat()) * r * (0.2f + 0.24f * share)
            Offset(cos(a) * d, sin(a) * d)
        }.sortedBy { it.y }
        for (g in grains) paintGrain(t, g.x, g.y, 2.1f + 0.2f * share)
    }
    brush(lip, 1.4f, t.line, closed = true, phase = 4f, breath = 5f)
}

/** A blade from its foot along [points] to its point: [w] wide at the foot, narrowing all the way. */
private fun blade(points: List<Offset>, w: Float): List<Offset> {
    val n = points.size
    val left = ArrayList<Offset>(n)
    val right = ArrayList<Offset>(n)
    for (i in 0 until n) {
        val a = points[max(0, i - 1)]
        val b = points[minOf(n - 1, i + 1)]
        val d = hypot(b.x - a.x, b.y - a.y).let { if (it == 0f) 1f else it }
        val h = w / 2f * (1f - i / (n - 1f)).pow(0.7f)
        left += Offset(points[i].x - (b.y - a.y) / d * h, points[i].y + (b.x - a.x) / d * h)
        right += Offset(points[i].x + (b.y - a.y) / d * h, points[i].y - (b.x - a.x) / d * h)
    }
    return left + right.asReversed()
}

/**
 * A clump of reeds at the water's edge, its foot at the origin, in the pond's hand: blades from one foot, each a
 * wash that narrows to its point with a hair of line round it, and the year on them. In spring the blades are young
 * and short; in summer full green, and by a pond two 香蒲 stand among them with their brown heads (still there in
 * autumn); by a lake or a river the reeds carry plumes, purple-brown in summer and white in autumn and winter. In
 * autumn the blades turn ochre; in winter they are pale and some are broken over.
 */
private fun DrawScope.paintReeds(t: Tones, place: Place, season: Season, reed: Reed) {
    val r = kotlin.random.Random(reed.seed * 31 + place.ordinal)
    val z = reed.size
    val s = z * when (season) {
        Season.Spring -> 0.68f
        Season.Winter -> 0.9f
        else -> 1f
    }
    val greens = when (season) {
        Season.Spring -> longArrayOf(0xFFB7CD90, 0xFF9DB97A)
        Season.Summer -> longArrayOf(0xFF97B076, 0xFF7C9862)
        Season.Autumn -> longArrayOf(0xFFD2B46F, 0xFFB59858)
        Season.Winter -> longArrayOf(0xFFD6CAAA, 0xFFBCAD8C)
    }
    val side = if (reed.lean < 0f) -1f else 1f
    // Its shade on the wet earth at its foot.
    wash(oval(5f * side, 4f, 22f * z, 5f, n = 30, wob = 0.6f, p = reed.seed.toFloat()), t.footShadowNear, if (t.dark) 0.12f else 0.22f)

    // The tall stems first, so that the blades stand before them.
    val plumes = place == Place.Lake || place == Place.River
    val cattails = place == Place.Pond && (season == Season.Summer || season == Season.Autumn)
    if ((plumes && season != Season.Spring) || cattails) {
        repeat(if (cattails) 2 else 3) { k ->
            val bx = (k - 0.8f) * 7f * z
            val h = (90f + 12f * k + r.nextFloat() * 8f) * s
            val lean = side * (4f + 8f * k + r.nextFloat() * 6f) * z
            val top = Offset(bx + lean, -h)
            val stem = curve(Offset(bx, 0f), Offset(bx + lean * 0.1f, -h * 0.4f), Offset(bx + lean * 0.6f, -h * 0.8f), top, 14)
            brush(stem, 2f * z, t.plant(greens[1]), taper = 2f, breath = 3f)
            if (cattails) {
                // 香蒲: a brown head on the stem below its point, and the bare spike above it.
                val dir = Offset((top.x - stem[10].x), (top.y - stem[10].y)).let { val d = hypot(it.x, it.y); Offset(it.x / d, it.y / d) }
                val a = Offset(top.x - dir.x * 30f * z, top.y - dir.y * 30f * z)
                val b = Offset(top.x - dir.x * 7f * z, top.y - dir.y * 7f * z)
                brush(listOf(b, top, Offset(top.x + dir.x * 7f * z, top.y + dir.y * 7f * z)), 1.2f * z, t.plant(0xFF8C7A55), taper = 3f)
                val head = capsule(a, b, 3.6f * z)
                wash(head, t.clay(0xFF7C5236))
                inside(head) { wash(capsule(Offset(a.x - 1.2f, a.y), Offset(b.x - 1.2f, b.y), 1.2f * z), t.clay(0xFF9A6A47), 0.8f) }
                brush(head, 1.1f, t.line, closed = true, alpha = 0.8f, breath = 3f)
            } else {
                // A reed's plume, hanging to the side it leans: purple-brown in summer, white once the year turns.
                val plume = t.plant(if (season == Season.Summer) 0xFFA38672 else if (season == Season.Autumn) 0xFFF0E7D4 else 0xFFE3D9C5)
                // Its axis arches over from the top of the stem, and fine hairs hang from it, longer toward the middle.
                val axis = curve(top, Offset(top.x + side * 6f * z, top.y - 6f * z), Offset(top.x + side * 14f * z, top.y - 2f * z), Offset(top.x + side * 18f * z, top.y + 12f * z), 12)
                wash(oval(top.x + side * 11f * z, top.y + 6f * z, 9f * z, 10f * z, n = 24, wob = 1f, p = k.toFloat()), plume, 0.5f)
                for (j in 1 until axis.size) {
                    val p = axis[j]
                    val u = j / (axis.size - 1f)
                    val hang = (5f + 6f * kotlin.math.sin(u * PI.toFloat())) * z
                    for (q in listOf(-1f, 1f)) {
                        brush(listOf(p, Offset(p.x + side * (1.5f + q * 2.2f) * z, p.y + hang * 0.55f), Offset(p.x + side * (2.5f + q * 3f) * z, p.y + hang)), 1.6f * z, plume, taper = 2.5f, breath = 3f, phase = j + q)
                    }
                }
                brush(axis, 1.1f * z, t.plant(0xFF8C7A55), alpha = 0.8f, taper = 3f)
            }
        }
    }

    // The blades: those at the back a shade darker, then the front ones over them.
    val n = if (place == Place.Stream) 11 else 10
    for (i in 0 until n) {
        val back = i < n / 2
        val bx = (r.nextFloat() - 0.5f) * 18f * z
        val h = (58f + r.nextFloat() * 48f) * s * (if (back) 1f else 0.84f)
        val lean = (side * (6f + r.nextFloat() * 14f) + (r.nextFloat() - 0.5f) * 34f) * z
        val brokenOver = (season == Season.Winter && r.nextFloat() < 0.32f) || (season == Season.Autumn && r.nextFloat() < 0.12f)
        val points = if (brokenOver) {
            // Up most of the way, then bent over at a knee and hanging.
            val knee = Offset(bx + lean * 0.4f, -h * 0.64f)
            val turn = if (lean >= 0f) 1f else -1f
            curve(Offset(bx, 0f), Offset(bx + lean * 0.08f, -h * 0.3f), Offset(knee.x - lean * 0.06f, -h * 0.5f), knee, 10) +
                curve(knee, Offset(knee.x + turn * 8f * z, knee.y - 5f * z), Offset(knee.x + turn * 15f * z, knee.y + 2f * z), Offset(knee.x + turn * 19f * z, knee.y + 20f * z), 8).drop(1)
        } else {
            curve(Offset(bx, 0f), Offset(bx + lean * 0.08f, -h * 0.4f), Offset(bx + lean * 0.55f, -h * 0.8f), Offset(bx + lean, -h), 16)
        }
        val shape = blade(points, (5.2f + r.nextFloat() * 1.8f) * z)
        wash(shape, t.plant(greens[if (back) 1 else 0]))
        brush(shape, 0.8f, t.line, closed = true, alpha = if (back) 0.4f else 0.6f, phase = i.toFloat(), breath = 3f)
    }
}

/** A long round shape from [a] to [b], [r] wide each side: a 香蒲's head. */
private fun capsule(a: Offset, b: Offset, r: Float): List<Offset> {
    val angle = kotlin.math.atan2(b.y - a.y, b.x - a.x)
    val half = PI.toFloat() / 2f
    return oval(b.x, b.y, r, r, angle - half, angle + half, 10) + oval(a.x, a.y, r, r, angle + half, angle + 3f * half, 10)
}

/** A leaf fallen on the water in autumn: a willow's, ochre, with its middle vein. */
private fun DrawScope.paintFallenLeaf(t: Tones) {
    val shape = petal(-1f, 9f, 1f, -10f, 4.2f)
    wash(shape, t.plant(0xFFE0B15E))
    inside(shape) { wash(oval(1f, 4f, 4f, 6f, n = 16), t.plant(0xFFC98B45), 0.6f) }
    brush(listOf(Offset(-1f, 9f), Offset(0f, 0f), Offset(1f, -9f)), 0.9f, t.line, alpha = 0.6f, taper = 4f)
    brush(shape, 1.1f, t.line, closed = true, alpha = 0.8f, breath = 4f)
}

/** A lotus of another colour, as the pond's own is drawn: petals round a heart, [c] its fill, tip and heart. */
private fun DrawScope.paintColouredBloom(t: Tones, s: Float, c: LongArray) {
    fun one(a: Float, length: Float, w: Float, lighter: Float) {
        val tx = sin(a) * length * s
        val ty = -cos(a) * length * s
        val bx = sin(a) * 3f * s
        val by = 2f * s
        val p = petal(bx, by, tx, ty, w * s)
        val path = pathOf(p)
        // Each petal white at its foot and blushing toward its tip, its veins fine and its edge its own deeper tone.
        drawPath(
            path,
            Brush.linearGradient(
                0f to t.plant(c[2]),
                0.45f to lerp(t.plant(c[0]), t.plant(c[2]), lighter),
                1f to t.plant(c[1]),
                start = Offset(bx, by), end = Offset(tx, ty),
            ),
        )
        for (k in -1..1) {
            val vx = tx * 0.86f + bx * 0.14f + cos(a) * k * w * s * 0.35f
            val vy = ty * 0.86f + by * 0.14f + sin(a) * k * w * s * 0.35f
            drawLine(t.plant(c[1]), Offset(bx, by), Offset(vx, vy), 0.6f, alpha = 0.3f)
        }
        drawPath(path, lerp(t.plant(c[1]), t.clay(0xFF7A4A4A), 0.25f), 0.42f, style = Stroke(0.9f, join = StrokeJoin.Round))
    }
    for (a in listOf(-1.35f, 1.35f, -0.92f, 0.92f)) one(a, 27f, 10f, 0f)
    for (a in listOf(-0.48f, 0.48f)) one(a, 33f, 11f, 0.1f)
    one(0f, 36f, 11.5f, 0.2f)
    for (a in listOf(-0.78f, 0.78f)) one(a, 21f, 10f, 0.15f)
    for (a in listOf(-0.32f, 0.32f)) one(a, 20f, 9.5f, 0.3f)
    // Its heart: the seed head, gold, just showing between the inner petals.
    drawOval(t.plant(0xFFE5C25A), Offset(-4.5f * s, -6f * s), Size(9f * s, 6f * s), 0.9f)
    for (k in 0..4) drawCircle(t.plant(0xFFB89236), 0.7f * s, Offset((-2.6f + k * 1.3f) * s, (-3f - (k % 2)) * s), 0.8f)
}

/**
 * A water lily's leaf floating, seen as it is: glossy green, paler where the light falls and toward its middle, its
 * veins running out from where the stalk joins, its edge turned a little up so a pale rim catches the light and a
 * darker line lies just outside it; an older leaf's edge reddening. No line drawn round it.
 */
private fun DrawScope.paintPad(t: Tones, rx: Float, ry: Float, rot: Float, seed: Float) {
    rotate(rot * 180f / PI.toFloat(), Offset.Zero) {
        val notch = 0.16f
        val shape = List(65) { i ->
            val a = notch + (TAU - 2 * notch) * i / 64
            val w = wobble(a, 5f, seed) * 1.2f
            Offset((rx + w) * cos(a), (ry + w * 0.6f) * sin(a))
        } + Offset(rx * 0.05f, 0f)
        val path = pathOf(shape)
        // The light's side, turned back into the leaf's own frame so it stays at the upper left whatever the leaf's turn.
        val lx = cos(-rot - 2.36f) * rx * 0.35f
        val ly = sin(-rot - 2.36f) * ry * 0.35f
        drawPath(
            path,
            Brush.radialGradient(
                0f to t.plant(0xFFB6CB9C),
                0.6f to t.plant(0xFF9BB582),
                1f to t.plant(0xFF819F6C),
                center = Offset(lx, ly), radius = max(rx, ry) * 1.15f,
            ),
        )
        clipPath(path) {
            // Veins from the heart, a shade paler than the leaf.
            for (i in 0 until 15) {
                val a = notch + 0.18f + (TAU - 2 * notch - 0.36f) * i / 14
                drawLine(t.plant(0xFFC3D8A6), Offset(rx * 0.05f, 0f), Offset(rx * 0.97f * cos(a), ry * 0.97f * sin(a)), 0.8f, alpha = 0.38f)
            }
            // The upturned rim.
            drawPath(path, t.plant(0xFFD3E3BC), 0.5f, style = Stroke(3.2f, join = StrokeJoin.Round))
            if (chance(seed.toInt() * 7 + 3, 1) < 0.5f) drawPath(path, t.clay(0xFFA2654A), 0.28f, style = Stroke(1.6f, join = StrokeJoin.Round))
            // A sheen where the sky lies on it.
            drawOval(t.shine, Offset(lx - rx * 0.4f, ly - ry * 0.22f), Size(rx * 0.8f, ry * 0.44f), if (t.dark) 0.05f else 0.22f)
        }
        drawPath(path, t.plant(0xFF5E7E48), 0.45f, style = Stroke(0.9f, join = StrokeJoin.Round))
    }
}

private fun DrawScope.flowLines(t: Tones, w: Float, foot: Float, rows: Int, seed: Int, alpha: Float) {
    val r = kotlin.random.Random(seed)
    repeat(rows) { k ->
        val y = foot * (0.08f + 0.86f * (k + r.nextFloat() * 0.6f) / rows)
        val x = -20f + r.nextFloat() * w * 0.5f
        val len = w * (0.35f + r.nextFloat() * 0.4f)
        val points = List(31) { i ->
            val u = i / 30f
            Offset(x + len * u, y + sin(u * TAU * 1.4f + k) * 2.2f)
        }
        brush(points, 1.4f, t.waterLine, alpha = alpha * (0.6f + 0.4f * r.nextFloat()), phase = k.toFloat(), taper = 3f)
    }
}

/** A lake: the far shore and its hills at the top, reeds at either side, and wider water. */
private fun DrawScope.paintLake(t: Tones, w: Float, foot: Float) {
    drawRect(t.water(0xFFD3E4E5), size = Size(w, foot + 16f))
    wash(oval(w * 0.5f, foot * 0.45f, w * 0.6f, foot * 0.22f, n = 80, wob = 10f, p = 4f), t.water(0xFFE1EDED), 0.7f)
    wash(oval(w * 0.6f, foot * 0.75f, w * 0.45f, foot * 0.12f, n = 80, wob = 8f, p = 7f), t.water(0xFFC8DDDE), 0.6f)
    // The far shore: two ridges of hill, washed as ink is, and the water's edge under them.
    val top = foot * 0.13f
    val far = List(41) { i -> val u = i / 40f; Offset(-10f + (w + 20f) * u, top * 0.35f + wobble(u * TAU, 1.3f, 2f) * top * 0.3f) }
    wash(far + Offset(w + 10f, top) + Offset(-10f, top), t.water(0xFFB9CBCB), 0.8f)
    val near = List(41) { i -> val u = i / 40f; Offset(-10f + (w + 20f) * u, top * 0.65f + wobble(u * TAU, 2.2f, 5f) * top * 0.22f) }
    wash(near + Offset(w + 10f, top * 1.05f) + Offset(-10f, top * 1.05f), t.plant(0xFFAFC0A6), 0.75f)
    brush(near, 1.3f, t.line, alpha = 0.45f, taper = 6f)
    brush(List(31) { i -> Offset(-10f + (w + 20f) * i / 30f, top + wobble(i / 30f * TAU, 3f, 1f) * 1.5f) }, 1.5f, t.waterLine, alpha = 0.7f, taper = 6f)
    flowLines(t, w, foot, 7, 3, 0.4f)
    // Reeds at the sides, leaning a little, with their heads.
    val r = kotlin.random.Random(8)
    for (side in listOf(0f, 1f)) {
        repeat(13) {
            val x = if (side == 0f) r.nextFloat() * 34f else w - r.nextFloat() * 34f
            val y0 = foot * (0.3f + r.nextFloat() * 0.5f)
            val len = 40f + r.nextFloat() * 50f
            val lean = (if (side == 0f) 1f else -1f) * (6f + r.nextFloat() * 10f)
            brush(curve(Offset(x, y0), Offset(x + lean * 0.3f, y0 - len * 0.4f), Offset(x + lean * 0.7f, y0 - len * 0.75f), Offset(x + lean, y0 - len), 12), 1.6f, t.plant(0xFF8FA06E), taper = 3f)
            if (r.nextFloat() < 0.5f) wash(oval(x + lean, y0 - len - 5f, 2.4f, 6f, n = 14), t.plant(0xFF9C7D57), 0.9f)
        }
    }
}

/** A mountain stream: clear water over its stones, rocks along both sides, and the water going by. */
private fun DrawScope.paintStream(t: Tones, w: Float, foot: Float) {
    drawRect(t.water(0xFFD2E6E1), size = Size(w, foot + 16f))
    val r = kotlin.random.Random(5)
    // The bed, seen through the water.
    repeat(34) { i ->
        val x = r.nextFloat() * w
        val y = r.nextFloat() * foot
        val rx = 6f + r.nextFloat() * 16f
        val ry = rx * (0.55f + r.nextFloat() * 0.3f)
        val stone = oval(x, y, rx, ry, n = 24, wob = 1.2f, p = i.toFloat())
        wash(stone, t.water(0xFFBFD3CB), 0.6f)
        brush(stone, 1f, t.waterLine, closed = true, alpha = 0.3f, phase = i.toFloat(), breath = 4f)
    }
    flowLines(t, w, foot, 14, 9, 0.5f)
    // Rocks at either side, out of the water, with moss on them.
    for ((x, y, s) in listOf(Triple(-6f, foot * 0.18f, 34f), Triple(w + 4f, foot * 0.33f, 30f), Triple(-10f, foot * 0.58f, 40f), Triple(w + 8f, foot * 0.72f, 38f))) {
        val rock = oval(x, y, s, s * 0.78f, n = 40, wob = 3f, p = x + y)
        wash(oval(x + 4f, y + 6f, s, s * 0.78f, n = 30), t.leafShadow, 0.35f)
        wash(rock, t.clay(0xFFD8D1C4))
        inside(rock) {
            wash(oval(x - s * 0.2f, y - s * 0.3f, s * 0.7f, s * 0.4f, n = 24), t.clay(0xFFE7E1D6), 0.8f)
            wash(oval(x + s * 0.2f, y - s * 0.5f, s * 0.5f, s * 0.3f, n = 24, wob = 2f), t.plant(0xFFB9C69B), 0.75f)
        }
        brush(rock, 2f, t.line, closed = true, phase = y, breath = 6f)
        // White water where the stream meets it.
        brush(oval(x, y, s + 5f, s * 0.78f + 4f, 4.4f, 5.4f, 20), 1.4f, t.shine, alpha = 0.7f, taper = 5f)
    }
}

/** A great river: the far bank and its mountains, water broad and slow and a little yellow, going by. */
private fun DrawScope.paintRiver(t: Tones, w: Float, foot: Float) {
    drawRect(t.water(0xFFD9E1D2), size = Size(w, foot + 16f))
    wash(oval(w * 0.4f, foot * 0.55f, w * 0.7f, foot * 0.25f, n = 80, wob = 12f, p = 2f), t.water(0xFFE3E9DD), 0.7f)
    val top = foot * 0.16f
    // Mountains, far and pale, then nearer and greener, as a landscape is washed.
    val far = List(51) { i -> val u = i / 50f; Offset(-10f + (w + 20f) * u, top * 0.15f + (1f - kotlin.math.abs(sin(u * 3.3f + 0.4f))) * top * 0.45f) }
    wash(far + Offset(w + 10f, top) + Offset(-10f, top), t.water(0xFFC5CEC9), 0.85f)
    brush(far, 1.1f, t.line, alpha = 0.3f, taper = 8f)
    val near = List(51) { i -> val u = i / 50f; Offset(-10f + (w + 20f) * u, top * 0.55f + (1f - kotlin.math.abs(sin(u * 2.1f + 1.3f))) * top * 0.35f) }
    wash(near + Offset(w + 10f, top * 1.05f) + Offset(-10f, top * 1.05f), t.plant(0xFFA9B99C), 0.8f)
    brush(near, 1.4f, t.line, alpha = 0.45f, taper = 8f)
    brush(List(31) { i -> Offset(-10f + (w + 20f) * i / 30f, top + wobble(i / 30f * TAU, 2f, 3f) * 2f) }, 1.6f, t.waterLine, alpha = 0.7f, taper = 6f)
    flowLines(t, w, foot, 16, 13, 0.45f)
}

/** The sea: a band of sky at the top over the far line of the water, deeper water below, and its swell in long lines. */
private fun DrawScope.paintSea(t: Tones, w: Float, foot: Float) {
    drawRect(t.water(0xFFBFD6DA), size = Size(w, foot + 16f))
    // Low enough that the pond's bar never hides the horizon.
    val top = SEA_SKY.coerceAtMost(foot * 0.3f)
    // The sky over the far water, and the horizon drawn once with the brush.
    drawRect(t.water(0xFFE9F0EE), size = Size(w, top))
    wash(oval(w * 0.3f, top * 0.45f, w * 0.3f, top * 0.18f, n = 40, wob = 4f, p = 2f), t.shine, if (t.dark) 0.08f else 0.6f)
    brush(List(31) { i -> Offset(-10f + (w + 20f) * i / 30f, top + wobble(i / 30f * TAU, 1f, 1f) * 0.6f) }, 1.4f, t.line, alpha = 0.4f, taper = 8f)
    // Deeper further out, paler toward the shore where it shoals over sand.
    wash(oval(w * 0.5f, foot * 0.3f, w * 0.8f, foot * 0.16f, n = 80, wob = 10f, p = 3f), t.water(0xFFB2CCD2), 0.7f)
    wash(oval(w * 0.5f, foot * 0.95f, w * 0.75f, foot * 0.14f, n = 80, wob = 10f, p = 6f), t.water(0xFFD7E6DF), 0.8f)
    wash(oval(w * 0.3f, foot * 1.0f, w * 0.4f, foot * 0.06f, n = 60, wob = 6f, p = 9f), t.earth(0xFFEADFC4), 0.35f)
    // The swell: long low curves, nearer ones a little wider apart.
    val r = kotlin.random.Random(17)
    repeat(13) { k ->
        val y = top + 12f + (foot - top) * (k + r.nextFloat() * 0.5f) / 13f
        val x = -30f + r.nextFloat() * w * 0.4f
        val len = w * (0.45f + r.nextFloat() * 0.4f)
        val points = List(31) { i ->
            val u = i / 30f
            Offset(x + len * u, y - sin(u * PI.toFloat()) * (2.5f + k * 0.35f))
        }
        brush(points, 1.4f, t.waterLine, alpha = 0.55f * (0.6f + 0.4f * r.nextFloat()), phase = k.toFloat(), taper = 4f)
    }
    // Foam where the last wave runs up the sand.
    brush(List(41) { i -> val u = i / 40f; Offset(-10f + (w + 20f) * u, foot - 8f + wobble(u * TAU, 3f, 4f) * 3f) }, 2f, t.shine, alpha = 0.85f, taper = 6f)
}

/** The pond of the seven treasures: water clear as nothing, a bed of gold sand that glints, and lotuses of four colours. */
private fun DrawScope.paintJewel(t: Tones, w: Float, foot: Float) {
    drawRect(t.water(0xFFE4F0EC), size = Size(w, foot + 16f))
    drawRect(t.clay(0xFFEFDDA6), size = Size(w, foot + 16f), alpha = if (t.dark) 0.25f else 0.5f)
    // The bed in soft drifts, many and faint, laid one over another, so no one of them reads as a patch.
    val drift = kotlin.random.Random(19)
    repeat(9) { k ->
        val light = k % 2 == 0
        wash(
            oval(drift.nextFloat() * w, foot * (0.1f + 0.8f * drift.nextFloat()), w * (0.2f + 0.2f * drift.nextFloat()), foot * (0.05f + 0.05f * drift.nextFloat()), n = 60, wob = 7f, p = k.toFloat()),
            t.clay(if (light) 0xFFF6E9C0 else 0xFFE6CF8C),
            if (t.dark) 0.12f else if (light) 0.22f else 0.16f,
        )
    }
    val r = kotlin.random.Random(21)
    // The gold sand catching the light.
    repeat(300) {
        val x = r.nextFloat() * w
        val y = r.nextFloat() * foot
        // Gold stays gold at night and in the dark theme: these grains are not darkened with the rest.
        val gold = if (r.nextFloat() < 0.5f) androidx.compose.ui.graphics.Color(0xFFFFF1C4) else androidx.compose.ui.graphics.Color(0xFFE8C468)
        drawCircle(gold, 0.6f + r.nextFloat() * 1.1f, Offset(x, y), alpha = (0.5f + r.nextFloat() * 0.4f) * if (t.dark) 0.75f else 1f)
    }
    flowLines(t, w, foot, 6, 4, 0.3f)
}

/** Steps down to the 七寶池's water, in gold, silver and 琉璃, with a jewel at each corner. */
private fun DrawScope.paintSteps(t: Tones, w: Float, h: Float, foot: Float) {
    val bands = listOf(0xFFEBD597, 0xFFDDE0E2, 0xFFB7D0DC)
    val each = (h - foot) / 3f
    for ((k, c) in bands.withIndex()) {
        val y = foot + k * each
        val edge = List(31) { i -> val u = i / 30f; Offset(-8f + (w + 16f) * u, y + wobble(u * TAU, 2f, k + 1f) * 1.2f) }
        wash(edge + Offset(w + 8f, h + 8f) + Offset(-8f, h + 8f), t.clay(c))
        // The lip of each step catches the light, and its glaze a long slant of it.
        brush(edge.map { Offset(it.x, it.y + 3f) }, 2f, t.shine, alpha = 0.6f, taper = 8f)
        for (x0 in listOf(w * 0.28f, w * 0.7f)) {
            wash(listOf(Offset(x0, y + 5f), Offset(x0 + 26f, y + 5f), Offset(x0 + 10f, y + each - 3f), Offset(x0 - 16f, y + each - 3f)), androidx.compose.ui.graphics.Color.White, if (t.dark) 0.1f else 0.32f)
            wash(listOf(Offset(x0 + 32f, y + 5f), Offset(x0 + 38f, y + 5f), Offset(x0 + 22f, y + each - 3f), Offset(x0 + 16f, y + each - 3f)), androidx.compose.ui.graphics.Color.White, if (t.dark) 0.08f else 0.25f)
        }
        brush(edge, 2.1f, t.line, phase = k.toFloat(), taper = 8f)
        for (x in listOf(w * 0.06f, w * 0.94f)) {
            val gem = oval(x, y + each * 0.45f, 5f, 5f, n = 16)
            wash(gem, t.clay(listOf(0xFFD98C7A, 0xFF8FB5CC, 0xFF9BC59F)[k]))
            drawCircle(androidx.compose.ui.graphics.Color.White, 1.6f, Offset(x - 1.6f, y + each * 0.45f - 1.8f), alpha = 0.8f)
            brush(gem, 1f, t.line, closed = true, alpha = 0.8f)
        }
    }
    val r = PondStage.PAIL_RADIUS
    wash(oval(w / 2f + 5f, foot + PondStage.PAIL_DROP + 8f, r + 3f, r + 1f, n = 50), t.footShadowNear, 0.3f)
    wash(oval(w * 0.17f + 3f, foot + PondStage.PAIL_DROP + 12f, PondStage.JAR_RADIUS + 2f, PondStage.JAR_RADIUS, n = 30), t.footShadowNear, 0.28f)
}

/** How deep the sea's sky is: below the pond's bar, so the horizon is seen. */
private const val SEA_SKY = 118f

/**
 * A flat stone standing out of the water, from above: its shadow on the water, its warm grey back lit from the
 * light's side, a little moss, the wet dark at its foot, and the brush's line round it.
 */
private fun DrawScope.paintStone(t: Tones, rx: Float, ry: Float) {
    // A stone standing out of the water, as it is: its shadow in the water, lit from the upper left, darker and wet where
    // the water laps it, a little moss on its shaded side, and no line drawn round it.
    wash(oval(5f, 7f, rx + 3f, ry + 2.5f, n = 40, wob = 1.5f, p = 2f), t.leafShadow, 0.4f)
    val rock = oval(0f, 0f, rx, ry, n = 48, wob = 2.2f, p = 5f)
    val path = pathOf(rock)
    drawPath(
        path,
        Brush.radialGradient(
            0f to t.clay(0xFFE4DED3),
            0.55f to t.clay(0xFFC4BCAE),
            1f to t.clay(0xFF8F877A),
            center = Offset(-rx * 0.35f, -ry * 0.4f), radius = max(rx, ry) * 1.35f,
        ),
    )
    clipPath(path) {
        wash(oval(rx * 0.45f, ry * 0.35f, rx * 0.4f, ry * 0.3f, n = 24, wob = 1.5f, p = 4f), t.plant(0xFF93A779), 0.45f)
        // Wet at the foot, where the water reaches.
        drawPath(path, t.clay(0xFF6F685D), 0.35f, style = Stroke(5f, join = StrokeJoin.Round))
    }
    // Where the water laps at it.
    brush(oval(0f, 0f, rx + 3.5f, ry + 3f, 0.3f, 2.9f, 24), 1.3f, t.shine, alpha = 0.6f, taper = 5f)
}

/**
 * A small wooden boat moored at the water's edge, seen from above as the water is, its middle at its waterline at the
 * origin: its bow out over the water to the upper left, its square stern to the bank, tied by a rope to a stake there.
 * Lit from the upper left, its shadow in the water, a line of light where the water laps it, and no line drawn round it.
 */
private fun DrawScope.paintBoat(t: Tones) {
    val stake = Offset(41f, 27f)
    // The stake's shadow on the bank and the boat's in the water.
    wash(oval(stake.x + 2f, stake.y + 2f, 5f, 2.2f, n = 16), t.shadow, 0.25f)
    rotate(BOAT_TURN, Offset.Zero) {
        val hull = boatHull(1f, 1f)
        wash(hull.map { Offset(it.x + 3f, it.y + 5f) }, t.leafShadow, 0.38f)
        val path = pathOf(hull)
        drawPath(
            path,
            Brush.linearGradient(
                0f to t.clay(0xFFB07C49), 0.55f to t.clay(0xFF8A5C34), 1f to t.clay(0xFF5E3D22),
                start = Offset(0f, -11f), end = Offset(0f, 11f),
            ),
        )
        // The floor inside the gunwale: paler planks running bow to stern, the seams between them.
        val floor = boatHull(0.86f, 0.66f)
        val inner = pathOf(floor)
        drawPath(
            inner,
            Brush.linearGradient(
                0f to t.clay(0xFF9A6C40), 0.5f to t.clay(0xFFC69A66), 1f to t.clay(0xFFB88B58),
                start = Offset(0f, -8f), end = Offset(0f, 8f),
            ),
        )
        clipPath(inner) {
            for (k in -2..2) brush(List(9) { i -> Offset(-30f + i * 7.5f, k * 2.6f + sin(i * 0.7f + k) * 0.25f) }, 0.5f, t.clay(0xFF6F4A2A), alpha = 0.35f, taper = 6f)
            // The gunwale's shadow falling on the floor below its lit side.
            drawPath(inner, t.clay(0xFF4E321C), 0.3f, style = Stroke(3.2f, join = StrokeJoin.Round))
        }
        // Two thwarts across, the light along their tops.
        for (x in floatArrayOf(-9f, 13f)) {
            val hw = boatHalf(x) * 0.7f
            drawRect(t.clay(0xFF7C522E), Offset(x - 2.2f, -hw), Size(4.4f, hw * 2f))
            drawLine(t.clay(0xFFD8B07C), Offset(x - 1.6f, -hw), Offset(x - 1.6f, hw), 0.9f, alpha = 0.8f)
        }
        // The gunwale lit on the upper side, and the water's light where it laps the hull.
        brush(hull.take(hull.size / 2 + 1), 0.9f, t.clay(0xFFE2C394), alpha = 0.7f, taper = 8f)
        brush(boatHull(1.08f, 1.25f).drop(hull.size / 2), 1.1f, t.shine, alpha = 0.55f, taper = 8f)
    }
    // The rope from the stern, slack, down to the stake on the bank.
    val stern = Offset(30f * cos(BOAT_TURN * PI.toFloat() / 180f), 30f * sin(BOAT_TURN * PI.toFloat() / 180f))
    val end = stake + Offset(0f, -4f)
    val rope = curve(stern, Offset(stern.x + 2f, stern.y + 9f), Offset(end.x - 6f, end.y + 2f), end, n = 14)
    brush(rope, 1.1f, t.clay(0xFF8E7656), taper = 6f)
    // The stake: a short round post, its cut top paler.
    drawRect(Brush.horizontalGradient(listOf(t.clay(0xFFA27A4E), t.clay(0xFF6E4C2C)), startX = stake.x - 2.6f, endX = stake.x + 2.6f), Offset(stake.x - 2.6f, stake.y - 6f), Size(5.2f, 8f))
    drawOval(t.clay(0xFFD4B486), Offset(stake.x - 2.6f, stake.y - 7.4f), Size(5.2f, 2.8f))
}

/** The hull's outline, bow (pointed) at the left, stern (square) at the right; [long] and [wide] scale it. */
private fun boatHull(long: Float, wide: Float): List<Offset> {
    val n = 24
    val top = List(n + 1) { i -> val x = (-32f + 64f * i / n) * long; Offset(x, -boatHalf(x / long) * wide) }
    return top + top.reversed().map { Offset(it.x, -it.y) }
}

/** Half the hull's width at [x] along it: nothing at the bow's point, widest a little aft, a square stern. */
private fun boatHalf(x: Float): Float {
    val u = ((x + 32f) / 64f).coerceIn(0f, 1f)
    return if (u < 0.55f) 11f * (1f - ((0.55f - u) / 0.55f).pow(2f)) else 11f * (1f - 0.55f * ((u - 0.55f) / 0.45f).pow(3f))
}

private const val BOAT_TURN = 12f

/**
 * The market's stall standing on the bank, its feet at the origin: [pictureMarket], the stall the map shows by the
 * first water, drawn larger, with its shadow under it.
 */
private fun DrawScope.paintBankStall(t: Tones, night: Boolean) {
    wash(oval(2f, 1f, 30f, 4.5f, n = 30), t.shadow, 0.2f)
    scale(PondArt.STALL_SCALE, PondArt.STALL_SCALE, Offset.Zero) {
        translate(-24f, -43f) { pictureMarket(t, true, night = night) }
    }
}
