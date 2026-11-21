package org.foyue.lotus.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * The last time the app closed by itself: what Android said went wrong, kept on the phone in [file]. While 幫助改進蓮寶
 * is on (the first open says so), the next open sends it to the project by itself ([unsent], [markSent]); either way
 * that open offers it once, to send with words of their own as feedback, or to put away.
 */
class CrashNote(private val file: File) {
    private val _last = MutableStateFlow(runCatching { file.takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() } }.getOrNull())
    val last: StateFlow<String?> = _last.asStateFlow()

    /** Notes any crash from now on, then lets Android do what it would have done. */
    fun install(version: String, android: String) {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { file.writeText(describe(version, android, thread.name, error)) }
            before?.uncaughtException(thread, error)
        }
    }

    fun clear() {
        runCatching { file.delete() }
        runCatching { sentMark.delete() }
        _last.value = null
    }

    private val sentMark get() = File(file.path + ".sent")

    /** The crash kept, when it has not yet gone to the project by itself (docs/INSIGHT.md). */
    fun unsent(): String? = _last.value?.takeIf { !sentMark.exists() }

    /** It went: the line on the 蓮寶 page still offers to say more with it, but it is not sent again. */
    fun markSent() {
        runCatching { sentMark.writeText("1") }
    }

    companion object {
        /** As much as is needed to find it: the version, the thread and the trace, cut to what the service keeps. */
        fun describe(version: String, android: String, thread: String, error: Throwable): String {
            val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
            return "版本 $version · $android · $thread\n$trace".take(MAX)
        }

        const val MAX = 16_000
    }
}
