package org.foyue.lotus.assistant

import android.os.SystemClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import org.foyue.lotus.data.ListenMemory
import org.foyue.lotus.feature.listen.ListenCatalog
import org.foyue.lotus.feature.listen.ListenPlayer
import org.foyue.lotus.feature.listen.ListenSeries
import org.foyue.lotus.feature.listen.LiveSchedule
import org.foyue.lotus.feature.listen.resumeFrom

/**
 * 蓮寶's hands on 聽: it finds a recording, plays it, stops it, sets it to stop. Nothing here touches the journal
 * or anything kept, so it is done at once, as a hand on the player would, and the small bar over the tabs is
 * there to show it. Listening is never counted, and nothing here says how much was heard.
 */
class ListenTools(
    private val catalog: ListenCatalog,
    private val player: ListenPlayer,
    private val memory: Flow<ListenMemory>,
    /** A name as typed and in either script, so 阿彌陀經 finds 《佛说阿弥陀经》. */
    private val variants: suspend (String) -> List<String>,
) : AssistantTools {

    /**
     * 聽's tools go only with a question that points at them, or while something is playing (so 下一集
     * works): on most questions they are about 3,000 characters of prefill that would never be used
     * ([ToolPick], docs/PERFORMANCE.md).
     */
    override suspend fun specsFor(latest: String): List<ToolSpec> =
        if (ToolPick.listen(latest) || player.state.value.episode != null) specs else emptyList()

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            FIND,
            "在「聽」裡找錄音：大安法師講經、問答、講座、故事、傳記、有聲書、佛號與課誦，也看現在正在播什麼。" +
                "返回系列的 id、名稱、類別、有幾講、多長，和用戶上次聽到哪裡。不填 text 就列出全部系列。只在手機上找。",
            schema(
                listOf(),
                "text" to string("系列名稱裡的詞，例如「阿彌陀經」「佛號」「印光大師」；繁簡都可以"),
                "kind" to string("只要這一類", KINDS),
            ),
        ),
        ToolSpec(
            PLAY,
            "在「聽」裡播放：一個系列從某一講開始，或晝夜六時（series 填 channel，按中國時間排好的節目，從正在播的地方接上）。" +
                "不必先問用戶，直接播。可同時定時：幾分鐘後停，或這一講播完就停。",
            schema(
                listOf("series"),
                "series" to string("find_recordings 返回的系列 id，或 channel（晝夜六時）"),
                "part" to integer("第幾集（從 1 起；講經的第幾講就是第幾集）；不填就接著上次聽到的那一集，沒聽過就從第 1 集"),
                "from_start" to boolean("從這一講的開頭播；不填就接著上次聽到的地方"),
                "stop_after_minutes" to integer("幾分鐘後停（5–180），最後幾秒慢慢變小聲"),
                "stop_at_end_of_part" to boolean("這一講播完就停"),
            ),
        ),
        ToolSpec(
            CONTROL,
            "控制正在聽的：暫停、繼續、下一講、上一講、定時停止（幾分鐘後，或這一講播完）、取消定時。晝夜六時不能換講。",
            schema(
                listOf("action"),
                "action" to string("要做的事", ACTIONS),
                "minutes" to integer("action 是 stop_after_minutes 時：幾分鐘後停（5–180）"),
            ),
        ),
    )

    private val names = specs.map { it.name }.toSet()

    override fun needsConfirmation(name: String): Boolean = false

    /** 暫停, 繼續播放, 下一集: done on the phone, with no model and no credit, when it plainly fits what is on. */
    override fun onPhone(text: String): ToolCall? {
        val action = listenCommandOf(text) ?: return null
        val s = player.state.value
        val fits = when (action) {
            PAUSE -> s.playing
            RESUME -> s.episode != null && !s.playing
            else -> s.episode != null && s.live == null
        }
        if (!fits) return null
        val args = buildJsonObject { put("action", action) }
        return ToolCall("phone-" + java.util.UUID.randomUUID(), CONTROL, args.toString())
    }

    override fun saidOnPhone(call: ToolCall, outcome: String): String? {
        if (Outcome.statusOf(outcome) != Outcome.DONE) {
            return runCatching { (Json.parseToJsonElement(outcome) as JsonObject).text("reason") }.getOrNull() ?: "沒有做成。"
        }
        val action = runCatching { (Json.parseToJsonElement(call.arguments) as JsonObject).text("action") }.getOrNull()
        val s = player.state.value
        val title = s.series?.title.orEmpty()
        return when (action) {
            PAUSE -> "好，暫停了。"
            RESUME -> if (s.live != null) "好，晝夜六時接著播。" else "好，接著播$title。"
            NEXT, PREVIOUS -> "好，$title 第 ${s.index + 1} 集。"
            else -> null
        }
    }

    override suspend fun propose(call: ToolCall): Preview = throw ToolArgumentException("${call.name} 不需要確認")

    override suspend fun execute(call: ToolCall): String = try {
        require(call.name in names)
        val a = runCatching { Json.parseToJsonElement(call.arguments.ifBlank { "{}" }) as JsonObject }
            .getOrElse { throw ToolArgumentException("參數不是有效的 JSON 物件") }
        when (call.name) {
            FIND -> find(a.text("text"), a.text("kind"))
            PLAY -> play(a)
            else -> control(a)
        }
    } catch (e: ToolArgumentException) {
        Outcome.error(e.message ?: "參數有誤")
    }

    private suspend fun series(): List<ListenSeries> {
        catalog.series.value?.takeIf { it.isNotEmpty() }?.let { return it }
        catalog.load()
        return catalog.series.value?.takeIf { it.isNotEmpty() } ?: throw ToolArgumentException("「聽」的目錄現在讀不到（可能沒有網絡），請稍後再試")
    }

    private suspend fun find(text: String?, kind: String?): String {
        val all = series()
        val words = text?.let { variants(it) }.orEmpty()
        val found = matchSeries(all, words, kind?.let { k -> variants(k) }.orEmpty()).take(MAX_FOUND)
        val places = memory.first().places
        val s = player.state.value
        return buildJsonObject {
            put("now", nowOf())
            put("series", buildJsonArray {
                found.forEach { one ->
                    add(buildJsonObject {
                        put("id", one.id)
                        put("title", one.title)
                        put("kind", one.cat)
                        put("recordings", one.episodes.size)
                        put("hours", "%.1f".format(one.totalDur / 3600.0))
                        places[one.id]?.let { p ->
                            val i = one.episodes.indexOfFirst { it.key == p.key }
                            if (i >= 0) put("left_at", "第 ${i + 1} 集（${one.episodes[i].title}）的 ${clock(p.at)}")
                        }
                    })
                }
            })
            if (found.isEmpty()) put("note", "沒有找到；不填 text 可列出全部系列")
            put("channel", "晝夜六時（series 填 channel）：按中國時間不停播放，講經、故事、問答、佛號依時段輪替" + if (s.live != null) "，現在正在聽" else "")
        }.toString()
    }

    private suspend fun play(a: JsonObject): String {
        val id = a.text("series") ?: throw ToolArgumentException("需要 series")
        val all = series()
        val minutes = a.int("stop_after_minutes")?.also { if (it !in 5..180) throw ToolArgumentException("stop_after_minutes 需要 5–180") }
        val atEnd = a.bool("stop_at_end_of_part") == true
        val started: Boolean
        val said: String
        if (id == CHANNEL) {
            val schedule = LiveSchedule(all)
            if (schedule.empty) throw ToolArgumentException("晝夜六時現在沒有節目")
            started = player.playAsked(null, 0, 0, schedule)
            said = "晝夜六時"
        } else {
            val one = all.firstOrNull { it.id == id } ?: throw ToolArgumentException("沒有 id 為 $id 的系列；先用 find_recordings 找")
            val place = memory.first().places[one.id]
            val placed = place?.let { p -> one.episodes.indexOfFirst { it.key == p.key } }?.takeIf { it >= 0 }
            val index = a.int("part")?.let {
                if (it !in 1..one.episodes.size) throw ToolArgumentException("${one.title} 只有 ${one.episodes.size} 集")
                it - 1
            } ?: placed ?: 0
            // Where the user left that part, a few seconds back; another part, or asked to, from its start.
            val from = if (a.bool("from_start") != true && index == placed) resumeFrom(place.at) else 0L
            started = player.playAsked(one, index, from)
            said = "${one.title} 第 ${index + 1} 集（${one.episodes[index].title}）" + if (from > 0) "，從 ${clock(from)} 接著" else "，從頭"
        }
        if (!started) {
            return Outcome.done(
                "playing" to "not yet",
                "note" to "手機正在用流動數據：已請用戶確認要不要用流動數據播放（$said），按了才會播；定時還沒設。只要簡短說一句。",
            )
        }
        val timer = when {
            atEnd -> { player.onPlayer { setStopAtEnd(true) }; "這一講播完就停" }
            minutes != null -> { player.onPlayer { setSleep(minutes) }; "$minutes 分鐘後停" }
            else -> null
        }
        return Outcome.done(*listOfNotNull("playing" to said, timer?.let { "timer" to it }).toTypedArray())
    }

    private suspend fun control(a: JsonObject): String {
        val action = a.text("action") ?: throw ToolArgumentException("需要 action")
        val s = player.state.value
        val on = s.episode != null
        if (!on && action != RESUME) return Outcome.error("現在沒有在聽什麼")
        when (action) {
            PAUSE -> player.onPlayer { if (state.value.playing) toggle() }
            RESUME -> {
                if (on && s.playing) return Outcome.done("note" to "已經在播")
                if (on && s.series != null) {
                    // Taken up where it is; the channel is taken up at whatever is on by then.
                    player.onPlayer { toggle() }
                    player.onPlayer { markAsked() }
                } else {
                    val last = memory.first().last ?: return Outcome.error("沒有上次聽的；請用 find_recordings 找，再用 play_recording 播")
                    return play(buildJsonObject { put("series", last) })
                }
            }
            NEXT, PREVIOUS -> {
                if (s.live != null) return Outcome.error("晝夜六時不能換講")
                val to = s.index + if (action == NEXT) 1 else -1
                val series = s.series ?: return Outcome.error("現在沒有在聽什麼")
                if (to !in series.episodes.indices) return Outcome.error(if (action == NEXT) "這已是最後一集" else "這已是第一集")
                player.playAsked(series, to, 0)
            }
            SLEEP -> {
                val m = a.int("minutes") ?: throw ToolArgumentException("需要 minutes")
                if (m !in 5..180) throw ToolArgumentException("minutes 需要 5–180")
                player.onPlayer { setSleep(m) }
            }
            AT_END -> player.onPlayer { setStopAtEnd(true) }
            CANCEL -> player.onPlayer { setSleep(null); setStopAtEnd(false) }
            else -> throw ToolArgumentException("action 只能是 ${ACTIONS.joinToString()}")
        }
        return Outcome.done("now" to nowOf().toString())
    }

    /** What is on, as the player shows it. */
    private fun nowOf(): JsonObject {
        val s = player.state.value
        val series = s.series
        val episode = s.episode
        return buildJsonObject {
            if (series == null || episode == null) {
                put("playing", false)
                return@buildJsonObject
            }
            put("playing", s.playing)
            s.live?.let { put("channel", "晝夜六時 · " + WATCHES.getOrElse(it) { "" }) }
            put("series", series.title)
            put("series_id", series.id)
            put("recording", "第 ${s.index + 1} 集，共 ${series.episodes.size} 集（${episode.title}）")
            put("at", clock(s.positionMs) + " / " + clock(s.durationMs))
            s.sleepEnds?.let { put("timer", "約 ${((it - SystemClock.elapsedRealtime()) / 60_000).coerceAtLeast(1)} 分鐘後停") }
            if (s.stopAtEnd) put("timer", "這一講播完就停")
        }
    }

    companion object {
        const val FIND = "find_recordings"
        const val PLAY = "play_recording"
        const val CONTROL = "control_playback"
        const val CHANNEL = "channel"

        const val PAUSE = "pause"
        const val RESUME = "resume"
        const val NEXT = "next"
        const val PREVIOUS = "previous"
        const val SLEEP = "stop_after_minutes"
        const val AT_END = "stop_at_end_of_part"
        const val CANCEL = "cancel_timer"
        val ACTIONS = listOf(PAUSE, RESUME, NEXT, PREVIOUS, SLEEP, AT_END, CANCEL)

        /** The kinds as the catalog names them. */
        val KINDS = listOf("讲经", "问答", "讲座", "诗偈", "故事", "传记", "有声书", "课诵")

        private const val MAX_FOUND = 12

        /** The six watches as the channel names them, 0 晨朝 to 5 後夜. */
        private val WATCHES = listOf("晨朝", "日中", "日沒", "初夜", "中夜", "後夜")

        private fun clock(ms: Long): String {
            val m = ms / 60_000
            return if (m >= 60) "%d:%02d:%02d".format(m / 60, m % 60, ms / 1000 % 60) else "%d:%02d".format(m, ms / 1000 % 60)
        }

        private fun JsonObject.text(name: String): String? =
            (this[name] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

        private fun JsonObject.int(name: String): Int? = (this[name] as? JsonPrimitive)?.let { it.intOrNull ?: it.content.trim().toIntOrNull() }

        private fun JsonObject.bool(name: String): Boolean? = (this[name] as? JsonPrimitive)?.let { it.booleanOrNull ?: it.content.trim().toBooleanStrictOrNull() }

        private fun schema(required: List<String>, vararg props: Pair<String, JsonObject>) = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject { props.forEach { (k, v) -> put(k, v) } })
            put("required", JsonArray(required.map { JsonPrimitive(it) }))
        }

        private fun string(description: String, options: List<String>? = null) = buildJsonObject {
            put("type", "string")
            put("description", description)
            if (options != null) put("enum", JsonArray(options.map { JsonPrimitive(it) }))
        }

        private fun integer(description: String) = buildJsonObject {
            put("type", "integer")
            put("description", description)
        }

        private fun boolean(description: String) = buildJsonObject {
            put("type", "boolean")
            put("description", description)
        }
    }
}

