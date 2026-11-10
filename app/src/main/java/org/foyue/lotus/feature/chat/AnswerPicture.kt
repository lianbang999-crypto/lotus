package org.foyue.lotus.feature.chat

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * An answer drawn as a picture to share with fellow practitioners: its words in the reading face,
 * then its sources and the line saying who gave it and that it may be wrong, on white. Nothing
 * else is added to it. The picture is written to the app's cache and handed to the system's
 * share sheet; the next one replaces it.
 */
object AnswerPicture {
    private const val WIDTH = 1080
    private const val MARGIN = 96
    private const val MAX_CHARS = 1200

    suspend fun share(context: Context, body: String, foot: String) {
        val file = write(context, body, foot)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, null))
    }

    /** The picture, written over the last one in the cache. */
    internal suspend fun write(context: Context, body: String, foot: String): File = withContext(Dispatchers.Default) {
        val bitmap = draw(clip(body), foot)
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        File(dir, "answer.png").also { f ->
            f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    private fun draw(body: String, foot: String): Bitmap {
        val inner = WIDTH - 2 * MARGIN
        val words = layout(body, inner, 46f, 1.7f, Color.rgb(0x1C, 0x1C, 0x1C))
        val under = layout(foot, inner, 32f, 1.6f, Color.rgb(0x80, 0x80, 0x80))
        val gap = 64
        val height = MARGIN + words.height + gap + under.height + MARGIN
        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.WHITE)
            translate(MARGIN.toFloat(), MARGIN.toFloat())
            words.draw(this)
            translate(0f, (words.height + gap).toFloat())
            under.draw(this)
        }
        return bitmap
    }

    private fun layout(text: String, width: Int, size: Float, spacing: Float, color: Int): StaticLayout {
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.SERIF
            textSize = size
            this.color = color
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, spacing)
            .build()
    }

    /** A very long answer is cut where a picture is still readable. */
    internal fun clip(body: String): String = if (body.length <= MAX_CHARS) body else body.take(MAX_CHARS).trimEnd() + "…"
}
