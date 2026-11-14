package org.foyue.lotus.feature.listen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.ui.theme.LocalDarkTheme
import org.foyue.lotus.ui.theme.LocalLotusColors
import org.foyue.lotus.ui.theme.LotusColors
import org.foyue.lotus.ui.theme.ReadingFont
import org.foyue.lotus.ui.theme.scheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/*
 * 聽's looks. 敦煌 is the tab as the murals are seen in a museum's daily card: warm paper with the faint clouds
 * and cracks of a cave's wall, ink-brown words in a serif, the colours of the mineral pigments for the few
 * marks that are not words, and the cave's own dark at night. 素白 is the app's white as everywhere else. The
 * look is chosen once from the tab's bar and kept (`Settings.listenLook`); its key never changes.
 */
enum class ListenLook(val key: String) {
    Plain("plain"),
    Dunhuang("dunhuang"),
    ;

    companion object {
        /** 素白, as the rest of the app, until the user chooses otherwise; a key not known reads as it too. */
        fun of(key: String?): ListenLook = entries.firstOrNull { it.key == key } ?: Plain
    }
}

/** What a look gives the pages beyond the app's colours: its face for titles, its pigments, whether it paints a wall. */
internal class ListenStyle(
    val look: ListenLook,
    /** Titles and captions: a serif, as a museum's card is set, or the app's own. */
    val face: FontFamily?,
    /** 赭石, for captions and the small marks of the page. */
    val ochre: Color,
    /** 土紅, for a ring or a seal. */
    val red: Color,
    /** The ring round a painting on the wall. */
    val mount: Color,
    /** The wall itself is painted, rather than a plain ground. */
    val wall: Boolean,
)

internal val LocalListenStyle = staticCompositionLocalOf {
    ListenStyle(ListenLook.Plain, null, Color(0xFF8A5226), Color(0xFFA8432E), Color(0xFFE6E0D6), false)
}

private val DunhuangLight = LotusColors(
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
)

/** The cave at night: its dark is the warm brown of an unlit wall, not black. */
private val DunhuangDark = LotusColors(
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
)

/** The look the user chose for 聽, as kept in settings. */
@Composable
internal fun rememberListenLook(): ListenLook {
    val settings = LocalAppContainer.current.settings
    val key by settings.listenLook.collectAsStateWithLifecycle(initialValue = ListenLook.Plain.key)
    return ListenLook.of(key)
}

/** [content] in 聽's look: under 敦煌 its paper, ink and pigments stand in for the app's white and grey. */
@Composable
internal fun ListenThemed(content: @Composable () -> Unit) {
    val look = rememberListenLook()
    val dark = LocalDarkTheme.current
    if (look == ListenLook.Plain) {
        val plain = LocalListenStyle.current
        CompositionLocalProvider(LocalListenStyle provides plain, content = content)
        return
    }
    val colors = if (dark) DunhuangDark else DunhuangLight
    val style = ListenStyle(
        look = look,
        face = ReadingFont,
        ochre = if (dark) Color(0xFFD39A6A) else Color(0xFF8A5226),
        red = if (dark) Color(0xFFD9826B) else Color(0xFFA8432E),
        mount = if (dark) Color(0xFF5A4636) else Color(0xFFCDB89A),
        wall = true,
    )
    val base = scheme(colors, dark)
    val machine = if (dark) Color(0xFF30271F) else Color(0xFFFBF6EC)
    val colorScheme = base.copy(
        surfaceContainerHigh = machine,
        surfaceContainerLowest = colors.quiet,
        surfaceContainerLow = colors.quiet,
        surfaceContainer = colors.accentSoft,
        surfaceContainerHighest = colors.accentSoft,
    )
    CompositionLocalProvider(LocalLotusColors provides colors, LocalListenStyle provides style) {
        MaterialTheme(colorScheme = colorScheme, typography = MaterialTheme.typography) {
            CompositionLocalProvider(LocalContentColor provides colors.ink, content = content)
        }
    }
}

/** The page's ground: under 敦煌 the painted wall, filling what holds it; otherwise the plain ground. */
@Composable
internal fun ListenWall(modifier: Modifier = Modifier) {
    val style = LocalListenStyle.current
    val ground = MaterialTheme.colorScheme.background
    if (!style.wall) {
        Canvas(modifier.fillMaxSize()) { drawRect(ground) }
        return
    }
    val dark = LocalDarkTheme.current
    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val w = with(density) { maxWidth.roundToPx() }
        val h = with(density) { maxHeight.roundToPx() }
        if (w <= 0 || h <= 0) return@BoxWithConstraints
        val image = remember(w, h, dark) { WallImages.wall(w, h, dark, density.density) }
        Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** A page's content over its wall. */
@Composable
internal fun OnWall(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier) {
        ListenWall()
        content()
    }
}

/** Walls already painted, by size and light; a wall is painted once. */
private object WallImages {
    private var kept: Pair<String, ImageBitmap>? = null

    fun wall(w: Int, h: Int, dark: Boolean, dp: Float): ImageBitmap {
        val key = "$w/$h/$dark"
        kept?.takeIf { it.first == key }?.let { return it.second }
        val image = ImageBitmap(w, h)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(w.toFloat(), h.toFloat())) {
            paintWall(dark, dp)
        }
        kept = key to image
        return image
    }
}

/**
 * A cave's wall as the paper of a museum's card: a warm ground, mottled as old plaster is, a few hair cracks, the
 * fibres of the paper, and two of the murals' rolling clouds (卷雲) so faint they are only felt. Always the same,
 * from one seed, so a page never changes its wall.
 */
internal fun DrawScope.paintWall(dark: Boolean, dp: Float) {
    val r = Random(1305)
    val base = if (dark) Color(0xFF221B16) else Color(0xFFF3EADB)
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
 * 聯珠紋: a row of small beads between two hairlines, as the murals edge a panel, drawn across [width] px. It stands
 * between the kinds on the wall in place of a gap.
 */
internal fun DrawScope.beadRule(color: Color, dp: Float) {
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

/** The painting's own name, for its caption: what each label shows, in our words. Not a cave's: these are our paintings. */
internal fun paintingName(label: Label): String = when (label) {
    Label.Pond -> "七寶池"
    Label.Trees -> "七重行樹"
    Label.Music -> "天樂"
    Label.Flowers -> "天雨曼陀羅華"
    Label.Bridge -> "福田橋"
    Label.Tower -> "寶樓閣"
    Label.Scrolls -> "經卷"
    Label.Incense -> "香光莊嚴"
    Label.Birds -> "眾鳥和鳴"
    Label.Mala -> "念珠"
    Label.Sunset -> "日想觀"
    Label.Lamps -> "四十八願燈"
    Label.Basket -> "衣裓盛華"
    Label.Elephant -> "白象"
    Label.Buds -> "三蓮"
    Label.Seeds -> "蓮房"
    Label.Boat -> "發願舟"
    Label.Path -> "西歸路"
    Label.Letter -> "一函"
    Label.Lamp -> "一燈"
}

internal val BEAD_RULE_HEIGHT = 12.dp
