package org.foyue.lotus.feature.journal

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The words of a diary (or a free note) not yet saved, kept on the phone as they are written, so that a page is not
 * lost when the app is closed or stopped before 保存. One at a time: the page being written. [key] says which page:
 * a kept record's id, or a new one's day and kind. It is never sent anywhere and is cleared once saved or let go.
 */
@Serializable
data class DiaryDraft(
    val key: String,
    val title: String,
    val body: String,
    /** The page's photos by name, those picked and not yet saved among them; older drafts have none. */
    val photos: List<String> = emptyList(),
    /**
     * The day the page was set to, which a diary's title chooses and which is not the day it was
     * opened on ([key] holds that one). Older drafts have none, and keep the day they open on.
     */
    val day: String? = null,
) {
    companion object {
        /** The key of a kept record's page, or of a new page on [day] of [kind]. */
        fun keyOf(recordId: String?, day: String, kind: String): String = recordId ?: "new:$kind:$day"
    }
}

/** Where the one draft lives: a small file beside the app's own data. Reads and writes are short and on the caller's thread. */
class DiaryDrafts(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }

    /** The draft for [key], if there is one with words or photos in it. */
    fun read(key: String): DiaryDraft? = runCatching {
        if (!file.exists()) return null
        json.decodeFromString(DiaryDraft.serializer(), file.readText()).takeIf { it.key == key && (it.body.isNotBlank() || it.photos.isNotEmpty()) }
    }.getOrNull()

    /** Keeps [draft], in place of any other: written whole to a side file first, then moved over, so a stop midway keeps the last. */
    fun write(draft: DiaryDraft) {
        runCatching {
            val next = File(file.parentFile, file.name + ".new")
            next.writeText(json.encodeToString(DiaryDraft.serializer(), draft))
            if (!next.renameTo(file)) {
                file.delete()
                next.renameTo(file)
            }
        }
    }

    /** Lets go of the draft for [key]; another page's draft is left as it is. */
    fun clear(key: String) {
        runCatching {
            if (!file.exists()) return
            val kept = json.decodeFromString(DiaryDraft.serializer(), file.readText())
            if (kept.key == key) file.delete()
        }.onFailure { file.delete() }
    }
}
