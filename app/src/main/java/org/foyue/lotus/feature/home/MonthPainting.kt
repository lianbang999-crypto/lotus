package org.foyue.lotus.feature.home

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.core.Lunar
import org.foyue.lotus.ui.theme.LocalDarkTheme
import org.foyue.lotus.ui.theme.Ochre
import org.foyue.lotus.ui.theme.ReadingFont
import org.foyue.lotus.ui.theme.beadRule
import java.time.LocalDate
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Under 敦煌, 今日一則 stands under the month's painting as a card's words stand under theirs (十二月花, drawn in
 * ChatGPT after the 敦煌繪畫 folder: one fragment of a wall in faded 石綠 and 赭石, its flower and one everyday scene
 * of the season, small ordinary people, no figure of a buddha or bodhisattva): 正月's plum and a man with two pails,
 * 二月's apricot over the plough, 三月's peach and two children running, 四月's peony watered, 五月's pomegranate and
 * a flute, 六月's lotus and a boat poled, 七月's hollyhock and a camel led, 八月's osmanthus, water carried under the
 * full moon, 九月's chrysanthemum and the harvest, 十月's cotton rose and clothes washed at the stream, 十一月's
 * camellia and a string of horses, 臘月's narcissus and wintersweet, the snow swept. The month is the lunar one, as
 * the flowers of the months are told; a leap month keeps the painting of the month it follows. Nothing moves and
 * nothing is counted.
 *
 * Each is lifted off the paper it was painted on by `tools/art/Fragments.java` into its colours (`daily_mural_NN`)
 * and its shape (`daily_mural_NN_mask`), so that it lies on the app's own wall, light or dark.
 */
internal val MONTH_MURALS = intArrayOf(
    R.drawable.daily_mural_01,
    R.drawable.daily_mural_02,
    R.drawable.daily_mural_03,
    R.drawable.daily_mural_04,
    R.drawable.daily_mural_05,
    R.drawable.daily_mural_06,
    R.drawable.daily_mural_07,
    R.drawable.daily_mural_08,
    R.drawable.daily_mural_09,
    R.drawable.daily_mural_10,
    R.drawable.daily_mural_11,
    R.drawable.daily_mural_12,
)

private val MONTH_MASKS = intArrayOf(
    R.drawable.daily_mural_01_mask,
    R.drawable.daily_mural_02_mask,
    R.drawable.daily_mural_03_mask,
    R.drawable.daily_mural_04_mask,
    R.drawable.daily_mural_05_mask,
    R.drawable.daily_mural_06_mask,
    R.drawable.daily_mural_07_mask,
    R.drawable.daily_mural_08_mask,
    R.drawable.daily_mural_09_mask,
    R.drawable.daily_mural_10_mask,
    R.drawable.daily_mural_11_mask,
    R.drawable.daily_mural_12_mask,
)

/** The flower of each month, as the painting's caption. */
internal val MONTH_FLOWERS = listOf("梅花", "杏花", "桃花", "牡丹", "石榴", "荷花", "蜀葵", "桂花", "菊花", "芙蓉", "山茶", "水仙")

/** The lunar month of [day] (1–12), or its own month where the table ends. */
internal fun flowerMonth(day: LocalDate): Int = Lunar.of(day)?.month ?: day.monthValue

/** How wide the place the fragment lies in is for its height: the wall shows on either side of it. */
private const val ASPECT = 2.2f

/** Room around the fragment in the joined picture, and its shadow's softness and fall, in the picture's pixels. */
private const val PAD = 24
private const val SHADOW_BLUR = 14f
private const val SHADOW_DROP = 6f

/** The month's fragment, joined once and kept while its month lasts. */
private object Fragments {
    private var kept: Pair<Int, ImageBitmap>? = null

    @Synchronized
    fun of(res: Resources, month: Int): ImageBitmap {
        kept?.let { (m, image) -> if (m == month) return image }
        val image = join(res, MONTH_MURALS[month - 1], MONTH_MASKS[month - 1]).asImageBitmap()
        kept = month to image
        return image
    }

    /** The colours cut to the mask's shape, over a soft shadow as a piece of plaster casts on a wall. */
    private fun join(res: Resources, colorId: Int, maskId: Int): Bitmap {
        val color = BitmapFactory.decodeResource(res, colorId)
        val mask = BitmapFactory.decodeResource(res, maskId)
        val out = Bitmap.createBitmap(color.width + 2 * PAD, color.height + 2 * PAD, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        val offset = IntArray(2)
        val shadow = mask.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(SHADOW_BLUR, BlurMaskFilter.Blur.NORMAL) }, offset)
        canvas.drawBitmap(shadow, PAD + offset[0].toFloat(), PAD + offset[1] + SHADOW_DROP, Paint().apply { setColor(0x30000000) })
        val layer = canvas.saveLayer(null, null)
        canvas.drawBitmap(color, PAD.toFloat(), PAD.toFloat(), null)
        canvas.drawBitmap(mask, PAD.toFloat(), PAD.toFloat(), Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        canvas.restoreToCount(layer)
        shadow.recycle()
        color.recycle()
        mask.recycle()
        return out
    }
}

/** At night the fragment is seen in the cave's dark, not lit against it. */
private val NightLight = ColorFilter.lighting(Color(0xFFDCDCDC), Color.Black)

/**
 * The month's fragment on the wall, and under it the caption as a card prints it: 今日一則 in the serif, a row of
 * beads, and the month with its flower in 赭石. The painting says nothing to TalkBack; the caption says the rest.
 */
@Composable
internal fun MonthPainting(day: LocalDate, title: String, modifier: Modifier = Modifier) {
    val res = LocalContext.current.resources
    val month = remember(day) { flowerMonth(day) }
    val name = remember(day) { Lunar.of(day)?.monthName ?: "${day.monthValue}月" }
    val image = remember(month) { Fragments.of(res, month) }
    val words = LocalInterfaceScript.current
    val ochre = Ochre
    val dark = LocalDarkTheme.current
    Column(modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(ASPECT).clearAndSetSemantics {}) {
            val scale = min(size.width / image.width, size.height / image.height)
            val w = (image.width * scale).roundToInt()
            val h = (image.height * scale).roundToInt()
            drawImage(
                image,
                dstOffset = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()),
                dstSize = IntSize(w, h),
                colorFilter = if (dark) NightLight else null,
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontFamily = ReadingFont), color = ochre)
            Canvas(Modifier.weight(1f).height(12.dp)) { beadRule(ochre.copy(alpha = 0.32f), density) }
            Text(
                words(name + "　" + MONTH_FLOWERS[month - 1]),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = ReadingFont),
                color = ochre,
            )
        }
    }
}
