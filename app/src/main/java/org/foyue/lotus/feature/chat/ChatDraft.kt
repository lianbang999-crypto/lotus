package org.foyue.lotus.feature.chat

import java.io.File
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * What the user wrote in a conversation's box and has not sent, kept on the phone as it is written, so a line
 * is still there after the app was closed, as a diary's page is ([org.foyue.lotus.feature.journal.DiaryDrafts]).
 * One line to a conversation, the latest [MOST] conversations; never sent anywhere, cleared once sent or emptied.
 * Reads and writes are short and on the caller's thread.
 */
class ChatDrafts(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val shape = MapSerializer(String.serializer(), String.serializer())

    private fun all(): Map<String, String> = runCatching {
        if (file.exists()) json.decodeFromString(shape, file.readText()) else emptyMap()
    }.getOrDefault(emptyMap())

    /** The words waiting in conversation [key]'s box, or none. */
    fun read(key: String): String? = all()[key]?.takeIf { it.isNotBlank() }

    /** Keeps [words] for [key] (none, when blank), written whole to a side file first, then moved over. */
    fun write(key: String, words: String) {
        val before = all()
        if (words.isBlank() && key !in before) return
        if (before[key] == words) return
        // The newest last, so the oldest are the ones let go past [MOST].
        val next = (before - key).let { if (words.isBlank()) it else it + (key to words) }.entries.toList().takeLast(MOST).associate { it.key to it.value }
        runCatching {
            if (next.isEmpty()) {
                file.delete()
                return
            }
            val side = File(file.parentFile, file.name + ".new")
            side.writeText(json.encodeToString(shape, next))
            if (!side.renameTo(file)) {
                file.delete()
                side.renameTo(file)
            }
        }
    }

    companion object {
        /** How many conversations keep an unsent line. */
        const val MOST = 20

        /** The box's key: 蓮寶's main conversation, a kept conversation, a book's one, or a new side chat. */
        fun keyOf(main: Boolean, threadId: String?, agentId: String, lotus: Boolean): String = when {
            main -> "main"
            threadId != null -> "thread:$threadId"
            !lotus -> "book:$agentId"
            else -> "new"
        }
    }
}
