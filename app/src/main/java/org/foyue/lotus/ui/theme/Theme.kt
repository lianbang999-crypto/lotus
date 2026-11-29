package org.foyue.lotus.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Colors outside Material's roles. The interface itself is black, white and grey
 * ([accent] is ink, not a hue); colour is left to what the user records
 * ([CategoryColor]) and to a few brand moments ([lotus]).
 */
@Immutable
data class LotusColors(
    val paper: Color,
    val ink: Color,
    val inkSoft: Color,
    val inkFaint: Color,
    /** An icon at rest, as a tab not chosen: lighter than [inkFaint], which carries words, and still 3:1 on [paper]. */
    val iconFaint: Color,
    val hairline: Color,
    /** Interactive emphasis: buttons, today, selection, links. */
    val accent: Color,
    /** A selected or pressed container behind [accent]-level content. */
    val accentSoft: Color,
    /** Days outside the month on screen, quiet surfaces. */
    val quiet: Color,
    /** The conversation's ground, a breath off white so floating white pieces read. */
    val ground: Color,
    /** The brand's lotus red, kept for 蓮寶 itself and rare highlights. */
    val lotus: Color,
    val lotusSoft: Color,
    val gold: Color,
    val transInk: Color,
    val good: Color,
    val fault: Color,
    val sunday: Color,
    val saturday: Color,
    /** A holy day, as Lifebear marks a holiday: the fill of its bar under white words, and its words where they stand alone. */
    val holiday: Color,
)

internal val LightLotus = LotusColors(
    paper = Color(0xFFFFFFFF),
    ink = Color(0xFF1F1F1F),
    inkSoft = Color(0xFF555555),
    // #767676 is the lightest grey that still reads at 4.5:1 on white.
    inkFaint = Color(0xFF767676),
    // Muse's resting tab grey; 3.2:1 on white.
    iconFaint = Color(0xFF909090),
    hairline = Color(0xFFE6E6E6),
    accent = Color(0xFF1F1F1F),
    accentSoft = Color(0xFFF0F0EE),
    quiet = Color(0xFFF6F6F4),
    ground = Color(0xFFFAFAF9),
    lotus = Color(0xFFA64B55),
    lotusSoft = Color(0xFFF8E9E9),
    gold = Color(0xFF8A6825),
    transInk = Color(0xFF6E5F4E),
    good = Color(0xFF3F7A55),
    fault = Color(0xFFB0492F),
    // Lifebear's #F33400 and #0085BD (measured 11-28), each taken just dark enough to read at 4.5:1 on a day's grey.
    sunday = Color(0xFFD92E00),
    saturday = Color(0xFF0077A8),
    // Lifebear's holiday bar is #F56A6A; this is its red deep enough for white words at 4.5:1.
    holiday = Color(0xFFD63B3B),
)

internal val DarkLotus = LotusColors(
    paper = Color(0xFF121212),
    ink = Color(0xFFEDEDED),
    inkSoft = Color(0xFFBDBDBD),
    inkFaint = Color(0xFF9A9A9A),
    iconFaint = Color(0xFF7C7C7C),
    hairline = Color(0xFF2C2C2C),
    accent = Color(0xFFEDEDED),
    accentSoft = Color(0xFF2A2A2A),
    quiet = Color(0xFF1A1A1A),
    ground = Color(0xFF121212),
    lotus = Color(0xFFE08A92),
    lotusSoft = Color(0xFF3A2A2B),
    gold = Color(0xFFD1A55B),
    transInk = Color(0xFFC9B9A4),
    good = Color(0xFF86B592),
    fault = Color(0xFFE07A5F),
    sunday = Color(0xFFFF7A59),
    saturday = Color(0xFF4DB6E6),
    holiday = Color(0xFFC24848),
)

