package org.foyue.lotus.core

import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * The times the project's service could not be reached, by day and kind of network, kept on the
 * phone and told to the service the next time it answers (docs/PROMPTS.md). Counts only: no
 * address, no place, nothing said. Whether mainland phones get through is what it is for.
 */
class ReachLog(private val file: File, private val today: () -> String) {
    private val counts = sortedMapOf<String, MutableMap<String, Int>>()
    private var loaded = false

    /** One time it could not be reached over [net] (`wifi`, `mobile` or `other`). */
    @Synchronized
    fun missed(net: String) {
        load()
        val day = counts.getOrPut(today()) { mutableMapOf() }
        day[net] = minOf((day[net] ?: 0) + 1, MAX_A_DAY)
        trim()
        save()
    }

    /** Whether there is anything to tell. */
    @Synchronized
    fun waiting(): Boolean {
        load()
        return counts.isNotEmpty()
    }

    /** Everything kept, taken out to be sent; [putBack] it if sending fails. */
    @Synchronized
    fun take(): Map<String, Map<String, Int>> {
        load()
        val out = counts.mapValues { it.value.toMap() }
        counts.clear()
        save()
        return out
    }

    /** What [take] gave, when it could not be sent, added to anything counted meanwhile. */
    @Synchronized
    fun putBack(days: Map<String, Map<String, Int>>) {
        load()
        days.forEach { (day, nets) ->
            val kept = counts.getOrPut(day) { mutableMapOf() }
            nets.forEach { (net, n) -> kept[net] = minOf((kept[net] ?: 0) + n, MAX_A_DAY) }
        }
        trim()
        save()
    }

    private fun trim() {
        while (counts.size > DAYS) counts.remove(counts.firstKey())
    }

    private fun load() {
        if (loaded) return
        loaded = true
        runCatching {
            if (!file.exists()) return
            file.readLines().forEach { line ->
                val (day, net, n) = line.split(' ').takeIf { it.size == 3 } ?: return@forEach
                val count = n.toIntOrNull()?.takeIf { it > 0 } ?: return@forEach
                if (DAY.matches(day) && net in NETS) counts.getOrPut(day) { mutableMapOf() }[net] = minOf(count, MAX_A_DAY)
            }
            trim()
        }
    }

    private fun save() {
        runCatching {
            val text = counts.flatMap { (day, nets) -> nets.map { (net, n) -> "$day $net $n" } }.joinToString("\n")
            if (text.isEmpty()) file.delete() else file.writeText(text)
        }
    }

    companion object {
        /** The days kept, as many as the service believes. */
        const val DAYS = 14
        const val MAX_A_DAY = 500
        val NETS = setOf("wifi", "mobile", "other")
        private val DAY = Regex("""\d{4}-\d{2}-\d{2}""")

        /**
         * True for a failure that says the service could not be reached (nothing answered, the name
         * not found, the connection cut in its handshake), not a request the app gave up on itself.
         */
        fun unreached(e: IOException): Boolean = when (e) {
            is UnknownHostException, is ConnectException, is NoRouteToHostException, is SSLException -> true
            // Only before anything answered: a slow answer read too long is the service reached.
            is SocketTimeoutException -> e.message.orEmpty().contains("connect", ignoreCase = true)
            else -> false
        }
    }
}
