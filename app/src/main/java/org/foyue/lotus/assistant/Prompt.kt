package org.foyue.lotus.assistant

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.foyue.lotus.ask.AgentInfo
import org.foyue.lotus.core.HolyDays
import org.foyue.lotus.core.Lunar
import org.foyue.lotus.data.AnswerLength
import org.foyue.lotus.data.SpeakingStyle
import java.time.ZonedDateTime

/**
 * What is true now, sent to the project's service with each request, which puts 蓮寶's
 * instructions together from it (`server/src/prompt.ts`, docs/PROMPTS.md). The instructions
 * themselves are not in the app at all: a service that has no such door answers 404 rather than
 * 蓮寶 answering with no rules.
 */
data class PromptBrief(
    val task: Task = Task.Answer,
    val today: String = "",
    val weekday: String = "",
    /** 農曆…, with a holy day's name, worked out here; the service does not reckon it again. */
    val lunar: String = "",
    val clock: String = "",
    val zone: String = "",
    val categories: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    /** 關於我, those chosen for this question. */
    val about: List<String> = emptyList(),
    /**
     * 實況: what the phone already knows of the user, worked out here with no model ([Living]).
     * Empty while 讓蓮寶了解我 is off, and empty for a phone with nothing in it yet.
     */
    val living: List<String> = emptyList(),
    /**
     * What the phone's own search of the books already turned up for this question, each line a
     * pointer: the article, the paragraph and a few words of it. It saves the round that would have
     * been spent on `search_corpus` — the search runs here, in milliseconds, with no credit — and
     * 蓮寶 goes straight to `read_passage`. A quote still comes from the passage read, never from
     * the line here, so a [n] still points at text the phone checked.
     */
    val found: List<String> = emptyList(),
    /**
     * This question is a 請教 — a point of doctrine, a master, a book, a difficulty in practice — so
     * the service answers it on the model that is careful rather than the one that is quick
     * (docs/PERFORMANCE.md). Set by the phone from the words ([ToolPick.asksScripture]) and by the
     * engine once a round of this question has asked a book at all, so the round that writes the
     * answer is never the quick model's.
     */
    val asking: Boolean = false,
    val scripture: List<Pair<String, String>> = emptyList(),
    val style: SpeakingStyle = SpeakingStyle(),
    val simplified: Boolean = false,
    /** The phone shows the interface in English: answers in English, quotes kept in the books' own Chinese. */
    val english: Boolean = false,
    /** The question's last round, offered no tools. */
    val closing: Boolean = false,
    /**
     * The user's own words from earlier in this talk that no longer fit in what the model is sent
     * (`AssistantEngine.Window`): their own lines, cut short, oldest first. Context only — the
     * service's words say not to read them as just said or to answer them again.
     */
    val earlier: List<String> = emptyList(),
    /**
     * This round goes on with the answer before it, which the model's length ceiling cut off:
     * it writes on from where that one stopped, offered no tools.
     */
    val resume: Boolean = false,
) {
    enum class Task(val key: String) { Answer("answer"), SmallTalk("small_talk"), MemoryKeep("memory_keep"), MemoryTidy("memory_tidy") }

    fun toJson(): JsonObject = buildJsonObject {
        put("v", Prompt.VERSION)
        put("task", task.key)
        put("today", today)
        put("weekday", weekday)
        put("lunar", lunar)
        put("clock", clock)
        put("zone", zone)
        put("categories", buildJsonArray { categories.forEach { add(JsonPrimitive(it)) } })
        put("tags", buildJsonArray { tags.forEach { add(JsonPrimitive(it)) } })
        put("about", buildJsonArray { about.forEach { add(JsonPrimitive(it)) } })
        if (living.isNotEmpty()) put("living", buildJsonArray { living.forEach { add(JsonPrimitive(it)) } })
        if (found.isNotEmpty()) put("found", buildJsonArray { found.forEach { add(JsonPrimitive(it)) } })
        if (asking) put("asking", true)
        put("scripture", buildJsonArray {
            scripture.forEach { (id, source) -> add(buildJsonObject { put("id", id); put("source", source) }) }
        })
        put("length", when (style.length) { AnswerLength.Short -> "short"; AnswerLength.Usual -> "usual"; AnswerLength.Long -> "long" })
        put("points", style.points)
        put("simplified", simplified)
        if (english) put("english", true)
        put("closing", closing)
        if (earlier.isNotEmpty()) put("earlier", buildJsonArray { earlier.forEach { add(JsonPrimitive(it)) } })
        if (resume) put("resume", true)
    }
}

object Prompt {
    /**
     * Which tools the app has, as the service's words name them. A wording change on the service
     * keeps it; a tool added or changed here raises it, with new words on the service first.
     * 6 is the brief's 實況 ([PromptBrief.living]) and the records 蓮寶 now reads whole; 7 the door
     * to 聽, `summarize_period`, and the 定課 target that rides along with `recitation_stats`.
     */
    const val VERSION = 7

    /**
     * What the service's small model says when a greeting turns out to need the whole of 蓮寶;
     * the engine looks for it (`AssistantEngine`), and the web mirrors it (`web/src/lotus.ts`).
     */
    const val HAND_ON = "〔轉〕"

    private val WEEKDAYS = listOf("週一", "週二", "週三", "週四", "週五", "週六", "週日")

    fun brief(
        now: ZonedDateTime,
        tags: List<String>,
        categories: List<String> = emptyList(),
        aboutUser: List<String> = emptyList(),
        scripture: List<AgentInfo> = emptyList(),
        style: SpeakingStyle = SpeakingStyle(),
        /** The phone shows the interface in simplified characters. */
        simplified: Boolean = false,
        /** The phone shows the interface in English. */
        english: Boolean = false,
        /** 實況: the few lines [Living] worked out; empty while 讓蓮寶了解我 is off. */
        living: List<String> = emptyList(),
        /** What the phone's search of the books already found for this question ([PromptBrief.found]). */
        found: List<String> = emptyList(),
        /** This question is a 請教, so the service answers it on the careful model ([PromptBrief.asking]). */
        asking: Boolean = false,
    ): PromptBrief {
        val date = now.toLocalDate()
        val lunar = Lunar.of(date)?.let { l ->
            "農曆" + l.name + (HolyDays.on(l, Lunar.monthLength(date) ?: 30)?.let { "（${it.name}）" } ?: "")
        }.orEmpty()
        return PromptBrief(
            today = date.toString(),
            weekday = WEEKDAYS[date.dayOfWeek.value - 1],
            lunar = lunar,
            clock = "%02d:%02d".format(now.hour, now.minute),
            zone = now.zone.id,
            categories = categories,
            tags = tags,
            about = aboutUser,
            living = living,
            found = found,
            asking = asking,
            scripture = scripture.map { it.agent.id to it.source },
            style = style,
            simplified = simplified,
            english = english,
        )
    }
}
