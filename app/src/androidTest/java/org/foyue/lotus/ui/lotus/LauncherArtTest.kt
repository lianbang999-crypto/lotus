package org.foyue.lotus.ui.lotus

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The app's icon is 蓮寶 itself, drawn by the same painter as everywhere else, so the face on the home screen is
 * the face in the app. This draws the adaptive icon's foreground at every density into the app's cache
 * (`launcher/<density>.png`); `tools/art/launcher.sh` runs it on an emulator and copies the files into
 * `res/mipmap-*`. Run it again whenever the master or the default look changes.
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

    private companion object {
        /** The foreground's side in pixels at each density (108dp). */
        val DENSITIES = listOf("mdpi" to 108, "hdpi" to 162, "xhdpi" to 216, "xxhdpi" to 324, "xxxhdpi" to 432)

        /** The square of the foreground the bust is fitted to: the head and its tuft then stand inside a round launcher's 66dp. */
        const val SHOWN = 52f / 108f

        /** A little lower than a bar's bust, so the tuft is clear of a round launcher's edge. */
        const val LOWER = .03f
    }
}
