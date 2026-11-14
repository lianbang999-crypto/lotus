package org.foyue.lotus.feature.listen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.foyue.lotus.ui.theme.LocalDarkTheme
import org.foyue.lotus.ui.theme.LocalLook
import org.foyue.lotus.ui.theme.Ochre
import org.foyue.lotus.ui.theme.ReadingFont
import org.foyue.lotus.ui.theme.ground

/*
 * 聽 under the app's look (`AppLook`): under 敦煌 it is the tab as the murals are seen in a museum's daily card,
 * with the mineral pigments for the few marks that are not words; under 素白, the app's white as everywhere else.
 */
enum class ListenLook(val key: String) {
    Plain("plain"),
    Dunhuang("dunhuang"),
    ;

    companion object {
        /** 素白, as the rest of the app, until the user chooses otherwise; a key not known reads as it too. */
        fun of(key: String?): ListenLook = entries.firstOrNull { it.key == key } ?: Plain
    }
}

/** What a look gives the pages beyond the app's colours: its face for titles, its pigments, whether it paints a wall. */
internal class ListenStyle(
    val look: ListenLook,
    /** Titles and captions: a serif, as a museum's card is set, or the app's own. */
    val face: FontFamily?,
    /** 赭石, for captions and the small marks of the page. */
    val ochre: Color,
    /** 土紅, for a ring or a seal. */
    val red: Color,
    /** The ring round a painting on the wall. */
    val mount: Color,
    /** The wall itself is painted, rather than a plain ground. */
    val wall: Boolean,
)

internal val LocalListenStyle = staticCompositionLocalOf {
    ListenStyle(ListenLook.Plain, null, Color(0xFF8A5226), Color(0xFFA8432E), Color(0xFFE6E0D6), false)
}

/** 聽's look: the app's own, chosen once in 設定 › 顯示. */
@Composable
internal fun rememberListenLook(): ListenLook = ListenLook.of(LocalLook.current.key)

/** [content] with what 聽 adds under 敦煌 beyond the app's colours: its serif, its pigments, its painted wall. */
@Composable
internal fun ListenThemed(content: @Composable () -> Unit) {
    val look = rememberListenLook()
    if (look == ListenLook.Plain) {
        val plain = LocalListenStyle.current
        CompositionLocalProvider(LocalListenStyle provides plain, content = content)
        return
    }
    val dark = LocalDarkTheme.current
    val style = ListenStyle(
        look = look,
        face = ReadingFont,
        ochre = Ochre,
        red = if (dark) Color(0xFFD9826B) else Color(0xFFA8432E),
        mount = if (dark) Color(0xFF5A4636) else Color(0xFFCDB89A),
        wall = true,
    )
    CompositionLocalProvider(LocalListenStyle provides style, content = content)
}

/** The page's ground: under 敦煌 the painted wall, filling what holds it; otherwise the plain ground. */
@Composable
internal fun ListenWall(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().ground(MaterialTheme.colorScheme.background))
}

/** A page's content over its wall. */
@Composable
internal fun OnWall(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier) {
        ListenWall()
        content()
    }
}

/** The painting's own name, for its caption: what each label shows, in our words. Not a cave's: these are our paintings. */
internal fun paintingName(label: Label): String = when (label) {
    Label.Pond -> "七寶池"
    Label.Trees -> "七重行樹"
    Label.Music -> "天樂"
    Label.Flowers -> "天雨曼陀羅華"
    Label.Bridge -> "福田橋"
    Label.Tower -> "寶樓閣"
    Label.Scrolls -> "經卷"
    Label.Incense -> "香光莊嚴"
    Label.Birds -> "眾鳥和鳴"
    Label.Mala -> "念珠"
    Label.Sunset -> "日想觀"
    Label.Lamps -> "四十八願燈"
    Label.Basket -> "衣裓盛華"
    Label.Elephant -> "白象"
    Label.Buds -> "三蓮"
    Label.Seeds -> "蓮房"
    Label.Boat -> "發願舟"
    Label.Path -> "西歸路"
    Label.Letter -> "一函"
    Label.Lamp -> "一燈"
}

internal val BEAD_RULE_HEIGHT = 12.dp
