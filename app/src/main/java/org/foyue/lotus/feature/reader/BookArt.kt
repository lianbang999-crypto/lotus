package org.foyue.lotus.feature.reader

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import org.foyue.lotus.R
import org.foyue.lotus.ui.theme.LocalDarkTheme
import org.foyue.lotus.ui.theme.ReadingFont

/** The drawn books' shape, and their blank title slip, as fractions of the picture (tools/art/Books.java). */
internal const val COVER_RATIO = 0.674f
private const val SLIP_LEFT = 0.058f
private const val SLIP_TOP = 0.050f
private const val SLIP_WIDTH = 0.374f
private const val SLIP_HEIGHT = 0.658f

/** The slip stays pale in dark mode too, so its words are the drawing's own brown in both. */
private val SlipInk = Color(0xFF3F2C1C)

/** A thread-bound book, a colour to a set: a set stands together on the shelf as a real one does. */
@DrawableRes
fun coverOf(collectionId: String): Int = when (collectionId) {
    "wenchao" -> R.drawable.book_blue
    "jing" -> R.drawable.book_ochre
    "daan" -> R.drawable.book_sage
    // The collection books of the reader's own are kept in.
    "mine" -> R.drawable.book_cream
    else -> R.drawable.book_rose
}

/**
 * A title as it is written down a slip, a cell to a character: one column for each part of it
 * ("增廣文鈔 · 上冊", "淨土五經（校訂本）"), a part too long for the slip in two, and no marks
 * between words, which do not stand in a vertical line. A title with more parts than the slip
 * has room for runs on through its columns, so nothing of it is lost until it would be too
 * small to read; then it ends in a mark. Columns are in reading order, right to left when drawn.
 */
internal fun slipColumns(title: String): List<List<String>> {
    val parts = title.split('（', '）', '(', ')', '·', '・', ' ', '　', '：', ':')
        .map { part -> part.filter(Char::isLetterOrDigit).map(Char::toString) }
        .filter { it.isNotEmpty() }
    val columns = parts.flatMap { if (it.size <= SLIP_CELLS) listOf(it) else it.chunked((it.size + 1) / 2) }
    if (columns.size <= SLIP_COLUMNS) return columns
    val all = parts.flatten()
    val kept = if (all.size <= SLIP_MOST) all else all.take(SLIP_MOST - 1) + "⋯"
    return kept.chunked((kept.size + SLIP_COLUMNS - 1) / SLIP_COLUMNS)
}

private const val SLIP_CELLS = 7
private const val SLIP_COLUMNS = 3
private const val SLIP_MOST = 24

/**
 * The same book with nothing on its slip, too small to hold words: what a book agent shows for a
 * face. A picture to TalkBack as the cover is; the agent's name is said beside it.
 */
@Composable
fun BookMark(collectionId: String, modifier: Modifier = Modifier) {
    val dim = if (LocalDarkTheme.current) ColorFilter.tint(Color(0xFFC4C4C4), BlendMode.Modulate) else null
    Image(painterResource(coverOf(collectionId)), null, modifier.aspectRatio(COVER_RATIO), contentScale = ContentScale.FillBounds, colorFilter = dim)
}

/**
 * A book as it stands on the shelf, its name brushed down the slip in the reading face. A
 * picture to TalkBack: whoever holds it says the title. It scales with the width given, so
 * a larger system font means larger books and fewer to a shelf.
 */
@Composable
fun BookCover(collectionId: String, title: String, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val columns = remember(title) { slipColumns(title) }
    Box(modifier.aspectRatio(COVER_RATIO).clearAndSetSemantics {}) {
        // Toned down in the dark: a pale cover would be the brightest thing on the screen.
        val dim = if (LocalDarkTheme.current) ColorFilter.tint(Color(0xFFC4C4C4), BlendMode.Modulate) else null
        Image(painterResource(coverOf(collectionId)), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, colorFilter = dim)
        // Drawn, not laid out as text: a character must never lose a stroke to its box (淨土 is not 淨十).
        Canvas(Modifier.fillMaxSize()) {
            if (columns.isEmpty()) return@Canvas
            val slipW = size.width * SLIP_WIDTH
            val slipH = size.height * SLIP_HEIGHT
            val cell = minOf(slipH * 0.88f / columns.maxOf { it.size }, slipW * 0.84f / columns.size, slipW * 0.5f)
            val style = TextStyle(color = SlipInk, fontFamily = ReadingFont, fontSize = (cell * 0.9f).toSp())
            val top = size.height * SLIP_TOP + slipH * 0.06f
            // The first column on the right, the columns together in the middle of the slip.
            val right = size.width * SLIP_LEFT + (slipW + cell * columns.size) / 2
            columns.forEachIndexed { x, column ->
                column.forEachIndexed { y, c ->
                    val word = measurer.measure(c, style)
                    drawText(
                        word,
                        topLeft = Offset(
                            right - cell * (x + 1) + (cell - word.size.width) / 2,
                            top + cell * y + (cell - word.size.height) / 2,
                        ),
                    )
                }
            }
        }
    }
}
