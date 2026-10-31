package org.foyue.lotus.core

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.foyue.lotus.data.ScriptMode
import java.io.InputStream

/**
 * Converts between simplified and traditional Chinese by longest match over a
 * phrase dictionary, falling back to single characters. Phrases decide the
 * one-to-many cases (发 → 發/髮, 后 → 後/后) by context. [keepBefore] lists
 * characters left as they are when followed by one of the given characters,
 * [keepAfter] those left as they are when preceded by one.
 */
class ScriptTable(
    private val entries: Map<String, String>,
    private val keepBefore: Map<Char, String> = emptyMap(),
    private val keepAfter: Map<Char, String> = emptyMap(),
    /** A second pass over the output, e.g. regional variants. */
    private val then: ScriptTable? = null,
) {
    /** For each first UTF-16 unit, the longest key starting with it. */
    private val longest: Map<Char, Int> = HashMap<Char, Int>().also { m ->
        for (k in entries.keys) m[k[0]] = maxOf(m[k[0]] ?: 0, k.length)
    }

    fun convert(text: String): String {
        if (text.isEmpty()) return text
        val once = convertOnce(text)
        return then?.convert(once) ?: once
    }

    private fun convertOnce(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val keep = keepBefore[text[i]]
            val kept = keepAfter[text[i]]
            if (keep != null && i + 1 < text.length && text[i + 1] in keep || kept != null && i > 0 && text[i - 1] in kept) {
                out.append(text[i])
                i++
                continue
            }
            var len = minOf(longest[text[i]] ?: 0, text.length - i)
            var hit: String? = null
            while (len > 0) {
                // Never split a surrogate pair.
                if (!Character.isHighSurrogate(text[i + len - 1])) {
                    hit = entries[text.substring(i, i + len)]
                    if (hit != null) break
                }
                len--
            }
            if (hit != null) {
                out.append(hit)
                i += len
            } else {
                val step = if (Character.isHighSurrogate(text[i]) && i + 1 < text.length) 2 else 1
                out.append(text, i, i + step)
                i += step
            }
        }
        return out.toString()
    }

    companion object {
        /**
         * Builds a table from OpenCC-format dictionaries (`key<TAB>first second…`),
         * later files overriding earlier ones. Only the first candidate is used.
         */
        fun read(
            sources: Sequence<InputStream>,
            keepBefore: Map<Char, String> = emptyMap(),
            then: ScriptTable? = null,
            keepAfter: Map<Char, String> = emptyMap(),
        ): ScriptTable {
            val map = HashMap<String, String>(65_536)
            for (source in sources) {
                source.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    for (line in lines) {
                        if (line.isBlank() || line.startsWith('#')) continue
                        val tab = line.indexOf('\t')
                        if (tab <= 0) continue
                        val value = line.substring(tab + 1).substringBefore(' ').trim()
                        if (value.isNotEmpty()) map[line.substring(0, tab)] = value
                    }
                }
            }
            return ScriptTable(map, keepBefore, keepAfter, then)
        }
    }
}

/**
 * The bundled conversion tables, loaded on first use. Based on OpenCC's
 * dictionaries, with our own corrections for classical usage (云 "says").
 * See `assets/script/README.md`.
 */
class ChineseScript(
    private val open: (String) -> InputStream,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()
    private var s2t: ScriptTable? = null
    private var t2s: ScriptTable? = null

    suspend fun toTraditional(): ScriptTable = mutex.withLock {
        s2t ?: withContext(io) { load(S2T, S2T_KEEP, S2T_KEEP_AFTER, then = load(S2T_VARIANTS)) }.also { s2t = it }
    }

    suspend fun toSimplified(): ScriptTable = mutex.withLock {
        t2s ?: withContext(io) { load(T2S) }.also { t2s = it }
    }

    /** A converter for [mode]; [ScriptDisplay.Source] needs no tables. */
    suspend fun display(mode: ScriptMode): ScriptDisplay = when (mode) {
        ScriptMode.Source -> ScriptDisplay.Source
        ScriptMode.Traditional -> ScriptDisplay(mode, toTraditional())
        ScriptMode.Simplified -> ScriptDisplay(mode, toSimplified())
    }

    /**
     * Words the code holds in traditional characters (lunar names, holy days, the built-in phrases,
     * the service's messages), as the interface is lettered: simplified when the phone reads the
     * simplified strings (`values-b+zh+Hans`), as they are otherwise.
     */
    suspend fun forInterface(simplified: Boolean): ScriptDisplay =
        if (simplified) ScriptDisplay(ScriptMode.Simplified, toSimplified()) else ScriptDisplay.Source

    /** The query as typed plus its simplified and traditional forms, for searching text in either script. */
    suspend fun variants(query: String): List<String> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return listOf(q, toSimplified().convert(q), toTraditional().convert(q)).distinct()
    }

    private fun load(
        files: List<String>,
        keep: Map<Char, String> = emptyMap(),
        keepAfter: Map<Char, String> = emptyMap(),
        then: ScriptTable? = null,
    ): ScriptTable = ScriptTable.read(files.asSequence().map { open("$DIR/$it") }, keep, then, keepAfter)

    companion object {
        const val DIR = "script"
        val S2T = listOf("STCharacters.txt", "STPhrases.txt", "LotusSTPhrases.txt")

        /** Traditional output uses Taiwan's standard characters (為, 裡, 眾), as OpenCC's s2tw does. */
        val S2T_VARIANTS = listOf("TWVariants.txt", "LotusTWVariants.txt")
        val T2S = listOf("TSCharacters.txt", "TSPhrases.txt")

        /**
         * In classical text 云 before a comma, colon or opening quote almost always
         * introduces a quotation ("經云：…"), not a cloud. Cloud words such as 烏雲 and
         * 浮雲 are matched as phrases first, so they are unaffected.
         */
        val S2T_KEEP = mapOf('云' to "，：:,“\"「『‘")

        /** 云 "says" after the one who says it, wherever the quotation runs on ("汝云大千", "彼云法界", "佛經云"). */
        val S2T_KEEP_AFTER = mapOf('云' to "汝彼經经論论偈書书傳传記记諺谚疏鈔钞師师祖佛或皆乃即常每嘗尝")
    }
}

/** Scripture text as the user chose to see it. Use it for display only; quotes and searches keep the source text. */
@Immutable
class ScriptDisplay(val mode: ScriptMode, private val table: ScriptTable?) {
    private val cache = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 512
    }

    operator fun invoke(text: String): String {
        val t = table ?: return text
        if (text.isEmpty()) return text
        synchronized(cache) { cache[text]?.let { return it } }
        val converted = t.convert(text)
        synchronized(cache) { cache[text] = converted }
        return converted
    }

    override fun equals(other: Any?) = other is ScriptDisplay && other.mode == mode && other.table === table
    override fun hashCode() = mode.hashCode()

    companion object {
        val Source = ScriptDisplay(ScriptMode.Source, null)
    }
}

val LocalScript = staticCompositionLocalOf { ScriptDisplay.Source }

/** Traditional words held in code, in the interface's script; see [ChineseScript.forInterface]. */
val LocalInterfaceScript = staticCompositionLocalOf { ScriptDisplay.Source }
