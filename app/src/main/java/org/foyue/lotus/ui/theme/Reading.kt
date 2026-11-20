package org.foyue.lotus.ui.theme

import android.app.Activity
import android.graphics.Typeface as AndroidTypeface
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.core.view.WindowCompat
import org.foyue.lotus.data.ReaderFont
import org.foyue.lotus.data.ReaderInk
import org.foyue.lotus.data.ReaderPaper

/*
 * How a page of scripture is set: its letters, its ink and its ground. The reader's own, because
 * reading is the one place in the app where the eye, not the design, decides — and because reading
 * at night is the reader's choice, not the phone's (a 夜 page is dark whatever the system says).
 */

/**
 * The letters a reading page is set in. 宋 and 黑 are the phone's own two families and are always
 * there; 楷 is a family the phone may or may not carry ([kaiOnPhone]), and where it does not, it is
 * said so rather than quietly set in something else.
 */
object ReadingFaces {
    /**
     * The names phones give a 楷體, tried in turn. A name the phone does not know resolves to its
     * default face, so the one that is really there has to be found before it is asked for.
     */
    private val KAI = listOf(
        "Kaiti SC", "Kaiti TC", "Kaiti", "KaiTi", "STKaiti", "STKaiTi",
        "FZKai-Z03", "FZKai-Z03S", "DFKai-SB", "HYKaiti", "LXGW WenKai", "LXGWWenKai", "serif-kai",
    )

    /** The 楷體 this phone carries, or null for none. Looked for once; the font map does not change. */
    val kaiName: String? by lazy { KAI.firstOrNull { onPhone(it) } }

    val kaiOnPhone: Boolean get() = kaiName != null

    private val kaiFamily: FontFamily? by lazy { kaiName?.let { FontFamily(Font(DeviceFontFamilyName(it))) } }

    /** [font]'s family, falling back to 宋 where the phone has no 楷體 of its own. */
    fun family(font: ReaderFont): FontFamily = when (font) {
        ReaderFont.Song -> FontFamily.Serif
        ReaderFont.Sans -> FontFamily.SansSerif
        ReaderFont.Kai -> kaiFamily ?: FontFamily.Serif
    }

    /** Whether the phone knows [name]: an unknown name is answered with the default face. */
    private fun onPhone(name: String): Boolean = runCatching {
        AndroidTypeface.create(name, AndroidTypeface.NORMAL) != AndroidTypeface.DEFAULT
    }.getOrDefault(false)
}

/** Serif for scripture and reading; the platform maps it to Noto Serif CJK where installed. */
val ReadingFont: FontFamily = FontFamily.Serif

/** What a reading page is painted with: its ground, its ink, and the quieter ink of the 白話. */
@Immutable
data class ReadingInks(val page: Color, val ink: Color, val trans: Color)

val LocalReadingInks = staticCompositionLocalOf { ReadingInks(Color.White, Color.Black, Color.DarkGray) }

/** The letters a reading page is set in, so every piece of it — text, 目錄, notes — is set alike. */
val LocalReadingFace = staticCompositionLocalOf { ReadingFont }

/** The reading page's ground, in the app's look and in the light the reader chose. */
internal fun pageColor(paper: ReaderPaper, look: AppLook, dark: Boolean): Color = when (paper) {
    ReaderPaper.White -> if (look == AppLook.Dunhuang) {
        if (dark) DunhuangDark.paper else DunhuangLight.paper
    } else {
        if (dark) DarkLotus.paper else LightLotus.paper
    }
    // Warmer than the ground it stands on, in either look, so choosing it is seen.
    ReaderPaper.Paper -> if (look == AppLook.Dunhuang) {
        if (dark) Color(0xFF1E1813) else Color(0xFFF2E6CE)
    } else {
        if (dark) Color(0xFF1E1B16) else Color(0xFFF7F1E3)
    }
    // Night is the reader's own, so it is dark on a phone whose theme is light.
    ReaderPaper.Night -> Color(0xFF14110E)
}

