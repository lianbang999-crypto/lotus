package org.foyue.lotus.ui.lotus

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.random.Random

/**
 * The app's icon is 蓮寶 itself, drawn by the same painter as everywhere else, so the face on the home screen is
 * the face in the app. This draws the adaptive icon's foreground at every density into the app's cache
 * (`launcher/<density>.png`); `tools/art/launcher.sh` runs it on an emulator and copies the files into
 * `res/mipmap-*`. Run it again whenever the master or the default look changes.
 *
 * The website's 蓮寶 and its home-screen icons are drawn here too, into `site/<name>.png`, from the same stage.
 *
 * The foreground is 108dp, of which a launcher shows a 72dp shape at most and is sure to show the middle 66dp:
 * the head with its tuft stands inside that, and the chest and hands below are cut by the launcher's own shape, with no fade.
 */
@RunWith(AndroidJUnit4::class)
class LauncherArtTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun drawsTheIconAtEveryDensity() = runBlocking {
        val art = LotusArt.load(context)
        val painter = LotusPainter(art)
        // Noon: awake, the flower open, sitting at rest.
        val stage = LotusStage(frugal = true).also { it.arriveAt(12 * 60) }
        val out = File(context.cacheDir, "launcher").apply { deleteRecursively(); mkdirs() }
        DENSITIES.forEach { (name, px) ->
            val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val shown = px * SHOWN
            val edge = (px - shown) / 2f
            val bust = LotusFrame.bust(shown, shown)
            painter.drawWhole(Canvas(bitmap), stage, LotusFrame(bust.scale, bust.left + edge, bust.top + edge + px * LOWER))
            // The child is there: its face is in the middle, and the corners are clear.
            assertTrue(bitmap.getPixel(px / 2, px / 2) ushr 24 == 0xFF)
            assertTrue(bitmap.getPixel(2, 2) ushr 24 == 0)
            File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun drawsTheWebsitesArt(): Unit = runBlocking {
        val art = LotusArt.load(context)
        val painter = LotusPainter(art)
        val out = File(context.cacheDir, "site").apply { deleteRecursively(); mkdirs() }
        fun save(name: String, bitmap: Bitmap) = File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        // The home-screen icons are the app's icon as a launcher shows it: the middle 72dp of the 108, on white.
        val resting = LotusStage(frugal = true).also { it.arriveAt(12 * 60) }
        ICONS.forEach { (name, px) ->
            val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val c = Canvas(bitmap)
            c.drawColor(Color.WHITE)
            val whole = px * 108f / 72f
            val shown = whole * SHOWN
            val edge = (whole - shown) / 2f - (whole - px) / 2f
            val bust = LotusFrame.bust(shown, shown)
            painter.drawWhole(c, resting, LotusFrame(bust.scale, bust.left + edge, bust.top + edge + whole * LOWER))
            save(name, bitmap)
        }

        // Beside 蓮寶's words on the page: the bust in its white round place, as in the app's bars.
        AVATAR.let { px ->
            val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val c = Canvas(bitmap)
            val r = px / 2f
            c.drawCircle(r, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            c.save()
            c.clipPath(Path().apply { addCircle(r, r, r, Path.Direction.CW) })
            painter.drawWhole(c, resting, LotusFrame.bust(px.toFloat(), px.toFloat()))
            c.restore()
            save("lotus-bust", bitmap)
        }

        // At the download: the whole child on its flower with the palms together, at noon.
        val palms = LotusStage(random = Random(1)).also {
            it.arriveAt(12 * 60)
            it.joinPalms(600f)
            repeat(180) { _ -> it.advance(1f / 60f) }
        }
        WHOLE.let { px ->
            val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            painter.drawWhole(Canvas(bitmap), palms, LotusFrame.whole(px.toFloat(), px.toFloat()))
            assertTrue(bitmap.getPixel(px / 2, px / 2) ushr 24 == 0xFF)
            save("lotus-palms", bitmap)
        }
    }

    private companion object {
        /** The website's home-screen icons and their sides in pixels. */
        val ICONS = listOf("apple-touch-icon" to 180, "icon-192" to 192, "icon-512" to 512)

        /** 蓮寶 beside its words on the website, drawn at four times its 30px. */
        const val AVATAR = 120

        /** The whole child at the website's download, drawn at three times its 132px. */
        const val WHOLE = 396

        /** The foreground's side in pixels at each density (108dp). */
        val DENSITIES = listOf("mdpi" to 108, "hdpi" to 162, "xhdpi" to 216, "xxhdpi" to 324, "xxxhdpi" to 432)

        /** The square of the foreground the bust is fitted to: the head and its tuft then stand inside a round launcher's 66dp. */
        const val SHOWN = 58f / 108f

        /** A little lower than a bar's bust, so the tuft is clear of a round launcher's edge. */
        const val LOWER = .03f
    }
}
