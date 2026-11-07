package org.foyue.lotus.ui.lotus

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every pose and every touch of 蓮寶 is drawn with the real layers, and leaves pixels on a real canvas.
 * The sheets go to the app's cache (lotus_poses.png, lotus_small.png), for a person to look at.
 */
class LotusDrawTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun LotusStage.run(seconds: Float) {
        var left = seconds
        while (left > 0f) {
            advance(1f / 60f)
            left -= 1f / 60f
        }
    }

    private fun world(a: Float, b: Float) = (RIG_LEFT + a * RIG_SCALE) to (RIG_TOP + b * RIG_SCALE)

    private fun LotusStage.tap(a: Float, b: Float) {
        val (x, y) = world(a, b)
        down(x, y)
        advance(1f / 60f)
        up()
    }

    private fun poses(): List<Pair<String, LotusStage>> = buildList {
        fun add(name: String, build: LotusStage.() -> Unit) = add(name to LotusStage().apply { run(.5f); build() })
        add("bud") { beginBirth(); advance(1f / 60f) }
        add("knocking") { beginBirth(); run(.9f); knock.x = 1f }
        add("seam") { beginBirth(); run(2.6f) }
        add("tuft out") { beginBirth(); run(3.3f) }
        add("head out") { beginBirth(); run(3.8f) }
        add("half") { beginBirth(); run(4.4f) }
        add("sits") { beginBirth(); run(5.3f) }
        add("idle") { run(1f) }
        LotusPose.entries.filter { it != LotusPose.Idle }.forEach { pose ->
            add(pose.name) { show(pose); run(if (pose == LotusPose.Greeting) .6f else 1.2f) }
        }
        add("yawn") { setClock(23 * 60); run(45.2f); run(.9f) }
        add("asleep") { setClock(23 * 60); run(52f) }
        add("dusk") { setClock(19 * 60); run(.5f) }
        add("palms") { joinPalms(); run(.5f) }
        add("still") { run(33f) }
        add("getting up") { standUp(); run(.2f) }
        add("standing") { standUp(); run(1f) }
        add("sitting") { standUp(); run(1f); sitDown(); run(.25f) }
        add("cross") { crossLegs(); run(.8f) }
        add("flowers") { run(9f) }
        BIBS.forEach { bib -> add(bib.key) { wear(LotusLook(), bib.key); run(.2f) } }
        add("set, palms") { wear(LotusLook(bib = "rosette"), null); joinPalms(); run(.5f) }
        add("set, still") { wear(LotusLook(bib = "scroll"), null); run(33f) }
        add("turning") {
            val (x, y) = world(400f, 780f)
            down(x, y)
            move(x + 40f, y)
            up()
            run(.1f)
        }
        BLOOMS.forEach { b -> add(b.key) { wear(LotusLook(bloom = b.key), null); run(.2f) } }
        add("hand") { tap(205f, 870f); run(.09f) }
        add("foot") { tap(335f, 1060f); run(.1f) }
        add("feet") { show(LotusPose.Happy); run(.12f) }
        add("bib") {
            val (x, y) = world(400f, 780f)
            down(x, y)
            move(x + 16f, y + 4f)
            run(.8f)
        }
        add("tuft") {
            val (x, y) = world(400f, 85f)
            down(x, y)
            move(x + 40f, y)
            run(.8f)
        }
        add("stroke") {
            val (x, y) = world(300f, 300f)
            down(x, y)
            move(x + 18f, y)
            move(x + 36f, y + 8f)
            run(.4f)
        }
        add("giggle") {
            val (x, y) = world(160f, 700f)
            down(x, y)
            repeat(14) { i ->
                move(x + (if (i % 2 == 0) 16f else 0f), y)
                advance(1f / 60f)
            }
            run(.25f)
        }
    }

    private fun Bitmap.inked(): Int {
        var n = 0
        for (y in 0 until height step 8) for (x in 0 until width step 8) if (Color.alpha(getPixel(x, y)) > 40) n++
        return n
    }

    @Test
    fun everyPoseAndTouchDraws(): Unit = runBlocking {
        val painter = LotusPainter(LotusArt.load(context))
        val all = poses()
        val cell = 330
        val columns = 6
        val rows = (all.size + columns - 1) / columns
        val sheet = Bitmap.createBitmap(cell * columns, cell * rows, Bitmap.Config.ARGB_8888)
        val onSheet = Canvas(sheet)
        onSheet.drawColor(Color.WHITE)
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 22f; color = Color.GRAY }
        all.forEachIndexed { i, (name, stage) ->
            val one = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
            painter.drawWhole(Canvas(one), stage, LotusFrame.whole(cell.toFloat(), cell.toFloat()))
            assertTrue("$name drew nothing", one.inked() > 40)
            val x = (i % columns) * cell.toFloat()
            val y = (i / columns) * cell.toFloat()
            onSheet.drawBitmap(one, x, y, null)
            onSheet.drawText(name, x + 8f, y + 24f, label)
        }
        File(context.cacheDir, "lotus_poses.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Unit
    }

    @Test
    fun handsAndFeetTurnCleanly(): Unit = runBlocking {
        val painter = LotusPainter(LotusArt.load(context))
        val stage = LotusStage().apply {
            run(.5f)
            handL.x = -8f
            handR.x = -8f
            footL.x = -9f
            footR.x = 9f
        }
        val big = Bitmap.createBitmap(1400, 1400, Bitmap.Config.ARGB_8888)
        val c = Canvas(big)
        c.drawColor(Color.WHITE)
        painter.drawWhole(c, stage, LotusFrame.whole(1400f, 1400f))
        File(context.cacheDir, "lotus_limbs.png").outputStream().use { big.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Unit
    }

    @Test
    fun theSmallFaceDrawsAtEverySizeAndOnDark(): Unit = runBlocking {
        val art = LotusArt.load(context)
        val sizes = listOf(132, 168, 252)
        val moods = LotusPose.entries
        val sheet = Bitmap.createBitmap(sizes.sum() * 2 + 40, moods.size * 260, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        c.drawColor(Color.WHITE)
        val dark = Paint().apply { color = 0xFF1C1C1E.toInt() }
        c.drawRect(sizes.sum() + 20f, 0f, sheet.width.toFloat(), sheet.height.toFloat(), dark)
        moods.forEachIndexed { row, pose ->
            val stage = LotusStage(frugal = true).apply {
                show(pose)
                run(if (pose == LotusPose.Greeting) .6f else 1.2f)
            }
            val painter = LotusPainter(art)
            for (side in 0..1) {
                var x = if (side == 0) 0f else sizes.sum() + 20f
                sizes.forEach { s ->
                    val one = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
                    painter.drawHeadOnly(Canvas(one), stage, s.toFloat(), s.toFloat())
                    assertTrue("$pose at $s drew nothing", one.inked() > 10)
                    c.drawBitmap(one, x, row * 260f, null)
                    x += s
                }
            }
        }
        File(context.cacheDir, "lotus_small.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Unit
    }
}
