package org.foyue.lotus.assistant

import org.foyue.lotus.core.Clip
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.foyue.lotus.corpus.Docx

enum class AttachmentKind { Image, Text }

/** A file the user gave 蓮寶 to look at: a picture, or the words of a text file. */
data class Attachment(
    val file: File,
    val kind: AttachmentKind,
    val name: String,
    /** Only the beginning of what the user picked is here: a long text file's opening, or the first pages of a PDF, this the last of them. */
    val cut: Boolean = false,
)

/** What a message brought, as the model is sent it: the files' words, and pictures as data URLs. */
data class Attached(val text: String, val images: List<String>)

/** Where 蓮寶's engine finds what a message brought; kept apart so the engine is tested without files. */
interface AttachmentSource {
    /** The attachments of message [id], in the order given; empty for none. */
    fun of(id: String): List<Attachment>

    /** Moves [staged] attachments under message [id], once it is saved. */
    fun keep(id: String, staged: List<Attachment>)

    /** As the model is sent it; [pictures] false puts a picture in as a word only, to keep a request small. */
    fun attached(id: String, pictures: Boolean): Attached? {
        val list = of(id).filter { it.file.exists() }
        if (list.isEmpty()) return null
        val text = list.joinToString("\n\n") { a ->
            when (a.kind) {
                // 蓮寶 is told as well, so that it does not answer as if it had read the whole of it.
                AttachmentKind.Text -> "〔附上的檔案：${a.name}" + (if (a.cut) "；檔案較長，這裡只有開頭，後面的沒有附上" else "") + "〕\n" + a.file.readText()
                AttachmentKind.Image -> if (pictures) "" else "〔附上的圖片：${a.name}，較早的，已不再附上〕"
            }
        }.trim()
        val images = if (!pictures) emptyList() else list.filter { it.kind == AttachmentKind.Image }.map { a ->
            "data:image/jpeg;base64," + java.util.Base64.getEncoder().encodeToString(a.file.readBytes())
        }
        return Attached(text, images)
    }
}

/**
 * The files the user attaches in a chat, kept on the phone only: a picture made small enough
 * to send (its longer side at most [MAX_SIDE]), a PDF's first pages as pictures, a text file's
 * or a Word document's words. Nothing is read until the user picks it, and nothing leaves the phone until the message
 * is sent. Staged files wait in `attachments/staged`; a sent message's are under its id.
 */
class AttachmentStore(context: Context) : AttachmentSource {
    private val app = context.applicationContext
    private val root = File(app.filesDir, "attachments")
    private val staging = File(root, "staged")

