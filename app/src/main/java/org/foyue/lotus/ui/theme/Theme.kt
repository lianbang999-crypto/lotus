package org.foyue.lotus.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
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

/** Colors outside Material's roles: paper tones for reading, lotus accents. */
@Immutable
data class LotusColors(
    val paper: Color,
    val ink: Color,
    val inkSoft: Color,
    val inkFaint: Color,
    val hairline: Color,
    val lotus: Color,
    val lotusSoft: Color,
    val gold: Color,
    val transInk: Color,
    val good: Color,
    val fault: Color,
)

private val LightLotus = LotusColors(
    paper = Color(0xFFFAF7F0),
    ink = Color(0xFF2B2A27),
    inkSoft = Color(0xFF5F5B53),
    inkFaint = Color(0xFF9A958B),
    hairline = Color(0xFFE6E0D4),
    lotus = Color(0xFFC0606A),
    lotusSoft = Color(0xFFF6E4E3),
    gold = Color(0xFFA77B33),
    transInk = Color(0xFF6E5F4E),
    good = Color(0xFF4F7A5A),
    fault = Color(0xFFB0492F),
)

private val DarkLotus = LotusColors(
    paper = Color(0xFF1B1A18),
    ink = Color(0xFFECE7DE),
    inkSoft = Color(0xFFB9B3A8),
    inkFaint = Color(0xFF7D786F),
    hairline = Color(0xFF34322E),
    lotus = Color(0xFFE08A92),
    lotusSoft = Color(0xFF3A2A2B),
    gold = Color(0xFFD1A55B),
    transInk = Color(0xFFC9B9A4),
    good = Color(0xFF86B592),
    fault = Color(0xFFE07A5F),
)

private fun scheme(c: LotusColors, dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = c.lotus,
        onPrimary = if (dark) Color(0xFF1B1A18) else Color.White,
        primaryContainer = c.lotusSoft,
        onPrimaryContainer = c.ink,
        secondary = c.gold,
        // Tonal buttons and chips use the secondary container; keep them in the lotus family.
        secondaryContainer = c.lotusSoft,
        onSecondaryContainer = c.ink,
        tertiary = c.good,
        background = c.paper,
        onBackground = c.ink,
        surface = c.paper,
        onSurface = c.ink,
        surfaceVariant = if (dark) Color(0xFF262421) else Color(0xFFF2EDE3),
        onSurfaceVariant = c.inkSoft,
        surfaceContainerLowest = if (dark) Color(0xFF161513) else Color.White,
        surfaceContainerLow = if (dark) Color(0xFF211F1C) else Color(0xFFF6F2EA),
        surfaceContainer = if (dark) Color(0xFF262421) else Color(0xFFF2EDE3),
        surfaceContainerHigh = if (dark) Color(0xFF2C2A26) else Color(0xFFEDE7DB),
        surfaceContainerHighest = if (dark) Color(0xFF33302C) else Color(0xFFE8E1D4),
        outline = c.inkFaint,
        outlineVariant = c.hairline,
    )
}

val LocalLotusColors = staticCompositionLocalOf { LightLotus }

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
    CompositionLocalProvider(LocalLotusColors provides colors) {
        MaterialTheme(colorScheme = scheme(colors, dark), typography = LotusTypography, content = content)
    }
}

object Lotus {
    val colors: LotusColors
        @Composable get() = LocalLotusColors.current
}
