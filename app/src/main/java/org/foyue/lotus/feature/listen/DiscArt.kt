package org.foyue.lotus.feature.listen

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.foyue.lotus.R

/*
 * A series is an album and its disc a record: black vinyl drawn in code, its grooves parted into as many
 * bands as the series has recordings (up to nine), and at its middle a round label painted in the hand of
 * the Dunhuang murals (drawn in ChatGPT, one to a kind of series, `record_label_*`, cut by
 * tools/art/Labels.java). The scenes are what the 阿彌陀經 and the murals show of the Pure Land, with no
 * figure of a buddha or bodhisattva. A record is painted once to a bitmap; one that spins only turns that
 * bitmap, and the light on it stays where it is. Everything is in the record's units, radius 100.
 */

/** The channel that is always on: its own label, the birds that sing 晝夜六時, and six bands for the six watches. */
internal const val LIVE_DISC = "live"

/** One of the painted labels. The keys are kept: a series' record follows its kind. */
internal enum class Label(@DrawableRes val res: Int) {
    Pond(R.drawable.record_label_pond),
    Trees(R.drawable.record_label_trees),
    Music(R.drawable.record_label_music),
    Flowers(R.drawable.record_label_flowers),
    Bridge(R.drawable.record_label_bridge),
    Tower(R.drawable.record_label_tower),
    Scrolls(R.drawable.record_label_scrolls),
    Incense(R.drawable.record_label_incense),
    Birds(R.drawable.record_label_birds),
    Mala(R.drawable.record_label_mala),
    Sunset(R.drawable.record_label_sunset),
    Lamps(R.drawable.record_label_lamps),
    Basket(R.drawable.record_label_basket),
    Elephant(R.drawable.record_label_elephant),
    Buds(R.drawable.record_label_buds),
    Seeds(R.drawable.record_label_seeds),
    Boat(R.drawable.record_label_boat),
    Path(R.drawable.record_label_path),
    Letter(R.drawable.record_label_letter),
    Lamp(R.drawable.record_label_lamp),
}

/**
 * The sutra lectures are most of the catalog, so each has a painting of its own, after what it teaches:
 * 觀經's setting sun, the forty-eight vows as lamps on the water, the 阿彌陀經's 衣裓 of flowers, 普賢's white
 * elephant, 大勢至's 香光, 信願行 as three lotuses, its sequel the seed pod, the 發願文's boat to the west, the
 * 西歸直指's path, the 一函遍復 a letter, the 臨終三大要 a lamp. A series the catalog adds later takes its kind's.
 */
private val OWN_LABEL = mapOf(
    "wlsjy" to Label.Pond,
    "gjszs" to Label.Sunset,
    "ssbdy" to Label.Lamps,
    "amtj" to Label.Basket,
    "pxxyp" to Label.Elephant,
    "yttz" to Label.Incense,
    "xyxz" to Label.Buds,
    "xyxx" to Label.Seeds,
    "xffyw" to Label.Boat,
    "xgzz" to Label.Path,
    "yhbf" to Label.Letter,
    "lzsdy" to Label.Lamp,
)

/** The label of a kind of series, as the catalog names it in either script. A kind not known takes the 天樂. */
internal fun labelOf(cat: String): Label = when (cat) {
    "讲经", "講經" -> Label.Pond
    "问答", "問答" -> Label.Trees
    "诗偈", "詩偈" -> Label.Flowers
    "故事" -> Label.Bridge
    "传记", "傳記" -> Label.Tower
    "有声书", "有聲書" -> Label.Scrolls
    "课诵", "課誦" -> Label.Mala
    else -> Label.Music
}

/** What a record is made of: its label, how many bands its grooves have, and how its label lies, in degrees. */
internal data class RecordDesign(val label: Label, val bands: Int, val turn: Int)

/** The record of the series [id] of kind [cat] with [recordings] in it; always the same for the same three. */
internal fun recordDesign(id: String, cat: String, recordings: Int): RecordDesign {
    if (id == LIVE_DISC) return RecordDesign(Label.Birds, 6, 0)
    var h = 0x811c9dc5.toInt()
    for (ch in id) {
        h = h xor ch.code
        h *= 0x01000193
    }
    return RecordDesign(OWN_LABEL[id] ?: labelOf(cat), recordings.coerceIn(1, MAX_BANDS), Math.floorMod(h, 360))
}

internal const val MAX_BANDS = 9

/** Where the label ends and the grooves begin, and where the grooves end. */
internal const val LABEL_R = 44f
private const val GROOVES_IN = 47f
private const val GROOVES_OUT = 96.5f

private val VINYL = Color(0xFF161514)
private val VINYL_EDGE = Color(0xFF2A2724)
private val GROOVE = Color(0xFFFFFFFF)
private val LABEL_RING = Color(0xFF8A6A48)