/** A reading page's inks: the ink the reader chose, and the 白話's, always softer than it. */
internal fun inksOn(page: Color, ink: ReaderInk, base: LotusColors, dark: Boolean): ReadingInks {
    val body = when (ink) {
        ReaderInk.Ink -> base.ink
        ReaderInk.Soft -> lerp(base.ink, page, if (dark) 0.18f else 0.22f)
        ReaderInk.Sepia -> if (dark) Color(0xFFE8DAC2) else Color(0xFF3B2C1E)
    }
    val trans = when (ink) {
        ReaderInk.Ink -> base.transInk
        ReaderInk.Soft -> lerp(base.transInk, page, if (dark) 0.14f else 0.16f)
        ReaderInk.Sepia -> if (dark) Color(0xFFC4B193) else Color(0xFF6B543C)
    }
    return ReadingInks(page, body, trans)
}

/**
 * The reading page, in its own light: 夜 makes the whole page — bars, sheets and cards with it —
 * dark on a phone whose theme is light, so nothing white flashes over a page read at night.
 */
@Composable
fun ReaderTheme(paper: ReaderPaper, ink: ReaderInk, font: ReaderFont, content: @Composable () -> Unit) {
    val look = LocalLook.current
    val systemDark = LocalDarkTheme.current
    val dark = paper == ReaderPaper.Night || systemDark
    val base = remember(look, dark) {
        when {
            look == AppLook.Dunhuang && dark -> DunhuangDark
            look == AppLook.Dunhuang -> DunhuangLight
            dark -> DarkLotus
            else -> LightLotus
        }
    }
    val page = remember(paper, look, dark) { pageColor(paper, look, dark) }
    val inks = remember(page, ink, base, dark) { inksOn(page, ink, base, dark) }
    // The page's ground is the paper the reader chose, so every surface on it agrees with the text.
    // A chosen chip and a hairline are washes of that paper, not the app's greys: on 米黃 the app's
    // pale grey read as a white patch laid on the page, and nothing on a reading page should.
    val colors = remember(base, page) {
        base.copy(
            paper = page,
            ground = page,
            hairline = lerp(page, base.ink, 0.10f),
            accentSoft = lerp(page, base.ink, 0.14f),
        )
    }
    // A 夜 page on a phone whose theme is light: the clock and the gesture marks must still read on it.
    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(dark, systemDark, view) {
            val bars = (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
            reading++
            bars?.isAppearanceLightStatusBars = !dark
            bars?.isAppearanceLightNavigationBars = !dark
            onDispose {
                reading--
                // Back to the app's own light or dark, and only once no reading page is left: one
                // article opens over another, and the page going out would otherwise take the marks
                // of the page coming in with it.
                if (reading <= 0 && bars != null) {
                    reading = 0
                    bars.isAppearanceLightStatusBars = !systemDark
                    bars.isAppearanceLightNavigationBars = !systemDark
                }
            }
        }
    }
    CompositionLocalProvider(
        LocalLotusColors provides colors,
        LocalDarkTheme provides dark,
        LocalReadingInks provides inks,
        LocalReadingFace provides remember(font) { ReadingFaces.family(font) },
        // Nothing on the page is left to the theme outside: a dark page would show its words black.
        LocalContentColor provides colors.ink,
    ) {
        MaterialTheme(
            colorScheme = remember(colors, dark, base) { scheme(colors, dark).onPaper(colors.paper, base.ink, dark) },
            typography = MaterialTheme.typography,
            content = content,
        )
    }
}

/**
 * The reader's own surfaces: a 目錄, an Aa sheet or a quiet word at the foot stands on the paper the
 * reader chose, not on the app's white, so nothing pale opens over a 米黃 or a 夜 page. A sheet fills
 * the page and is that paper itself; what floats over the text is lifted a little off it, towards
 * the light either way, since on a dark page a shadow falls on nothing and a pill of the paper's own
 * colour would leave its icons standing bare among the words.
 */
private fun ColorScheme.onPaper(page: Color, ink: Color, dark: Boolean): ColorScheme {
    val lift = if (dark) ink else Color.White
    return copy(
        surfaceContainerLowest = page,
        surfaceContainerLow = page,
        surfaceContainer = lerp(page, lift, 0.04f),
        surfaceContainerHigh = lerp(page, lift, 0.07f),
        surfaceContainerHighest = lerp(page, lift, 0.10f),
    )
}

/**
 * How many reading pages have the system bars' marks: one article opens over another while the
 * page turns, so the marks are given back to the app only when the last of them goes. Touched on
 * the composition thread alone.
 */
private var reading = 0
