package org.foyue.lotus.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File

/**
 * How the app is used, counted on the phone by day for the project (docs/INSIGHT.md; told once on the first open, and
 * turned off in 設定): which pages were opened and how long each tab was in sight. Names of pages and the books and
 * series they show, and numbers; never what anyone wrote, said or kept. [AppContainer.reportUsage] sends the kept
 * days, which the service takes as each day's totals, so sending twice never counts twice.
 */
class UsageLog(
    private val file: File,
    private val today: () -> String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val hour: () -> Int = { java.time.LocalTime.now().hour },
) {
    private val days = sortedMapOf<String, MutableMap<String, Int>>()
    private var loaded = false
    private var dirty = false
    private var showing: String? = null
    private var since = 0L

    /** One more of [key] today; a key that would not do is passed over. */
    @Synchronized
    fun count(key: String, n: Int = 1) {
        if (!KEY.matches(key) || n <= 0) return
        load()
        val day = days.getOrPut(today()) { mutableMapOf() }
        if (key !in day && day.size >= MAX_KEYS) return
        day[key] = minOf((day[key] ?: 0) + n, MAX_COUNT)
        trim()
        dirty = true
    }

    /**
     * How long one round of a question took, in buckets ([BUCKETS]): `chat.first:3s` is a round whose
     * first word came between two and three seconds, `chat.done:8s` one that finished between five and
     * eight. [kind] tells a 請教 from anything else, since they are not the same question
     * (`chat.ask.first:5s`), and [tools] whether the round was spent asking for a tool rather than
     * writing. Counts only: nothing of the question or the answer is kept or sent (docs/INSIGHT.md),
     * and it is all there is to go on until the figures are in (docs/PERFORMANCE.md).
     */
    fun round(kind: String, toFirstWord: Long, toLast: Long, tools: Boolean) {
        if (!KIND.matches(kind)) return
        count("chat.$kind.first:${bucket(toFirstWord)}")
        count("chat.$kind.done:${bucket(toLast)}")
        if (tools) count("chat.$kind.tools")
    }

    /** The app has come onto the screen: once more today, and at this hour of the phone's own clock (`hour:07`). */
    fun opened() {
        count("app.open")
        // Digits as ASCII whatever the phone's language, or the key would not be one.
        count(String.format(java.util.Locale.ROOT, "hour:%02d", hour().coerceIn(0, 23)))
    }

    /** [tab] is in sight from now: the time the last one was in sight is added to it. */
    @Synchronized
    fun showing(tab: String?) {
        val now = clock()
        showing?.let { was -> addTime(was, now) }
        showing = tab
        since = now
    }

    /** The app has left the screen: the tab that was in sight stops counting. */
    @Synchronized
    fun away() {
        showing?.let { addTime(it, clock()) }
        since = clock()
    }

    /** The app is back: the tab in sight counts again from now. */
    @Synchronized
    fun back() {
        since = clock()
    }

    private fun addTime(tab: String, now: Long) {
        val seconds = ((now - since) / 1000).toInt()
        // A clock turned back, or hours "in sight" with the phone asleep, says nothing true.
        if (seconds in 1..MAX_SITTING) count("secs:$tab", seconds)
        since = now
    }

    /** The days kept, as they stand. */
    @Synchronized
    fun snapshot(): Map<String, Map<String, Int>> {
        load()
        return days.mapValues { it.value.toMap() }
    }

    /** What was counted, written to the phone; called now and then and when the app leaves the screen. */
    @Synchronized
    fun save() {
        if (!dirty) return
        dirty = false
        runCatching {
            val text = buildJsonObject {
                days.forEach { (day, counts) -> put(day, buildJsonObject { counts.forEach { (k, v) -> put(k, v) } }) }
            }.toString()
            file.writeText(text)
        }
    }

    private fun trim() {
        while (days.size > DAYS) days.remove(days.firstKey())
    }

    private fun load() {
        if (loaded) return
        loaded = true
        runCatching {
            if (!file.exists()) return
            val o = Json.parseToJsonElement(file.readText()) as? JsonObject ?: return
            o.forEach { (day, counts) ->
                if (!DAY.matches(day)) return@forEach
                val kept = days.getOrPut(day) { mutableMapOf() }
                (counts as? JsonObject)?.forEach { (k, v) ->
                    val n = runCatching { v.jsonPrimitive.intOrNull }.getOrNull()
                    if (KEY.matches(k) && n != null && n > 0) kept[k] = n
                }
            }
            trim()
        }
    }

    companion object {
        /** As many days as one report carries. */
        const val DAYS = 14
        const val MAX_KEYS = 250
        const val MAX_COUNT = 1_000_000
        /** Four hours: longer than that "in sight" is a phone left on a table. */
        const val MAX_SITTING = 4 * 3600
        /** The service's own rule for a name. */
        val KEY = Regex("""[a-z0-9][a-z0-9_.:-]{0,63}""")
        private val KIND = Regex("""[a-z]{1,12}""")

        /**
         * The seconds a round is counted in: its bucket is the first of these it is within, and
         * `over` past the last. Few enough that one phone's days stay well inside [MAX_KEYS].
         */
        private val BUCKETS = listOf(1, 2, 3, 5, 8, 15, 30)

        /** Which bucket [ms] falls in, as its own name (`3s`, `over`). */
        fun bucket(ms: Long): String {
            val seconds = ms / 1000.0
            return BUCKETS.firstOrNull { seconds <= it }?.let { "${it}s" } ?: "over"
        }
        private val DAY = Regex("""\d{4}-\d{2}-\d{2}""")

        /** An id made into a name the service keeps: lower case, and what it cannot hold left out. */
        fun keyOf(prefix: String, id: String): String? =
            "$prefix:${id.lowercase()}".takeIf { KEY.matches(it) }
    }
}
