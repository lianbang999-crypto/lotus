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
 * The website's 蓮寶, drawn by the same painter as everywhere else, so the child on the page is the child in the
 * app: `tools/art/launcher.sh` runs this on an emulator and copies `site/<name>.png` into `site/assets/lotus/`.
 * Run it again whenever the master or the default look changes.
 *
 * The app's icon and the website's home-screen icons are no longer drawn here: they are 蓮寶's brush mark in 石青 on
 * white (`tools/icons/mark.py`, `tools/art/Mark.java`).
 */
@RunWith(AndroidJUnit4::class)
class LauncherArtTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun drawsTheWebsitesArt(): Unit = runBlocking {
        val art = LotusArt.load(context)
        val painter = LotusPainter(art)
        val out = File(context.cacheDir, "site").apply { deleteRecursively(); mkdirs() }
        fun save(name: String, bitmap: Bitmap) = File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        // Noon: awake, the flower open, sitting at rest.
        val resting = LotusStage(frugal = true).also { it.arriveAt(12 * 60) }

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
        /** 蓮寶 beside its words on the website, drawn at four times its 30px. */
        const val AVATAR = 120

        /** The whole child at the website's download, drawn at three times its 132px. */
        const val WHOLE = 396
    }
}
