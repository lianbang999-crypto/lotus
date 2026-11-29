package org.foyue.lotus.ui.theme

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/*
 * The app's looks, chosen once in 設定 › 顯示 (`Settings.appLook`; keys never renamed). 素白 is the white and grey the
 * app was made in, and the default. 敦煌 is the whole app as the murals are seen on a museum's card: warm paper with
 * the faint clouds and cracks of a cave's wall where a page shows its ground, ink-brown words, headings in a serif,
 * and the cave's own warm dark at night. Colour stays the user's (categories) and 蓮寶's, as in 素白.
 */
enum class AppLook(val key: String) {
    Plain("plain"),
    Dunhuang("dunhuang"),
    ;

    companion object {
        /** 素白 until the user chooses otherwise; a key not known reads as it too. */
        fun of(key: String?): AppLook = entries.firstOrNull { it.key == key } ?: Plain
    }
}

val LocalLook = staticCompositionLocalOf { AppLook.Plain }

internal val DunhuangLight = LotusColors(
    paper = Color(0xFFF3EADB),
    ink = Color(0xFF2E241C),
    inkSoft = Color(0xFF54443A),
    // 4.9:1 on the paper.
    inkFaint = Color(0xFF766150),
    // 3.4:1 on the paper.
    iconFaint = Color(0xFF8F7B66),
    hairline = Color(0xFFE0D2BC),
    accent = Color(0xFF2E241C),
    accentSoft = Color(0xFFE8DCC7),
    quiet = Color(0xFFEEE3D2),
    ground = Color(0xFFF3EADB),
    lotus = Color(0xFFA64B55),
    lotusSoft = Color(0xFFF3E1DC),
    gold = Color(0xFF8A6825),
    transInk = Color(0xFF6E5F4E),
    good = Color(0xFF3F7A55),
    fault = Color(0xFFB0492F),
    sunday = Color(0xFFB5485A),
    saturday = Color(0xFF3B6E96),
    holiday = Color(0xFFA64B55),
)

/** The cave at night: its dark is the warm brown of an unlit wall, not black. */
internal val DunhuangDark = LotusColors(
    paper = Color(0xFF221B16),
    ink = Color(0xFFEFE4D2),
    inkSoft = Color(0xFFCDBDA6),
    inkFaint = Color(0xFFA8937B),
    iconFaint = Color(0xFF8A7966),
    hairline = Color(0xFF3A3029),
    accent = Color(0xFFEFE4D2),
    accentSoft = Color(0xFF34291F),
    quiet = Color(0xFF2A221C),
    ground = Color(0xFF221B16),
    lotus = Color(0xFFE08A92),
    lotusSoft = Color(0xFF3A2A2B),
    gold = Color(0xFFD1A55B),
    transInk = Color(0xFFC9B9A4),
    good = Color(0xFF86B592),
    fault = Color(0xFFE07A5F),
    sunday = Color(0xFFEBA3A9),
    saturday = Color(0xFF8FB6D6),
    holiday = Color(0xFF9E4651),
)

/** 赭石, for captions and the small marks of a page under 敦煌. */
val Ochre: Color @Composable get() = if (LocalDarkTheme.current) Color(0xFFD39A6A) else Color(0xFF8A5226)

/**
 * A page's ground: [color] as ever, or under 敦煌 the painted wall, filling what it is drawn behind. A wall is
 * painted once for each size and kept, so a page never changes its wall and drawing it again costs nothing.
 */
@Composable
fun Modifier.ground(color: Color): Modifier {
    if (LocalLook.current != AppLook.Dunhuang) return background(color)
    val dark = LocalDarkTheme.current
    val dp = LocalDensity.current.density
    return drawWithCache {
        val w = size.width.toInt()
        val h = size.height.toInt()
        if (w <= 0 || h <= 0) return@drawWithCache onDrawBehind { drawRect(color) }
        val image = Walls.wall(w, h, dark, dp)
        onDrawBehind { drawImage(image) }
    }
}

/** Walls already painted, by size and light: the few a run needs (the page, the conversation, the panel), kept. */
internal object Walls {
    private val kept = LinkedHashMap<String, ImageBitmap>()

    @Synchronized
    fun wall(w: Int, h: Int, dark: Boolean, dp: Float): ImageBitmap {
        val key = "$w/$h/$dark"
        kept[key]?.let { return it }
        val image = ImageBitmap(w, h)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(w.toFloat(), h.toFloat())) {
            paintWall(dark, dp)
        }
        kept[key] = image
        while (kept.size > KEEP) kept.remove(kept.keys.first())
        return image
    }

    private const val KEEP = 6
}

/**
 * A cave's wall as the paper of a museum's card: a warm ground, mottled as old plaster is, a few hair cracks, the
 * fibres of the paper, and two of the murals' rolling clouds (卷雲) so faint they are only felt. Always the same,
 * from one seed, so a page never changes its wall.
 */
