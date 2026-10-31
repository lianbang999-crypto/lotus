package org.foyue.lotus.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.LocalDarkTheme
import org.foyue.lotus.ui.theme.Lotus

/**
 * The tab bar's marks, drawn as Lifebear draws its stickers: a thin dark-brown line, one or two
 * soft bright colours laid flat inside, a lot of air, no white cut edge, no shadow, no gradient.
 * The chosen tab wears its colours; the others are the same drawing in a quiet grey line.
 */
@Composable
fun TabSticker(tab: Tab, on: Boolean, size: Dp = 28.dp) {
    val parts = remember(tab) { stickerOf(tab).map { (d, fill) -> PathParser().parsePathString(d).toPath() to fill } }
    val line = when {
        !on -> Lotus.colors.iconFaint
        LocalDarkTheme.current -> OUTLINE_DARK
        else -> OUTLINE
    }
    Canvas(Modifier.size(size)) {
        scale(this.size.width / GRID, this.size.height / GRID, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            val stroke = Stroke(width = LINE, cap = StrokeCap.Round, join = StrokeJoin.Round)
            if (on) parts.forEach { (p, fill) -> if (fill != null) drawPath(p, fill, style = Fill) }
            parts.forEach { (p, _) -> drawPath(p, line, style = stroke) }
        }
    }
}

private const val GRID = 24f
private const val LINE = 1.2f

/** Lifebear's dark brown, and a warm cream for it on a dark ground. */
private val OUTLINE = Color(0xFF5B4636)
private val OUTLINE_DARK = Color(0xFFD9C3A5)

private val PINK = Color(0xFFF7B9C4)
private val LEAF = Color(0xFFB5DBA0)
private val AMBER = Color(0xFFF6D27E)
private val CORAL = Color(0xFFF4A391)
private val SKY = Color(0xFFAED6F1)
private val CREAM = Color(0xFFFFF0CF)

private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

/** Each mark as paths (24 grid), each with its fill or none; drawn in order, lines over fills. */
private fun stickerOf(tab: Tab): List<Pair<String, Color?>> = when (tab) {
    // 蓮寶: a pink speech bubble, three small dots of talk in it.
    Tab.Home -> listOf(
        "M5 5h14a2.5 2.5 0 0 1 2.5 2.5v8a2.5 2.5 0 0 1-2.5 2.5h-8l-4 3v-3h-2a2.5 2.5 0 0 1-2.5-2.5v-8a2.5 2.5 0 0 1 2.5-2.5z" to PINK,
    ) + listOf(8f, 12f, 16f).map { x -> circle(x, 11.5f, 0.45f) to null }
    // 功課: 念珠 in a full round, amber beads and one coral bead at its foot.
    Tab.Nianfo -> (0 until 12).map { k ->
        val a = Math.toRadians(90.0 + 30.0 * k)
        val x = (12 + 7.4 * Math.cos(a)).toFloat()
        val y = (12 + 7.4 * Math.sin(a)).toFloat()
        circle(x, y, if (k == 0) 1.9f else 1.5f) to if (k == 0) CORAL else AMBER
    }
    // 手帳: a calendar page, its coral head and two rings, today marked in sky blue.
    Tab.Journal -> listOf(
        "M5 6h14a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2h-14a2 2 0 0 1-2-2v-11a2 2 0 0 1 2-2z" to CREAM,
        "M3 10.5v-2.5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v2.5z" to CORAL,
        circle(12f, 15.5f, 2f) to SKY,
        "M8 3.8v4M16 3.8v4" to null,
    )
    // 閱讀: a closed book, a green cover with a cream label, its cream pages at the foot.
    Tab.Read -> listOf(
        "M7 3.5h12v14h-12a2 2 0 0 0-2 2v-14a2 2 0 0 1 2-2z" to LEAF,
        "M5 19.5a2 2 0 0 1 2-2h12v4h-12a2 2 0 0 1-2-2z" to CREAM,
        "M9.5 7h6v3h-6z" to CREAM,
    )
}
