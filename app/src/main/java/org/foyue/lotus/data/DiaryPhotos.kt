package org.foyue.lotus.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.File
import java.util.UUID
import kotlin.math.max

/**
 * The photos of a diary or a free note, kept on the phone under the record's id (`photos/<record>/`), as
 * the user picked them: the file is copied byte for byte, never made smaller or turned into another kind, so
 * nothing of the picture is lost and nothing is made anew. A copy, and not a link to the gallery, because a
 * page should keep its photo when the gallery's is deleted, and a backup should carry it to another phone.
 *
 * Nothing about them is in the database: a page's photos are the files in its folder, in the order they were
 * added (a name begins with when). A photo picked but not saved waits in `photos/staged`. Leaving it there is
 * what a draft needs; one older than two days is let go. A page deleted keeps its folder until the next start
 * (so ↶ brings the photos back with it), and longer while a snapshot that would bring the page back is kept.
 * 蓮寶 never sees them; they leave the phone only in the backup file the user exports.
 */
class DiaryPhotos(private val root: File, private val now: () -> Long = System::currentTimeMillis) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, FOLDER))

    private val staging = File(root, STAGED)

    /** The photos of record [id], in the order they were added. */
    fun of(id: String): List<File> =
        File(root, id).listFiles().orEmpty().filter { NAME.matches(it.name) }.sortedBy { it.name }

    /** A photo staged by its name, from a draft; null when it is no longer there. */
    fun staged(name: String): File? = File(staging, name).takeIf { NAME.matches(name) && it.isFile }

    /** Copies the picture at [uri] as it is into the staged photos; null when it cannot be read or is no picture. */
    fun stage(context: Context, uri: Uri): File? = runCatching {
        val resolver = context.contentResolver
        val ending = endingOf(resolver.getType(uri)) ?: return null
        staging.mkdirs()
        val file = newFile(ending)
        val part = File(file.path + ".part")
        val size = resolver.openInputStream(uri)?.use { input -> part.outputStream().use { input.copyTo(it) } } ?: return null
        if (size <= 0 || size > MAX_BYTES || !part.renameTo(file)) {
            part.delete()
            return null
        }
        file
    }.getOrNull()

    /** Takes the camera's photo, written at [shot], into the staged photos. */
    fun stageShot(shot: File): File? {
        if (!shot.isFile || shot.length() == 0L) return null
        staging.mkdirs()
        val file = newFile("jpg")
        return if (shot.renameTo(file) || runCatching { shot.copyTo(file); shot.delete() }.isSuccess) file else null
    }

    /**
     * Makes [photos] the photos of record [id]: staged ones move under it, and any of its own not among them go.
     * Called once the record itself is saved. With [known], the page's photos as its editor knew them, only those
     * taken off there go: one that came from another phone while it was open is no photo the user took away.
     */
    fun keep(id: String, photos: List<File>, known: Collection<File>? = null) {
        val dir = File(root, id)
        if (photos.isEmpty() && !dir.exists()) return
        dir.mkdirs()
        val names = photos.map { it.name }.toSet()
        val seen = known?.map { it.name }?.toSet()
        photos.filter { it.parentFile != dir }.forEach { f ->
            val target = File(dir, f.name)
            if (!f.renameTo(target)) f.copyTo(target, overwrite = true).also { f.delete() }
        }
        dir.listFiles().orEmpty().filter { it.name !in names && NAME.matches(it.name) && (seen == null || it.name in seen) }.forEach { it.delete() }
        if (dir.listFiles().isNullOrEmpty()) dir.delete()
    }

    private val born = now()

    /**
     * Lets go of the photos of pages no longer there ([records]: those in the database and those a kept
     * snapshot would bring back), and of staged ones two days old. Only what is older than this store.
     */
    fun prune(records: Set<String>) {
        staging.listFiles().orEmpty().filter { now() - it.lastModified() > STAGED_KEPT }.forEach { it.delete() }
        root.listFiles().orEmpty().forEach { f ->
            if (f != staging && f.name !in records && f.lastModified() < born) f.deleteRecursively()
        }
    }

    private fun newFile(ending: String) = File(staging, "%013d-%s.%s".format(now(), UUID.randomUUID().toString().take(8), ending))

    companion object {
        const val FOLDER = "photos"
        const val STAGED = "staged"

        /** Photos one page may hold. */
        const val MAX_PER_PAGE = 20

        /** A picture larger than this is no photo of a page. */
        private const val MAX_BYTES = 64L shl 20
        private const val STAGED_KEPT = 2 * 24 * 60 * 60 * 1000L

        /** A kept photo's name: when, a few letters, and its kind. Backups take nothing else. */
        val NAME = Regex("[0-9]{13}-[0-9a-f]{8}\\.(?:jpg|png|webp|heic|heif|gif)")

        /** The ending a picture of [type] is kept with; null for anything else. */
        fun endingOf(type: String?): String? = when (type?.lowercase()) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic" -> "heic"
            "image/heif" -> "heif"
            "image/gif" -> "gif"
            else -> null
        }

        /**
         * [file] drawn no larger than [side] on its longer side, or with [cover] on its shorter (for a square cut
         * from its middle), the way up the camera meant; null when it cannot be read.
         */
        fun picture(file: File, side: Int, cover: Boolean = false): Bitmap? = runCatching {
            val edge = { w: Int, h: Int -> if (cover) minOf(w, h) else max(w, h) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, info, _ ->
                    val k = edge(info.size.width, info.size.height).toFloat() / side
                    if (k > 1) d.setTargetSize((info.size.width / k).toInt().coerceAtLeast(1), (info.size.height / k).toInt().coerceAtLeast(1))
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                var sample = 1
                while (edge(bounds.outWidth, bounds.outHeight) / (sample * 2) >= side) sample *= 2
                val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
                val turn = when (runCatching { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
                if (turn == 0f) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(turn) }, true)
            }
        }.getOrNull()
    }
}
