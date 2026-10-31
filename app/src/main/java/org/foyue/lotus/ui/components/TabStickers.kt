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
private const val LINE = 1.4f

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
    // 蓮寶: a pink lotus sitting on a round green pad.
    Tab.Home -> listOf(
        "M4.5 19.2c0-1.2 3.4-2 7.5-2s7.5 .8 7.5 2s-3.4 2-7.5 2s-7.5-.8-7.5-2z" to LEAF,
        "M12 17.6c-4 0-7-2.9-7.6-7.6c2.9 .2 5.2 1.5 6.5 3.6c-1.1-3.2-.5-6.8 1.1-9" +
            "c1.6 2.2 2.2 5.8 1.1 9c1.3-2.1 3.6-3.4 6.5-3.6c-.6 4.7-3.6 7.6-7.6 7.6z" to PINK,
    )
    // 功課: 念珠, amber beads in a round, a coral guru bead closing it, and its tassel.
    Tab.Nianfo -> listOf(
        12f to 3.6f, 15.6f to 4.9f, 17.5f to 8.2f, 16.8f to 11.9f, 13.9f to 14.3f,
        10.1f to 14.3f, 7.2f to 11.9f, 6.5f to 8.2f, 8.4f to 4.9f,
    ).map { (x, y) -> circle(x, y, 1.55f) to AMBER } + listOf(
        circle(12f, 17f, 1.7f) to CORAL,
        "M12 18.7v2.3M10.8 21h2.4" to null,
    )
    // 手帳: a sky-blue notebook, its spine, a coral ribbon marking the day.
    Tab.Journal -> listOf(
        "M6.5 3.8h10.5a2 2 0 0 1 2 2v12.4a2 2 0 0 1-2 2h-10.5a1.5 1.5 0 0 1-1.5-1.5v-13.4a1.5 1.5 0 0 1 1.5-1.5z" to SKY,
        "M14.2 3.8v6l1.4-1.1l1.4 1.1v-6z" to CORAL,
        "M8.6 3.8v16.4" to null,
    )
    // 閱讀: an open book of cream pages, a small green leaf laid on the right page.
    Tab.Read -> listOf(
        "M3 6.2a9 9 0 0 1 9 0a9 9 0 0 1 9 0v12.6a9 9 0 0 0-9 0a9 9 0 0 0-9 0z" to CREAM,
        "M12 6.2v12.6" to null,
        "M14.6 14.6c.2-2.6 1.8-4.3 4.2-4.6c-.1 2.5-1.7 4.3-4.2 4.6z" to LEAF,
        "M14.6 14.6l2.2-2.4" to null,
    )
}
