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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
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
    val hairline: Color,
    /** Interactive emphasis: buttons, today, selection, links. */
    val accent: Color,
    /** A selected or pressed container behind [accent]-level content. */
    val accentSoft: Color,
    /** Days outside the month on screen, quiet surfaces. */
    val quiet: Color,
    /** The conversation's ground, a breath off white so floating white pieces read. */
    val ground: Color,
    /** The brand's lotus red, kept for 寶蓮 herself and rare highlights. */
    val lotus: Color,
    val lotusSoft: Color,
    val gold: Color,
    val transInk: Color,
    val good: Color,
    val fault: Color,
    val sunday: Color,
    val saturday: Color,
)

private val LightLotus = LotusColors(
    paper = Color(0xFFFFFFFF),
    ink = Color(0xFF1F1F1F),
    inkSoft = Color(0xFF555555),
    // #767676 is the lightest grey that still reads at 4.5:1 on white.
    inkFaint = Color(0xFF767676),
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
    sunday = Color(0xFFB5485A),
    saturday = Color(0xFF3B6E96),
)

private val DarkLotus = LotusColors(
    paper = Color(0xFF121212),
    ink = Color(0xFFEDEDED),
    inkSoft = Color(0xFFBDBDBD),
    inkFaint = Color(0xFF9A9A9A),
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
    sunday = Color(0xFFEBA3A9),
    saturday = Color(0xFF8FB6D6),
)

private fun scheme(c: LotusColors, dark: Boolean): ColorScheme {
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
    )
}

val LocalLotusColors = staticCompositionLocalOf { LightLotus }
val LocalDarkTheme = staticCompositionLocalOf { false }

/** Serif for scripture and reading; the platform maps it to Noto Serif CJK where installed. */
val ReadingFont: FontFamily = FontFamily.Serif

// Close to Material's sizes, a step larger for body text: Chinese reads better a little bigger.
private val LotusTypography = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun LotusTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) DarkLotus else LightLotus
    CompositionLocalProvider(LocalLotusColors provides colors, LocalDarkTheme provides dark) {
        MaterialTheme(colorScheme = scheme(colors, dark), typography = LotusTypography) {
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
 * The colours a category can take. Each shade carries white text at 4.5:1 or
 * better, so a calendar bar stays readable in both themes. Stored by [key].
 */
enum class CategoryColor(val key: String, val color: Color) {
    Rose("rose", Color(0xFFB5485A)),
    Purple("purple", Color(0xFF7A5BA6)),
    Blue("blue", Color(0xFF3B6E96)),
    Green("green", Color(0xFF3F7A55)),
    Brown("brown", Color(0xFF8A6347)),
    Slate("slate", Color(0xFF5F6B75)),
    Orange("orange", Color(0xFFB35A1F)),
    Teal("teal", Color(0xFF2F7A7A)),
    Indigo("indigo", Color(0xFF4A55A2)),
    Pink("pink", Color(0xFFB0457E)),
    Olive("olive", Color(0xFF6B7330)),
    Gold("gold", Color(0xFF8A6825));

    companion object {
        /** The colour of records with no category. */
        val Uncategorized = Slate

        fun of(key: String?): CategoryColor = entries.firstOrNull { it.key == key } ?: Uncategorized
    }
}
