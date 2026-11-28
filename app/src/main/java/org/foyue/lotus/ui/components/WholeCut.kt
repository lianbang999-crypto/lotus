package org.foyue.lotus.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult

/**
 * Where one line too long for its place stops: after its last whole character, never through one, as a
 * printed calendar's narrow column ends a word it cannot hold. A `Text` with `softWrap = false` and
 * `TextOverflow.Clip` gives [measure] its layout and draws through [wholeCut]; only drawing reads it.
 */
class WholeCut {
    private val right = mutableFloatStateOf(Float.POSITIVE_INFINITY)

    /** Where to stop drawing, in the text's own pixels; infinity when the line fits. */
    val at: Float get() = right.floatValue

    fun measure(layout: TextLayoutResult) {
        right.floatValue = lastWholeRight(layout)
    }
}

@Composable
fun rememberWholeCut(): WholeCut = remember { WholeCut() }

/** Draws what is under it only up to [cut]'s last whole character; the rest of the place is left as it was. */
fun Modifier.wholeCut(cut: WholeCut): Modifier = drawWithContent {
    val at = cut.at
    if (at >= size.width) drawContent() else clipRect(right = at) { this@drawWithContent.drawContent() }
}

/**
 * The right edge of the last character on the first line that fits whole within the layout's width,
 * or infinity when nothing overflows. A pair of UTF-16 units is one character, and is kept or left whole.
 */
internal fun lastWholeRight(layout: TextLayoutResult): Float {
    if (!layout.hasVisualOverflow) return Float.POSITIVE_INFINITY
    val width = layout.size.width + 0.5f
    val text = layout.layoutInput.text.text
    val lineEnd = layout.getLineEnd(0, visibleEnd = false)
    var cut = 0f
    var i = 0
    while (i < lineEnd) {
        val next = if (Character.isHighSurrogate(text[i]) && i + 1 < text.length) i + 2 else i + 1
        val box = layout.getBoundingBox(i)
        if (box.right > width) break
        if (box.right > cut) cut = box.right
        i = next
    }
    return cut
}