internal fun scheme(c: LotusColors, dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = c.accent,
        onPrimary = c.paper,
        primaryContainer = c.accentSoft,
        onPrimaryContainer = c.ink,
        secondary = c.inkSoft,
        onSecondary = c.paper,
        // Tonal buttons and chips use the secondary container; keep them grey.
        secondaryContainer = c.accentSoft,
        onSecondaryContainer = c.ink,
        tertiary = c.good,
        background = c.paper,
        onBackground = c.ink,
        surface = c.paper,
        onSurface = c.ink,
        surfaceVariant = c.quiet,
        onSurfaceVariant = c.inkSoft,
        surfaceContainerLowest = if (dark) Color(0xFF1C1C1C) else Color(0xFFF6F6F4),
        surfaceContainerLow = if (dark) Color(0xFF1C1C1C) else Color(0xFFF6F6F4),
        surfaceContainer = if (dark) Color(0xFF202020) else Color(0xFFF2F2F0),
        surfaceContainerHigh = if (dark) Color(0xFF262626) else Color(0xFFFFFFFF),
        surfaceContainerHighest = if (dark) Color(0xFF2C2C2C) else Color(0xFFEDEDEB),
        outline = c.inkFaint,
        outlineVariant = c.hairline,
        // Snackbars and tooltips: ink on the page, their action in plain white (black in dark), never Material's purple.
        inverseSurface = c.ink,
        inverseOnSurface = lerp(c.ink, c.paper, 0.85f),
        inversePrimary = c.paper,
    )
}

val LocalLotusColors = staticCompositionLocalOf { LightLotus }
val LocalDarkTheme = staticCompositionLocalOf { false }

// Six sizes and no more: Material's own 16, 14 and 12 for words, 18, 20 and 24 for headings, each a clear step
// from the next. The chat and every list read at 16; what the reader reads at is the reader's own setting.
// Every line shares its extra height evenly above and below the words, so a line of Chinese
// sits on the centre line of the icons and buttons beside it (in an input, a row, a chip).
private val Centred = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

private fun style(size: Int, line: Int, weight: FontWeight? = null) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, lineHeightStyle = Centred)

private val LotusTypography = Typography(
    headlineMedium = style(24, 32, FontWeight.SemiBold),
    headlineSmall = style(20, 28, FontWeight.SemiBold),
    titleLarge = style(18, 26, FontWeight.SemiBold),
    titleMedium = style(16, 24, FontWeight.Medium),
    titleSmall = style(14, 20, FontWeight.Medium),
    bodyLarge = style(16, 24),
    bodyMedium = style(14, 20),
    bodySmall = style(12, 17),
    labelLarge = style(14, 20, FontWeight.Medium),
    labelMedium = style(12, 17, FontWeight.Medium),
    labelSmall = style(12, 16, FontWeight.Medium),
)

/** Under 敦煌 the headings are set in the serif, as a museum's card is; the words read as ever. */
private val DunhuangTypography = LotusTypography.copy(
    headlineMedium = LotusTypography.headlineMedium.copy(fontFamily = ReadingFont),
    headlineSmall = LotusTypography.headlineSmall.copy(fontFamily = ReadingFont),
    titleLarge = LotusTypography.titleLarge.copy(fontFamily = ReadingFont),
)

@Composable
fun LotusTheme(dark: Boolean = isSystemInDarkTheme(), look: AppLook = AppLook.Plain, content: @Composable () -> Unit) {
    val dunhuang = look == AppLook.Dunhuang
    val colors = when {
        dunhuang -> if (dark) DunhuangDark else DunhuangLight
        else -> if (dark) DarkLotus else LightLotus
    }
    val base = scheme(colors, dark)
    // The floating white pieces (cards, bars' circles) are a lighter paper, the pressed and quiet ones the paper's shades.
    val colorScheme = if (!dunhuang) base else base.copy(
        surfaceContainerHigh = if (dark) Color(0xFF30271F) else Color(0xFFFBF6EC),
        surfaceContainerLowest = colors.quiet,
        surfaceContainerLow = colors.quiet,
        surfaceContainer = colors.accentSoft,
        surfaceContainerHighest = colors.accentSoft,
    )
    CompositionLocalProvider(LocalLotusColors provides colors, LocalDarkTheme provides dark, LocalLook provides look) {
        MaterialTheme(colorScheme = colorScheme, typography = if (dunhuang) DunhuangTypography else LotusTypography) {
            // No Surface wraps the screens, so text and icons without a colour of their own would fall back to black.
            CompositionLocalProvider(LocalContentColor provides colors.ink, content = content)
        }
    }
}

