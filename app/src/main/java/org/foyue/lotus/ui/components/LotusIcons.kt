package org.foyue.lotus.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * 蓮寶's own line icons: a 24 grid, round ends, one stroke weight. The selected
 * variant of a tab icon adds a faint fill to its main shape. Tint them like any
 * other icon.
 */
object LotusIcons {
    private const val STROKE = 1.75f

    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    private fun icon(name: String, strokes: List<String>, fills: List<String> = emptyList(), width: Float = STROKE): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            fills.forEach { d -> addPath(addPathNodes(d), fill = SolidColor(Color.Black), fillAlpha = 0.18f) }
            strokes.forEach { d ->
                addPath(
                    addPathNodes(d),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private const val PETAL = "M12 4.5c2.3 2.2 2.6 6.4 0 9.5c-2.6-3.1-2.3-7.3 0-9.5z"
    private val lotusLines = listOf(
        PETAL,
        "M10.6 13.6C7.6 13.4 5 11.4 4.3 8.4c2.6-.1 5 1.1 6.3 3",
        "M13.4 13.6c3-.2 5.6-2.2 6.3-5.2c-2.6-.1-5 1.1-6.3 3",
        "M5 17.2c4.4 2.4 9.6 2.4 14 0",
    )
    val Lotus: ImageVector by lazy { icon("Lotus", lotusLines) }
    val LotusSelected: ImageVector by lazy { icon("LotusSelected", lotusLines, fills = listOf(PETAL)) }

    private const val PAGES = "M3.5 6.2c2.9-1 5.8-.8 8.5.9c2.7-1.7 5.6-1.9 8.5-.9v12c-2.9-1-5.8-.8-8.5.9c-2.7-1.7-5.6-1.9-8.5-.9z"
    val Book: ImageVector by lazy { icon("Book", listOf(PAGES, "M12 7.1v12")) }
    val BookSelected: ImageVector by lazy { icon("BookSelected", listOf(PAGES, "M12 7.1v12"), fills = listOf(PAGES)) }

    private val beads = listOf(
        12f to 4f, 15.8f to 5.2f, 18.2f to 8.5f, 18.2f to 12.5f, 15.8f to 15.8f,
        8.2f to 15.8f, 5.8f to 12.5f, 5.8f to 8.5f, 8.2f to 5.2f,
    ).map { (x, y) -> circle(x, y, 1.35f) } + circle(12f, 17.6f, 1.7f)
    val Mala: ImageVector by lazy { icon("Mala", beads + "M12 19.3v2.4", width = 1.6f) }
    val MalaSelected: ImageVector by lazy { icon("MalaSelected", beads + "M12 19.3v2.4", fills = beads, width = 1.6f) }

    private const val COVER = "M7.5 3.5h9a2.5 2.5 0 0 1 2.5 2.5v12a2.5 2.5 0 0 1-2.5 2.5h-9A2.5 2.5 0 0 1 5 18V6a2.5 2.5 0 0 1 2.5-2.5z"
    private val notebook = listOf(COVER, "M8.5 3.5v17", "M13.5 3.5v6l1.75-1.3l1.75 1.3v-6")
    val Notebook: ImageVector by lazy { icon("Notebook", notebook) }
    val NotebookSelected: ImageVector by lazy { icon("NotebookSelected", notebook, fills = listOf(COVER)) }

    /** A calendar page with room for a number (31, 7) drawn over it. */
    val CalendarPage: ImageVector by lazy {
        icon(
            "CalendarPage",
            listOf("M6.5 5.5h11a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3h-11a3 3 0 0 1-3-3v-10a3 3 0 0 1 3-3z", "M3.5 9.5h17", "M8 3.5v3.5M16 3.5v3.5"),
            width = 1.6f,
        )
    }

    val Plus: ImageVector by lazy { icon("Plus", listOf("M12 5v14M5 12h14"), width = 2.2f) }

    val Microphone: ImageVector by lazy {
        icon("Microphone", listOf("M12 4a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1-5 0v-5A2.5 2.5 0 0 1 12 4z", "M6.5 11.5a5.5 5.5 0 0 0 11 0", "M12 17v3"))
    }

    val ArrowUp: ImageVector by lazy { icon("ArrowUp", listOf("M12 18.5V6", "M6.5 11.5L12 6l5.5 5.5"), width = 2.1f) }

    /** Two short lines: opens the side panel (Muse's "="). */
    val Menu: ImageVector by lazy { icon("Menu", listOf("M5.5 9.5h13", "M5.5 14.5h13"), width = 2f) }

    /** A page and a pen: a new side chat. */
    val Compose: ImageVector by lazy {
        icon("Compose", listOf("M11 5H7a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-4", "M16.8 4.6l2.6 2.6l-7.2 7.2l-3.3.7l.7-3.3z"))
    }

    val History: ImageVector by lazy {
        icon("History", listOf("M4.5 12a7.5 7.5 0 1 0 2.2-5.3", "M4.5 4.5v3.2h3.2", "M12 8.5V12l2.5 1.5"))
    }
}