/** The whole record about the origin, with [label] painted on it. */
internal fun DrawScope.paintRecord(d: RecordDesign, label: ImageBitmap?) {
    drawCircle(VINYL, 100f, Offset.Zero)
    drawCircle(VINYL_EDGE, 99.2f, Offset.Zero, style = Stroke(1.6f))
    // The grooves, a hair apart, with a smooth lane between one recording and the next.
    val lanes = (1 until d.bands).map { GROOVES_OUT - (GROOVES_OUT - GROOVES_IN) * it / d.bands }
    var r = GROOVES_IN
    var i = 0
    while (r <= GROOVES_OUT) {
        if (lanes.none { kotlin.math.abs(it - r) < 1.1f }) {
            drawCircle(GROOVE, r, Offset.Zero, alpha = if (i % 3 == 0) 0.075f else 0.04f, style = Stroke(0.35f))
        }
        r += 0.62f
        i++
    }
    for (lane in lanes) drawCircle(Color.Black, lane, Offset.Zero, alpha = 0.55f, style = Stroke(1.2f))
    drawCircle(Color.Black, GROOVES_IN - 1.2f, Offset.Zero, alpha = 0.6f, style = Stroke(2f))
    paintLabel(d, label, LABEL_R)
    // The hole it turns on.
    drawCircle(Color.Black, 2.6f, Offset.Zero, blendMode = BlendMode.Clear)
}

/** The painted label alone, [r] across from the origin, lying as [d] says. */
private fun DrawScope.paintLabel(d: RecordDesign, label: ImageBitmap?, r: Float) {
    if (label != null) {
        val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset.Zero, r)) }
        rotate(d.turn.toFloat(), Offset.Zero) {
            clipPath(clip) {
                // A little larger than the round, so that no white edge of the painting shows.
                val side = r * 2 * 1.035f
                drawImage(
                    label,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(label.width, label.height),
                    dstOffset = IntOffset(-(side / 2).toInt(), -(side / 2).toInt()),
                    dstSize = IntSize(side.toInt(), side.toInt()),
                )
            }
        }
    } else {
        drawCircle(Color(0xFFF3EDE2), r, Offset.Zero)
    }
    drawCircle(LABEL_RING, r, Offset.Zero, alpha = 0.55f, style = Stroke(0.6f * r / LABEL_R))
}

private val SHEEN = arrayOf(0f to Color.Transparent, 0.06f to Color.White.copy(alpha = 0.16f), 0.12f to Color.Transparent, 1f to Color.Transparent)

/** Two pale streaks of light across the grooves of a record of [radius] about [center], which do not turn with it. */
internal fun DrawScope.paintSheen(center: Offset, radius: Float) {
    val brush = Brush.sweepGradient(*SHEEN, center = center)
    val inner = radius * GROOVES_IN / 100f
    for (degrees in floatArrayOf(-80f, 100f)) {
        rotate(degrees, center) { drawCircle(brush, (radius + inner) / 2, center, style = Stroke(radius - inner)) }
    }
}

/** Records and labels already painted, by what they are and how large; each is painted once and kept while there is room. */
internal object DiscImages {
    private val kept = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    /** A painted label as drawn, decoded once. */
    fun label(res: Resources, label: Label): ImageBitmap {
        val key = "label/${label.name}"
        kept.get(key)?.let { return it }
        val image = BitmapFactory.decodeResource(res, label.res).asImageBitmap()
        kept.put(key, image)
        return image
    }

    /** A painting in the APK as drawn, decoded once. */
    fun picture(res: Resources, @DrawableRes id: Int): ImageBitmap {
        val key = "picture/$id"
        kept.get(key)?.let { return it }
        val image = BitmapFactory.decodeResource(res, id).asImageBitmap()
        kept.put(key, image)
        return image
    }

    /** The record of [d], [px] across. */
    fun record(res: Resources, d: RecordDesign, px: Int): ImageBitmap {
        val key = "record/$d/$px"
        kept.get(key)?.let { return it }
        val label = label(res, d.label)
        return paint(px) { paintRecord(d, label) }.also { kept.put(key, it) }
    }

    /** Only the label, [px] across, round, for an album's sleeve. */
    fun roundLabel(res: Resources, d: RecordDesign, px: Int): ImageBitmap {
        val key = "round/${d.label}/${d.turn}/$px"
        kept.get(key)?.let { return it }
        val label = label(res, d.label)
        return paint(px) {
            paintLabel(d, label, 99f)
            drawCircle(Color(0xFFF3EDE2), 6f, Offset.Zero)
        }.also { kept.put(key, it) }
    }

    private fun paint(px: Int, paint: DrawScope.() -> Unit): ImageBitmap {
        val side = px.coerceAtLeast(1)
        val image = ImageBitmap(side, side)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(side.toFloat(), side.toFloat())) {
            withTransform({
                translate(side / 2f, side / 2f)
                scale(side / 200f, side / 200f, Offset.Zero)
            }, paint)
        }
        return image
    }
}

/** The record of this series. */
internal fun ListenSeries.record(): RecordDesign = recordDesign(id, cat, episodes.size)

/** The record of the channel that is always on. */
internal val LIVE_RECORD: RecordDesign = recordDesign(LIVE_DISC, "", 6)

/** A kind the catalog names, in the interface's own words; a kind it adds later is shown as it is written. */
@androidx.annotation.StringRes
internal fun kindName(kind: String): Int? = when (kind) {
    "讲经", "講經" -> org.foyue.lotus.R.string.listen_kind_sutra
    "问答", "問答" -> org.foyue.lotus.R.string.listen_kind_answers
    "诗偈", "詩偈" -> org.foyue.lotus.R.string.listen_kind_verse
    "故事" -> org.foyue.lotus.R.string.listen_kind_stories
    "传记", "傳記" -> org.foyue.lotus.R.string.listen_kind_lives
    "有声书", "有聲書" -> org.foyue.lotus.R.string.listen_kind_books
    "课诵", "課誦" -> org.foyue.lotus.R.string.listen_kind_chant
    else -> null
}