fun DrawScope.paintWall(dark: Boolean, dp: Float) {
    val r = Random(1305)
    val base = if (dark) DunhuangDark.paper else DunhuangLight.paper
    val shade = if (dark) Color(0xFF000000) else Color(0xFF9C7A52)
    val light = if (dark) Color(0xFF5A4636) else Color(0xFFFFFBF2)
    val line = if (dark) Color(0xFFB08A62) else Color(0xFF9A6A3E)
    drawRect(base)
    val w = size.width
    val h = size.height
    // Mottling: broad soft patches, darker and lighter, as plaster dries unevenly.
    repeat(46) {
        val c = Offset(r.nextFloat() * w, r.nextFloat() * h)
        val rad = (60 + r.nextFloat() * 220) * dp
        val tone = if (r.nextBoolean()) shade else light
        val a = if (dark) 0.06f + r.nextFloat() * 0.08f else 0.03f + r.nextFloat() * 0.05f
        drawCircle(Brush.radialGradient(listOf(tone.copy(alpha = a), tone.copy(alpha = 0f)), c, rad), rad, c)
    }
    // The paper's fibres.
    repeat((w * h / (dp * dp * 260)).toInt().coerceAtMost(2400)) {
        val p = Offset(r.nextFloat() * w, r.nextFloat() * h)
        val a = r.nextFloat() * PI.toFloat()
        val len = (3 + r.nextFloat() * 9) * dp
        drawLine(
            line.copy(alpha = if (dark) 0.07f else 0.06f),
            p,
            p + Offset(cos(a), sin(a)) * len,
            strokeWidth = 0.6f * dp,
            cap = StrokeCap.Round,
        )
    }
    // A few hair cracks, wandering.
    repeat(5) {
        var p = Offset(r.nextFloat() * w, r.nextFloat() * h)
        var a = r.nextFloat() * 2 * PI.toFloat()
        val path = Path().apply { moveTo(p.x, p.y) }
        repeat(14 + r.nextInt(14)) {
            a += (r.nextFloat() - 0.5f) * 1.1f
            p += Offset(cos(a), sin(a)) * ((6 + r.nextFloat() * 10) * dp)
            path.lineTo(p.x, p.y)
        }
        drawPath(path, shade.copy(alpha = if (dark) 0.35f else 0.12f), style = Stroke(0.7f * dp))
    }
    // Two rolling clouds, at the foot left and the head right, mostly off the page.
    val cloud = line.copy(alpha = if (dark) 0.2f else 0.16f)
    rollingCloud(Offset(w * 0.08f, h * 0.9f), 64 * dp, cloud, dp)
    rollingCloud(Offset(w * 1.02f, h * 0.2f), 52 * dp, cloud, dp, mirrored = true)
}

/** One 卷雲: a curl, a smaller curl beside it, and a long tail drawn out behind, in a single line. */
private fun DrawScope.rollingCloud(at: Offset, s: Float, color: Color, dp: Float, mirrored: Boolean = false) {
    val flip = if (mirrored) -1f else 1f
    fun spiral(c: Offset, size: Float, turns: Float, start: Float): Path = Path().apply {
        val steps = 90
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val a = start + t * turns * 2 * PI.toFloat()
            val rad = size * (1f - 0.82f * t)
            val p = c + Offset(flip * cos(a) * rad, sin(a) * rad)
            if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
    }
    val stroke = Stroke(1.3f * dp, cap = StrokeCap.Round)
    drawPath(spiral(at, s, 1.25f, PI.toFloat()), color, style = stroke)
    drawPath(spiral(at + Offset(flip * s * 1.55f, s * 0.25f), s * 0.62f, 1.1f, PI.toFloat() * 1.2f), color, style = stroke)
    drawPath(spiral(at + Offset(-flip * s * 0.95f, s * 0.42f), s * 0.42f, 1f, 0f), color, style = stroke)
    // The tail: two long waves drawn out behind.
    for (k in 0..1) {
        val tail = Path().apply {
            val y0 = at.y + s * (0.95f + 0.22f * k)
            moveTo(at.x - flip * s * 0.4f, y0)
            cubicTo(
                at.x + flip * s * 1.2f, y0 + s * 0.25f,
                at.x + flip * s * 2.6f, y0 - s * 0.2f,
                at.x + flip * s * (4.2f + k), y0 + s * 0.1f,
            )
        }
        drawPath(tail, color, style = stroke)
    }
}

/**
 * 聯珠紋: a row of small beads between two hairlines, as the murals edge a panel, drawn across the width. It stands
 * between parts of a page in place of a gap.
 */
fun DrawScope.beadRule(color: Color, dp: Float) {
    val y = size.height / 2
    val bead = 1.6f * dp
    val gap = 7f * dp
    drawLine(color.copy(alpha = color.alpha * 0.6f), Offset(0f, y - 4 * dp), Offset(size.width, y - 4 * dp), strokeWidth = 0.6f * dp)
    drawLine(color.copy(alpha = color.alpha * 0.6f), Offset(0f, y + 4 * dp), Offset(size.width, y + 4 * dp), strokeWidth = 0.6f * dp)
    var x = gap / 2
    while (x < size.width) {
        drawCircle(color, bead, Offset(x, y))
        x += gap
    }
}