/**
 * What a short sentence plainly asks of the player, or null: 暫停, an explicit 繼續播放 (a bare 繼續 may well mean
 * the answer should go on), 下一集, 上一集. Only the whole sentence counts, with a 請, 幫我 or 吧 about it.
 */
internal fun listenCommandOf(text: String): String? {
    val core = text.filterNot { it in "，。！？、,.!?~～ 　「」\"" }
        .removePrefix("蓮寶").removePrefix("莲宝")
        .replace(Regex("^(請|请|幫我|帮我|麻煩|麻烦|先)+"), "")
        .replace(Regex("(一下|吧|啊|呀|了|好嗎|好吗|謝謝|谢谢)+$"), "")
    return when (core) {
        "暫停", "暂停", "暫停播放", "暂停播放", "停止播放", "停", "停下", "停一停" -> ListenTools.PAUSE
        "繼續播放", "继续播放", "繼續放", "继续放", "繼續聽", "继续听", "接著聽", "接着听", "接著放", "接着放", "接著播", "接着播" -> ListenTools.RESUME
        "下一集", "下一講", "下一讲", "播下一集", "放下一集" -> ListenTools.NEXT
        "上一集", "上一講", "上一讲", "播上一集", "放上一集" -> ListenTools.PREVIOUS
        else -> null
    }
}

/** A title as it is compared: without its book marks, brackets, dots and spaces. */
private fun bare(s: String): String = s.filterNot { it in "《》〈〉「」（）()·・ 　" }

/**
 * The series whose title holds any of [words] (as typed and in either script), the title that is just that word
 * first, then those it is part of; with no words, all of them. [kinds] keeps only those of that kind.
 */
internal fun matchSeries(all: List<ListenSeries>, words: List<String>, kinds: List<String> = emptyList()): List<ListenSeries> {
    val inKind = if (kinds.isEmpty()) all else all.filter { it.cat in kinds }
    val wanted = words.map(::bare).filter { it.isNotEmpty() }
    if (wanted.isEmpty()) return inKind
    return inKind.mapNotNull { one ->
        val title = bare(one.title)
        when {
            wanted.any { it == title } -> one to 0
            wanted.any { title.contains(it) } -> one to 1
            else -> null
        }
    }.sortedBy { it.second }.map { it.first }
}