    /** Reads what [uri] points to into staged attachments; empty when it cannot be read. */
    suspend fun stage(uri: Uri): List<Attachment> = withContext(Dispatchers.IO) {
        runCatching {
            val type = app.contentResolver.getType(uri).orEmpty()
            val name = displayName(uri)
            when {
                type.startsWith("image/") -> listOfNotNull(stageImage(uri, name))
                type == "application/pdf" || name.endsWith(".pdf", ignoreCase = true) -> stagePdf(uri, name)
                type == Docx.MIME || name.endsWith(".docx", ignoreCase = true) -> listOfNotNull(stageDocx(uri, name))
                type.startsWith("text/") || TEXT_ENDINGS.any { name.endsWith(it, ignoreCase = true) } -> listOfNotNull(stageText(uri, name))
                else -> emptyList()
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Copies of a sent message's attachments, staged again for the line being put right: the sent ones stay
     * where they are until the message goes, so putting the change aside loses nothing.
     */
    fun restage(sent: List<Attachment>): List<Attachment> = sent.mapNotNull { a ->
        runCatching {
            staging.mkdirs()
            val copy = File(staging, UUID.randomUUID().toString().take(8) + "-" + a.file.name.substringAfter('-'))
            a.file.copyTo(copy)
            read(copy)
        }.getOrNull()
    }

    /** A staged attachment put back. */
    fun drop(a: Attachment) {
        if (a.file.parentFile == staging) a.file.delete()
    }

    override fun of(id: String): List<Attachment> =
        File(root, id).listFiles().orEmpty().sortedBy { it.name }.mapNotNull(::read)

    override fun keep(id: String, staged: List<Attachment>) {
        if (staged.isEmpty()) return
        val dir = File(root, id).apply { mkdirs() }
        staged.forEachIndexed { i, a -> a.file.renameTo(File(dir, "%02d-".format(i) + a.file.name.substringAfter('-'))) }
    }

    private val born = System.currentTimeMillis()

    /**
     * Removes what messages no longer there brought (a deleted chat's), and anything staged but
     * never sent. Only what is older than this store, so a file being attached now is left alone.
     */
    fun prune(messages: Set<String>) {
        val old = { f: File -> f.lastModified() < born }
        staging.listFiles().orEmpty().filter(old).forEach { it.delete() }
        root.listFiles().orEmpty().forEach { f ->
            if (f != staging && f.name !in messages && old(f)) f.deleteRecursively()
        }
    }

    /** A file for the camera to write into; it is staged like a picked one once taken. */
    fun cameraFile(): File = File(app.cacheDir, "camera").apply { mkdirs() }.let { File(it, "photo.jpg") }

    private fun stageImage(uri: Uri, name: String): Attachment? {
        val bitmap = decode(uri) ?: return null
        val file = newFile(name.substringBeforeLast('.') + ".jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        bitmap.recycle()
        return read(file)
    }

    private fun decode(uri: Uri): Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        // ImageDecoder turns the picture as the camera meant it.
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.contentResolver, uri)) { d, info, _ ->
            val k = max(info.size.width, info.size.height).toFloat() / MAX_SIDE
            if (k > 1) d.setTargetSize((info.size.width / k).toInt(), (info.size.height / k).toInt())
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
    }

    private fun stagePdf(uri: Uri, name: String): List<Attachment> {
        val fd = app.contentResolver.openFileDescriptor(uri, "r") ?: return emptyList()
        return PdfRenderer(fd).use { pdf ->
            val pages = minOf(pdf.pageCount, MAX_PDF_PAGES)
            (0 until pages).mapNotNull { i ->
                pdf.openPage(i).use { page ->
                    val k = MAX_SIDE.toFloat() / max(page.width, page.height)
                    val bitmap = Bitmap.createBitmap((page.width * k).toInt(), (page.height * k).toInt(), Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    // The last page kept says so when the PDF goes on after it.
                    val more = i == pages - 1 && pdf.pageCount > pages
                    val file = newFile(name.substringBeforeLast('.') + " · ${i + 1}" + (if (more) CUT else "") + ".jpg")
                    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
                    bitmap.recycle()
                    read(file)
                }
            }
        }
    }

    private fun stageText(uri: Uri, name: String): Attachment? {
        val words = app.contentResolver.openInputStream(uri)?.use { it.reader().buffered().readText() } ?: return null
        return keepText(name, words)
    }

    /** A Word document's words, kept as a text file is. */
    private fun stageDocx(uri: Uri, name: String): Attachment? {
        val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        return keepText(name, Docx.text(bytes) ?: return null)
    }

    private fun keepText(name: String, words: String): Attachment? {
        if (words.isBlank()) return null
        val file = newFile(name.substringBeforeLast('.') + (if (Clip.over(words, MAX_TEXT)) CUT else "") + ".txt")
        file.writeText(Clip.to(words, MAX_TEXT))
        return read(file)
    }

    private fun newFile(name: String): File {
        staging.mkdirs()
        // The ending is kept whole, with the mark of a cut before it, however long the name.
        val ending = (if (name.substringBeforeLast('.').endsWith(CUT)) CUT else "") + "." + name.substringAfterLast('.')
        val safe = name.removeSuffix(ending).replace(Regex("""[/\\:*?"<>|\n]"""), " ").take(60) + ending
        return File(staging, UUID.randomUUID().toString().take(8) + "-" + safe)
    }

    private fun displayName(uri: Uri): String =
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty().substringAfterLast('/')

    companion object {
        const val MAX_SIDE = 1280
        const val JPEG_QUALITY = 85
        const val MAX_PDF_PAGES = 4
        const val MAX_TEXT = 20_000

        /** Attachments one message may bring. */
        const val MAX_PER_MESSAGE = 6
        private val TEXT_ENDINGS = listOf(".txt", ".md", ".csv")

        /** In a kept file's name, before its ending: only the beginning of what was picked is here. */
        const val CUT = ".cut"

        /** A file's attachment, from the name it was kept under: `<prefix>-<name>.<jpg|txt>`. */
        fun read(file: File): Attachment? {
            val kind = when (file.extension.lowercase()) {
                "jpg" -> AttachmentKind.Image
                "txt" -> AttachmentKind.Text
                else -> return null
            }
            val cut = file.nameWithoutExtension.endsWith(CUT)
            val whole = file.name.substringAfter('-').let { if (cut) it.removeSuffix("$CUT.${file.extension}") + ".${file.extension}" else it }
            val shown = if (kind == AttachmentKind.Image) whole.removeSuffix(".jpg") else whole
            return Attachment(file, kind, shown, cut)
        }
    }
}
