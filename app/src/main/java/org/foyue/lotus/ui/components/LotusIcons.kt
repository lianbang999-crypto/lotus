package org.foyue.lotus.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * 蓮寶's one icon set: a 24 grid, a 2px line with round ends and joins. Most icons are
 * Tabler Icons (MIT, tools/icons/tabler/LICENSE), written in by tools/icons/tabler.py;
 * the lotus, the mala, the open 經冊 and a few others are drawn here to the same
 * rules. A tab's selected icon is solid, as Muse's are: its shape filled, inner lines left
 * as gaps in the fill. Tint them like any other icon.
 */
object LotusIcons {
    private const val STROKE = 2f
    private const val EAR_LEFT = "M4 15a2 2 0 0 1 2 -2h1a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-1a2 2 0 0 1 -2 -2z"
    private const val EAR_RIGHT = "M15 15a2 2 0 0 1 2 -2h1a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-1a2 2 0 0 1 -2 -2z"
    private const val HEADBAND = "M4 15v-3a8 8 0 0 1 16 0v3"

    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    /** [fills] are solid; with [holes], a fill's inner subpaths are cut out of it (even-odd). [mirrored] flips in right-to-left layouts. */
    private fun icon(
        name: String,
        strokes: List<String>,
        fills: List<String> = emptyList(),
        holes: Boolean = false,
        mirrored: Boolean = false,
    ): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirrored).apply {
            fills.forEach { d ->
                addPath(addPathNodes(d), fill = SolidColor(Color.Black), pathFillType = if (holes) PathFillType.EvenOdd else PathFillType.NonZero)
            }
            strokes.forEach { d ->
                addPath(
                    addPathNodes(d),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = STROKE,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    // ── Drawn for 蓮寶 ────────────────────────────────────────────────────────────

    /** Tabler's moon (MIT), for counting with the screen dark. */
    // 聽: Tabler's headphones (the chosen tab fills the ear cups), and its player marks.
    val Headphones: ImageVector by lazy { icon("Headphones", listOf(EAR_LEFT, EAR_RIGHT, HEADBAND)) }
    val HeadphonesSelected: ImageVector by lazy { icon("HeadphonesSelected", listOf(EAR_LEFT, EAR_RIGHT, HEADBAND), fills = listOf(EAR_LEFT, EAR_RIGHT)) }
    val PlayFilled: ImageVector by lazy { icon("PlayFilled", emptyList(), fills = listOf("M6 4v16a1 1 0 0 0 1.524 .852l13 -8a1 1 0 0 0 0 -1.704l-13 -8a1 1 0 0 0 -1.524 .852z")) }
    val PauseFilled: ImageVector by lazy {
        icon(
            "PauseFilled",
            emptyList(),
            fills = listOf(
                "M9 4h-2a2 2 0 0 0 -2 2v12a2 2 0 0 0 2 2h2a2 2 0 0 0 2 -2v-12a2 2 0 0 0 -2 -2z",
                "M17 4h-2a2 2 0 0 0 -2 2v12a2 2 0 0 0 2 2h2a2 2 0 0 0 2 -2v-12a2 2 0 0 0 -2 -2z",
            ),
        )
    }
    val SkipBack: ImageVector by lazy { icon("SkipBack", listOf("M20 5v14l-12 -7z", "M4 5l0 14")) }
    val SkipForward: ImageVector by lazy { icon("SkipForward", listOf("M4 5v14l12 -7z", "M20 5l0 14")) }
    val Sleep: ImageVector by lazy { icon("Sleep", listOf("M4 12h6l-6 8h6", "M14 4h6l-6 8h6")) }
    val Moon: ImageVector by lazy { icon("Moon", listOf("M12 3c.132 0 .263 0 .393 0a7.5 7.5 0 0 0 7.92 12.446a9 9 0 1 1 -8.313 -12.454z")) }

    /** The lotus in one line, the app's mark: three petals closing back on themselves at the root. */
    const val LOTUS_LINE =
        "M12 19c-4.2 0-7.6-3.1-8.2-8.2c3.1 .2 5.6 1.6 7 3.9c-1.2-3.5-.6-7.4 1.2-9.7" +
            "c1.8 2.3 2.4 6.2 1.2 9.7c1.4-2.3 3.9-3.7 7-3.9c-.6 5.1-4 8.2-8.2 8.2z"
    val Lotus: ImageVector by lazy { icon("Lotus", listOf(LOTUS_LINE)) }
    val LotusSelected: ImageVector by lazy { icon("LotusSelected", listOf(LOTUS_LINE), fills = listOf(LOTUS_LINE)) }

    // 蓮寶's tab, as Muse's main chat: a speech bubble, its tail at the lower left. Solid when chosen.
    private const val BUBBLE = "M8.63 17.95A9 7.5 0 1 0 4.63 15.3Q4.9 18.5 3.5 20.5Q6.6 20.3 8.63 17.95Z"
    val Chat: ImageVector by lazy { icon("Chat", listOf(BUBBLE)) }
    val ChatSelected: ImageVector by lazy { icon("ChatSelected", listOf(BUBBLE), fills = listOf(BUBBLE)) }

    /**
     * 念珠: eleven beads in a round, the larger guru bead closing it below, and its tassel. The beads
     * are as heavy as the set's line; chosen ([MalaSelected]), they swell until they nearly touch.
     */
    private fun mala(bead: Float, guru: Float): List<String> = (1 until 12).map { k ->
        val a = Math.toRadians(90.0 + 30.0 * k)
        circle((12 + 6.6 * Math.cos(a)).toFloat(), (9.6 + 6.6 * Math.sin(a)).toFloat(), bead)
    } + circle(12f, 16.2f, guru)
    val Mala: ImageVector by lazy { icon("Mala", listOf("M12 18.3v2.7"), fills = mala(1.3f, 1.8f)) }
    val MalaSelected: ImageVector by lazy { icon("MalaSelected", listOf("M12 18.3v2.7"), fills = mala(1.65f, 2.3f)) }

    /** The 功過格's 缽: our own, as the set has no alms bowl. */
    val Bowl: ImageVector by lazy { icon("Bowl", listOf("M3.5 9.5h17a8.5 8.5 0 0 1 -17 0z", "M9.5 20.5h5")) }

    // 經冊: an open book of scripture, two pages and the spine; nothing more, as Muse's marks are plain.
    private const val SUTRA_PAGES = "M3 6a9 9 0 0 1 9 0a9 9 0 0 1 9 0v13a9 9 0 0 0-9 0a9 9 0 0 0-9 0z"
    val Book: ImageVector by lazy { icon("Book", listOf(SUTRA_PAGES, "M12 6v13")) }
    /** 請經: the same 經冊, its spine turned into an arrow coming down, for the books one may download. */
    val BookDownload: ImageVector by lazy { icon("BookDownload", listOf(SUTRA_PAGES, "M12 6.5v9.5", "M9 13l3 3l3 -3")) }
    /** The same 經冊 with its arrow going up: a book of one's own, put in. */
    val BookUpload: ImageVector by lazy { icon("BookUpload", listOf(SUTRA_PAGES, "M12 16v-9.5", "M9 9.5l3 -3l3 3")) }
    val BookSelected: ImageVector by lazy {
        icon("BookSelected", listOf(SUTRA_PAGES), fills = listOf(SUTRA_PAGES + "M11.3 6h1.4v13h-1.4z"), holes = true)
    }

    // 手帳: a calendar page, its two rings and the line under its head, nothing written on it;
    // solid, the line is cut out of the page.
    private const val CALENDAR_PAGE = "M4 7a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-12a2 2 0 0 1-2-2z"
    val Journal: ImageVector by lazy { icon("Journal", listOf(CALENDAR_PAGE, "M16 3v4", "M8 3v4", "M4 10h16")) }
    val JournalSelected: ImageVector by lazy {
        icon("JournalSelected", listOf(CALENDAR_PAGE, "M16 3v4", "M8 3v4"), fills = listOf(CALENDAR_PAGE + "M5 9.3h14v1.4h-14z"), holes = true)
    }

    /** A calendar page with room under its line for a number (31, 7) drawn over it. */
    val CalendarPage: ImageVector by lazy {
        icon("CalendarPage", listOf("M4 7a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-12a2 2 0 0 1-2-2v-12z", "M16 3v4", "M8 3v4", "M4 9h16"))
    }

    /** A practice of the day (定課): Muse's Goals mark made round, like the calendar's sign for a to-do. */
    val Practice: ImageVector by lazy { icon("Practice", listOf(circle(12f, 12f, 9f), "M7.8 12.3l2.9 2.9l5.6-6")) }

    /** 功過格: a ledger on a clipboard. */
    val Reflection: ImageVector get() = ClipboardList

    // ── Tabler Icons ─────────────────────────────────────────────────────────────

    /** A phone with its edge trembling, after Tabler's device-mobile-vibration (MIT). */
    val Vibrate: ImageVector by lazy {
        icon("Vibrate", listOf("M4 4h8a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1h-8a1 1 0 0 1-1-1v-14a1 1 0 0 1 1-1", "M7 5h2", "M8 17v.01", "M21 6l-2 3l2 3l-2 3l2 3"))
    }

    // BEGIN TABLER: generated by tools/icons/tabler.py, do not edit by hand.
    val Close: ImageVector by lazy { icon("Close", listOf("M18 6l-12 12", "M6 6l12 12")) }
    val ListLines: ImageVector by lazy { icon("ListLines", listOf("M9 6l11 0", "M9 12l11 0", "M9 18l11 0", "M5 6l0 .01", "M5 12l0 .01", "M5 18l0 .01")) }
    val Ripple: ImageVector by lazy { icon("Ripple", listOf("M3 7c3 -2 6 -2 9 0s6 2 9 0", "M3 17c3 -2 6 -2 9 0s6 2 9 0", "M3 12c3 -2 6 -2 9 0s6 2 9 0")) }
    val Check: ImageVector by lazy { icon("Check", listOf("M5 12l5 5l10 -10")) }
    val Search: ImageVector by lazy { icon("Search", listOf("M10 10m-7 0a7 7 0 1 0 14 0a7 7 0 1 0 -14 0", "M21 21l-6 -6")) }
    val World: ImageVector by lazy { icon("World", listOf("M3 12a9 9 0 1 0 18 0a9 9 0 0 0 -18 0", "M3.6 9h16.8", "M3.6 15h16.8", "M11.5 3a17 17 0 0 0 0 18", "M12.5 3a17 17 0 0 1 0 18")) }
    val Pencil: ImageVector by lazy { icon("Pencil", listOf("M4 20h4l10.5 -10.5a2.828 2.828 0 1 0 -4 -4l-10.5 10.5v4", "M13.5 6.5l4 4")) }
    val FilePencil: ImageVector by lazy { icon("FilePencil", listOf("M14 3v4a1 1 0 0 0 1 1h4", "M17 21h-10a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2h7l5 5v11a2 2 0 0 1 -2 2z", "M10 18l5 -5a1.414 1.414 0 0 0 -2 -2l-5 5v2h2z")) }
    val FileText: ImageVector by lazy { icon("FileText", listOf("M14 3v4a1 1 0 0 0 1 1h4", "M17 21h-10a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2h7l5 5v11a2 2 0 0 1 -2 2", "M9 9l1 0", "M9 13l6 0", "M9 17l6 0")) }
    val Photo: ImageVector by lazy { icon("Photo", listOf("M15 8h.01", "M3 6a3 3 0 0 1 3 -3h12a3 3 0 0 1 3 3v12a3 3 0 0 1 -3 3h-12a3 3 0 0 1 -3 -3v-12", "M3 16l5 -5c.928 -.893 2.072 -.893 3 0l5 5", "M14 14l1 -1c.928 -.893 2.072 -.893 3 0l3 3")) }
    val Camera: ImageVector by lazy { icon("Camera", listOf("M5 7h1a2 2 0 0 0 2 -2a1 1 0 0 1 1 -1h6a1 1 0 0 1 1 1a2 2 0 0 0 2 2h1a2 2 0 0 1 2 2v9a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-9a2 2 0 0 1 2 -2", "M9 13a3 3 0 1 0 6 0a3 3 0 0 0 -6 0")) }
    val ArrowLeft: ImageVector by lazy { icon("ArrowLeft", listOf("M5 12l14 0", "M5 12l6 6", "M5 12l6 -6"), mirrored = true) }
    val ArrowUp: ImageVector by lazy { icon("ArrowUp", listOf("M12 5l0 14", "M18 11l-6 -6", "M6 11l6 -6")) }
    val ChevronLeft: ImageVector by lazy { icon("ChevronLeft", listOf("M15 6l-6 6l6 6"), mirrored = true) }
    val ChevronRight: ImageVector by lazy { icon("ChevronRight", listOf("M9 6l6 6l-6 6"), mirrored = true) }
    val ChevronDown: ImageVector by lazy { icon("ChevronDown", listOf("M6 9l6 6l6 -6")) }
    val Undo: ImageVector by lazy { icon("Undo", listOf("M9 14l-4 -4l4 -4", "M5 10h11a4 4 0 1 1 0 8h-1"), mirrored = true) }
    val Reply: ImageVector by lazy { icon("Reply", listOf("M18 18v-6a3 3 0 0 0 -3 -3h-10l4 -4m0 8l-4 -4"), mirrored = true) }
    val ExternalLink: ImageVector by lazy { icon("ExternalLink", listOf("M12 6h-6a2 2 0 0 0 -2 2v10a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2v-6", "M11 13l9 -9", "M15 4h5v5"), mirrored = true) }
    val Bell: ImageVector by lazy { icon("Bell", listOf("M10 5a2 2 0 1 1 4 0a7 7 0 0 1 4 6v3a4 4 0 0 0 2 3h-16a4 4 0 0 0 2 -3v-3a7 7 0 0 1 4 -6", "M9 17v1a3 3 0 0 0 6 0v-1")) }
    val Copy: ImageVector by lazy { icon("Copy", listOf("M7 7m0 2.667a2.667 2.667 0 0 1 2.667 -2.667h8.666a2.667 2.667 0 0 1 2.667 2.667v8.666a2.667 2.667 0 0 1 -2.667 2.667h-8.666a2.667 2.667 0 0 1 -2.667 -2.667z", "M4.012 16.737a2.005 2.005 0 0 1 -1.012 -1.737v-10c0 -1.1 .9 -2 2 -2h10c.75 0 1.158 .385 1.5 1")) }
    val CircleCheck: ImageVector by lazy { icon("CircleCheck", listOf("M12 12m-9 0a9 9 0 1 0 18 0a9 9 0 1 0 -18 0", "M9 12l2 2l4 -4")) }
    val CircleCheckFilled: ImageVector by lazy { icon("CircleCheckFilled", emptyList(), fills = listOf("M17 3.34a10 10 0 1 1 -14.995 8.984l-.005 -.324l.005 -.324a10 10 0 0 1 14.995 -8.336zm-1.293 5.953a1 1 0 0 0 -1.32 -.083l-.094 .083l-3.293 3.292l-1.293 -1.292l-.094 -.083a1 1 0 0 0 -1.403 1.403l.083 .094l2 2l.094 .083a1 1 0 0 0 1.226 0l.094 -.083l4 -4l.083 -.094a1 1 0 0 0 -.083 -1.32z")) }
    val Repeat: ImageVector by lazy { icon("Repeat", listOf("M4 12v-3a3 3 0 0 1 3 -3h13m-3 -3l3 3l-3 3", "M20 12v3a3 3 0 0 1 -3 3h-13m3 3l-3 -3l3 -3")) }
    val Plus: ImageVector by lazy { icon("Plus", listOf("M12 5l0 14", "M5 12l14 0")) }
    val Minus: ImageVector by lazy { icon("Minus", listOf("M5 12l14 0")) }
    val Hash: ImageVector by lazy { icon("Hash", listOf("M5 9l14 0", "M5 15l14 0", "M11 4l-4 16", "M17 4l-4 16")) }
    val Tag: ImageVector by lazy { icon("Tag", listOf("M7.5 7.5m-1 0a1 1 0 1 0 2 0a1 1 0 1 0 -2 0", "M3 6v5.172a2 2 0 0 0 .586 1.414l7.71 7.71a2.41 2.41 0 0 0 3.408 0l5.592 -5.592a2.41 2.41 0 0 0 0 -3.408l-7.71 -7.71a2 2 0 0 0 -1.414 -.586h-5.172a3 3 0 0 0 -3 3z")) }
    val StopFilled: ImageVector by lazy { icon("StopFilled", emptyList(), fills = listOf("M17 4h-10a3 3 0 0 0 -3 3v10a3 3 0 0 0 3 3h10a3 3 0 0 0 3 -3v-10a3 3 0 0 0 -3 -3z")) }
    val Share: ImageVector by lazy { icon("Share", listOf("M6 12m-3 0a3 3 0 1 0 6 0a3 3 0 1 0 -6 0", "M18 6m-3 0a3 3 0 1 0 6 0a3 3 0 1 0 -6 0", "M18 18m-3 0a3 3 0 1 0 6 0a3 3 0 1 0 -6 0", "M8.7 10.7l6.6 -3.4", "M8.7 13.3l6.6 3.4")) }
    val Settings: ImageVector by lazy { icon("Settings", listOf("M10.325 4.317c.426 -1.756 2.924 -1.756 3.35 0a1.724 1.724 0 0 0 2.573 1.066c1.543 -.94 3.31 .826 2.37 2.37a1.724 1.724 0 0 0 1.065 2.572c1.756 .426 1.756 2.924 0 3.35a1.724 1.724 0 0 0 -1.066 2.573c.94 1.543 -.826 3.31 -2.37 2.37a1.724 1.724 0 0 0 -2.572 1.065c-.426 1.756 -2.924 1.756 -3.35 0a1.724 1.724 0 0 0 -2.573 -1.066c-1.543 .94 -3.31 -.826 -2.37 -2.37a1.724 1.724 0 0 0 -1.065 -2.572c-1.756 -.426 -1.756 -2.924 0 -3.35a1.724 1.724 0 0 0 1.066 -2.573c-.94 -1.543 .826 -3.31 2.37 -2.37c1 .608 2.296 .07 2.572 -1.065z", "M9 12a3 3 0 1 0 6 0a3 3 0 0 0 -6 0")) }
    val Adjustments: ImageVector by lazy { icon("Adjustments", listOf("M14 6m-2 0a2 2 0 1 0 4 0a2 2 0 1 0 -4 0", "M4 6l8 0", "M16 6l4 0", "M8 12m-2 0a2 2 0 1 0 4 0a2 2 0 1 0 -4 0", "M4 12l2 0", "M10 12l10 0", "M17 18m-2 0a2 2 0 1 0 4 0a2 2 0 1 0 -4 0", "M4 18l11 0", "M19 18l1 0")) }
    val Clock: ImageVector by lazy { icon("Clock", listOf("M3 12a9 9 0 1 0 18 0a9 9 0 0 0 -18 0", "M12 7v5l3 3")) }
    val History: ImageVector by lazy { icon("History", listOf("M12 8l0 4l2 2", "M3.05 11a9 9 0 1 1 .5 4m-.5 5v-5h5")) }
    val DotsVertical: ImageVector by lazy { icon("DotsVertical", listOf("M12 12m-1 0a1 1 0 1 0 2 0a1 1 0 1 0 -2 0", "M12 19m-1 0a1 1 0 1 0 2 0a1 1 0 1 0 -2 0", "M12 5m-1 0a1 1 0 1 0 2 0a1 1 0 1 0 -2 0")) }
    val Menu: ImageVector by lazy { icon("Menu", listOf("M4 8l16 0", "M4 16l16 0")) }
    val Calendar: ImageVector by lazy { icon("Calendar", listOf("M4 7a2 2 0 0 1 2 -2h12a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-12z", "M16 3v4", "M8 3v4", "M4 11h16", "M11 15h1", "M12 15v3")) }
    val CalendarMonth: ImageVector by lazy { icon("CalendarMonth", listOf("M4 7a2 2 0 0 1 2 -2h12a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-12z", "M16 3v4", "M8 3v4", "M4 11h16", "M7 14h.013", "M10.01 14h.005", "M13.01 14h.005", "M16.015 14h.005", "M13.015 17h.005", "M7.01 17h.005", "M10.01 17h.005")) }
    val CalendarEvent: ImageVector by lazy { icon("CalendarEvent", listOf("M4 5m0 2a2 2 0 0 1 2 -2h12a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2z", "M16 3l0 4", "M8 3l0 4", "M4 11l16 0", "M8 15h2v2h-2z")) }
    val CalendarDue: ImageVector by lazy { icon("CalendarDue", listOf("M4 5m0 2a2 2 0 0 1 2 -2h12a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2z", "M16 3v4", "M8 3v4", "M4 11h16", "M12 16m-1 0a1 1 0 1 0 2 0a1 1 0 1 0 -2 0")) }
    val CalendarSearch: ImageVector by lazy { icon("CalendarSearch", listOf("M11.5 21h-5.5a2 2 0 0 1 -2 -2v-12a2 2 0 0 1 2 -2h12a2 2 0 0 1 2 2v4.5", "M16 3v4", "M8 3v4", "M4 11h16", "M18 18m-3 0a3 3 0 1 0 6 0a3 3 0 1 0 -6 0", "M20.2 20.2l1.8 1.8")) }
    val Typography: ImageVector by lazy { icon("Typography", listOf("M4 20l3 0", "M14 20l7 0", "M6.9 15l6.9 0", "M10.2 6.3l5.8 13.7", "M5 20l6 -16l2 0l7 16")) }
    val SelectAll: ImageVector by lazy { icon("SelectAll", listOf("M8 8m0 1a1 1 0 0 1 1 -1h6a1 1 0 0 1 1 1v6a1 1 0 0 1 -1 1h-6a1 1 0 0 1 -1 -1z", "M12 20v.01", "M16 20v.01", "M8 20v.01", "M4 20v.01", "M4 16v.01", "M4 12v.01", "M4 8v.01", "M4 4v.01", "M8 4v.01", "M12 4v.01", "M16 4v.01", "M20 4v.01", "M20 8v.01", "M20 12v.01", "M20 16v.01", "M20 20v.01")) }
    val Refresh: ImageVector by lazy { icon("Refresh", listOf("M20 11a8.1 8.1 0 0 0 -15.5 -2m-.5 -4v4h4", "M4 13a8.1 8.1 0 0 0 15.5 2m.5 4v-4h-4")) }
    val User: ImageVector by lazy { icon("User", listOf("M8 7a4 4 0 1 0 8 0a4 4 0 0 0 -8 0", "M6 21v-2a4 4 0 0 1 4 -4h4a4 4 0 0 1 4 4v2")) }
    val Info: ImageVector by lazy { icon("Info", listOf("M3 12a9 9 0 1 0 18 0a9 9 0 0 0 -18 0", "M12 9h.01", "M11 12h1v4h1")) }
    val Alert: ImageVector by lazy { icon("Alert", listOf("M3 12a9 9 0 1 0 18 0a9 9 0 0 0 -18 0", "M12 8v4", "M12 16h.01")) }
    val Ban: ImageVector by lazy { icon("Ban", listOf("M12 12m-9 0a9 9 0 1 0 18 0a9 9 0 1 0 -18 0", "M5.7 5.7l12.6 12.6")) }
    val Messages: ImageVector by lazy { icon("Messages", listOf("M21 14l-3 -3h-7a1 1 0 0 1 -1 -1v-6a1 1 0 0 1 1 -1h9a1 1 0 0 1 1 1v10", "M14 15v2a1 1 0 0 1 -1 1h-7l-3 3v-10a1 1 0 0 1 1 -1h2")) }
    val MessageCircle: ImageVector by lazy { icon("MessageCircle", listOf("M3 20l1.3 -3.9c-2.324 -3.437 -1.426 -7.872 2.1 -10.374c3.526 -2.501 8.59 -2.296 11.845 .48c3.255 2.777 3.695 7.266 1.029 10.501c-2.666 3.235 -7.615 4.215 -11.574 2.293l-4.7 1")) }
    val Compose: ImageVector by lazy { icon("Compose", listOf("M7 7h-1a2 2 0 0 0 -2 2v9a2 2 0 0 0 2 2h9a2 2 0 0 0 2 -2v-1", "M20.385 6.585a2.1 2.1 0 0 0 -2.97 -2.97l-8.415 8.385v3h3l8.385 -8.415z", "M16 5l3 3")) }
    val Quote: ImageVector by lazy { icon("Quote", listOf("M10 11h-4a1 1 0 0 1 -1 -1v-3a1 1 0 0 1 1 -1h3a1 1 0 0 1 1 1v6c0 2.667 -1.333 4.333 -4 5", "M19 11h-4a1 1 0 0 1 -1 -1v-3a1 1 0 0 1 1 -1h3a1 1 0 0 1 1 1v6c0 2.667 -1.333 4.333 -4 5")) }
    val Download: ImageVector by lazy { icon("Download", listOf("M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2 -2v-2", "M7 11l5 5l5 -5", "M12 4l0 12")) }
    val ClipboardList: ImageVector by lazy { icon("ClipboardList", listOf("M9 5h-2a2 2 0 0 0 -2 2v12a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2v-12a2 2 0 0 0 -2 -2h-2", "M9 3m0 2a2 2 0 0 1 2 -2h2a2 2 0 0 1 2 2v0a2 2 0 0 1 -2 2h-2a2 2 0 0 1 -2 -2z", "M9 12l.01 0", "M13 12l2 0", "M9 16l.01 0", "M13 16l2 0")) }
    val Notes: ImageVector by lazy { icon("Notes", listOf("M5 3m0 2a2 2 0 0 1 2 -2h10a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2z", "M9 7l6 0", "M9 11l6 0", "M9 15l4 0"), mirrored = true) }
    val Volume: ImageVector by lazy { icon("Volume", listOf("M15 8a5 5 0 0 1 0 8", "M17.7 5a9 9 0 0 1 0 14", "M6 15h-2a1 1 0 0 1 -1 -1v-4a1 1 0 0 1 1 -1h2l3.5 -4.5a.8 .8 0 0 1 1.5 .5v14a.8 .8 0 0 1 -1.5 .5l-3.5 -4.5")) }
    val Highlight: ImageVector by lazy { icon("Highlight", listOf("M3 19h4l10.5 -10.5a2.828 2.828 0 1 0 -4 -4l-10.5 10.5v4", "M12.5 5.5l4 4", "M4.5 13.5l4 4", "M21 15v4h-8l4 -4z")) }
    val Bookmark: ImageVector by lazy { icon("Bookmark", listOf("M18 7v14l-6 -4l-6 4v-14a4 4 0 0 1 4 -4h4a4 4 0 0 1 4 4z")) }
    val Lock: ImageVector by lazy { icon("Lock", listOf("M5 13a2 2 0 0 1 2 -2h10a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-6", "M11 16a1 1 0 1 0 2 0a1 1 0 0 0 -2 0", "M8 11v-4a4 4 0 1 1 8 0v4")) }
    val Notebook: ImageVector by lazy { icon("Notebook", listOf("M6 4h11a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-11a1 1 0 0 1 -1 -1v-14a1 1 0 0 1 1 -1m3 0v18", "M13 8l2 0", "M13 12l2 0")) }
    val MoodSmile: ImageVector by lazy { icon("MoodSmile", listOf("M12 12m-9 0a9 9 0 1 0 18 0a9 9 0 1 0 -18 0", "M9 10l.01 0", "M15 10l.01 0", "M9.5 15a3.5 3.5 0 0 0 5 0")) }
    val Trash: ImageVector by lazy { icon("Trash", listOf("M4 7l16 0", "M10 11l0 6", "M14 11l0 6", "M5 7l1 12a2 2 0 0 0 2 2h8a2 2 0 0 0 2 -2l1 -12", "M9 7v-3a1 1 0 0 1 1 -1h4a1 1 0 0 1 1 1v3")) }
    val Microphone: ImageVector by lazy { icon("Microphone", listOf("M9 2m0 3a3 3 0 0 1 3 -3h0a3 3 0 0 1 3 3v5a3 3 0 0 1 -3 3h0a3 3 0 0 1 -3 -3z", "M5 10a7 7 0 0 0 14 0", "M8 21l8 0", "M12 17l0 4")) }
    // END TABLER
}