object Lotus {
    val colors: LotusColors
        @Composable get() = LocalLotusColors.current
}

/**
 * The colours a category can take: the 48 of Lifebear's colour picker, in its order
 * (eight rows of six), stored by [key]. Most shades are too light for white words, so a
 * bar's words are [onColor], black or white, whichever reads at 4.5:1.
 */
@Immutable
class CategoryColor private constructor(val key: String, val color: Color) {
    val onColor: Color get() = onShade(color)

    override fun equals(other: Any?) = other is CategoryColor && other.key == key
    override fun hashCode() = key.hashCode()

    companion object {
        val palette: List<CategoryColor> = listOf(
            0xFF000000, 0xFF86939D, 0xFF81665C, 0xFFAE968B, 0xFFF6B7A1, 0xFFF79D8E,
            0xFFF0808D, 0xFFED4E60, 0xFFE60922, 0xFF9F0012, 0xFF6C000C, 0xFFB04B00,
            0xFFEC6F00, 0xFFF7941F, 0xFFFFBD0C, 0xFFFFD52D, 0xFFE2E033, 0xFFC2D307,
            0xFF9AA615, 0xFF2A772D, 0xFF50A954, 0xFF53CD87, 0xFF0EAE95, 0xFF009570,
            0xFF005E66, 0xFF06869E, 0xFF09A4C1, 0xFF58C8DF, 0xFF8AD8F9, 0xFF4CBFEF,
            0xFF1780C9, 0xFF032891, 0xFF234CAD, 0xFF425FC9, 0xFF6883E5, 0xFF81A6F1,
            0xFFB0A7F2, 0xFF877BDE, 0xFF6E4EE3, 0xFF5426BC, 0xFF9017C9, 0xFFC863EE,
            0xFFED65EC, 0xFFE015DE, 0xFFAF005E, 0xFFD41485, 0xFFFE74C3, 0xFFFF97D1,
        ).mapIndexed { i, argb -> CategoryColor(keyOf(i + 1), Color(argb)) }

        /** How many to a row in the picker, as in Lifebear. */
        const val COLUMNS = 6

        /** Lifebear's 未分類 grey, for records with no category. */
        val Uncategorized: CategoryColor = palette[1]

        /** The muted colours before the palette, still the colour of categories saved with them, each shown as one of the 48. */
        private val earlier = mapOf(
            "rose" to 46, "purple" to 39, "blue" to 34, "green" to 20, "brown" to 3, "slate" to 2,
            "orange" to 12, "teal" to 25, "indigo" to 33, "pink" to 47, "olive" to 19, "gold" to 15,
        )

        fun keyOf(n: Int): String = "c" + n.toString().padStart(2, '0')

        fun of(key: String?): CategoryColor =
            palette.firstOrNull { it.key == key } ?: earlier[key]?.let { palette[it - 1] } ?: Uncategorized
    }
}

/** How far apart two colours read, from 1 (the same) to 21 (black on white), as WCAG counts it. */
fun contrast(a: Color, b: Color): Float {
    val x = a.luminance()
    val y = b.luminance()
    return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
}

/** Words on [shade]: white where they read at 4.5:1, otherwise black (every colour has one of the two at 4.5:1 or better). */
fun onShade(shade: Color): Color = if (contrast(Color.White, shade) >= 4.5f) Color.White else Color.Black

/** [shade] as a ring or a dot on [ground]: itself where it shows at 3:1, otherwise drawn toward [ink] until it does. */
fun outlineOn(shade: Color, ground: Color, ink: Color): Color {
    var t = 0f
    var c = shade
    while (contrast(c, ground) < 3f && t < 1f) {
        t += 0.1f
        c = lerp(shade, ink, t)
    }
    return c
}

/** [shade] as a ring on the page, so a pale yellow to-do still shows its circle. */
@Composable
fun outline(shade: Color): Color {
    val c = Lotus.colors
    return remember(shade, c) { outlineOn(shade, c.paper, c.ink) }
}
