package org.foyue.lotus.assistant

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.Repeat

/** What a confirmation card shows: the record as it will be, and as it was for a change. */
@Serializable
data class Preview(
    val action: Action,
    val type: String? = null,
    val title: String = "",
    val body: String = "",
    val date: String? = null,
    val time: Int? = null,
    val repeat: Repeat = Repeat.None,
    /** The last day a repeating record occurs on; null when it repeats without end. */
    val repeatUntil: String? = null,
    val remindBefore: Int? = null,
    val tags: List<String> = emptyList(),
    /** Whether the assistant may read the record afterwards. */
    val aiReadable: Boolean = true,
    /** The record before an update. */
    val before: Preview? = null,
    /** The record changed, marked or deleted; null for a new one. */
    val id: String? = null,
    /** Items already on that day that look the same, so the user can avoid a duplicate. */
    val similar: List<String> = emptyList(),
    /** A category id; null for 未分類. */
    val category: String? = null,
    /** For a change to a repeating record: the day it takes effect from; earlier days stay. Null for every day. */
    val from: String? = null,
    /** When an event ends that day, and the last day of one of several days. */
    val endTime: Int? = null,
    val endDate: String? = null,
    /** For a deletion: the one day of a repeating record that goes, the rule going on. */
    val only: String? = null,
    /** A to-do on no day, kept only in the list of what is not done. */
    val undated: Boolean = false,
    /** For [Action.Count]: how many the user said they recited, in the 功課's own unit. */
    val count: Int? = null,
    /** For [Action.Count]: that 功課's unit as it is kept (`sheng`, `bian`, `bai`, `own:<word>`), so the card says it in words. */
    val unit: String? = null,
) {
    /**
     * [Send]: words going out of the phone, such as a web search, held for a yes.
     * [Count]: a count the user said themselves, going onto a 功課's day.
     */
    enum class Action { Create, Update, Delete, MarkDone, MarkUndone, Send, Count }

    /** The card once the user adjusted it in the editor and saved: it shows what was written. */
    fun savedAs(r: Record, tags: List<String>) = copy(
        type = r.type,
        title = r.title,
        body = r.body,
        date = r.date,
        time = r.time,
        endTime = r.endTime,
        endDate = r.endDate,
        repeat = r.repeat,
        repeatUntil = r.repeatUntil,
        remindBefore = r.remindBefore,
        tags = tags,
        aiReadable = r.aiReadable,
        id = r.id,
        similar = emptyList(),
        category = r.category,
        from = null,
        undated = r.undated,
    )
}

/**
 * A card the user chose to adjust in the editor before saving. Saving there
 * answers the card; leaving the editor keeps it open.
 */
data class AssistantDraft(val threadId: String, val callId: String, val preview: Preview)

/** A tool call as kept with the answer that made it, with its card when it needs the user's yes. */
@Serializable
data class StoredCall(
    val call: ToolCall,
    val preview: Preview? = null,
    /** Made on the phone from a plain sentence ([AssistantTools.onPhone]); its answer is finished there too. */
    val onPhone: Boolean = false,
)

/** How a tool call ended, as kept in its outcome message and as told to the model. */
object Outcome {
    const val DONE = "done"
    const val DECLINED = "declined"
    const val ERROR = "error"

    fun done(vararg fields: Pair<String, String>): String = buildJsonObject {
        put("status", DONE)
        fields.forEach { (k, v) -> put(k, v) }
    }.toString()

    fun declined(reason: String): String = buildJsonObject {
        put("status", DECLINED)
        put("reason", reason)
    }.toString()

    fun error(reason: String): String = buildJsonObject {
        put("status", ERROR)
        put("reason", reason)
    }.toString()

    /**
     * A card's outcome after the user's yes, saying so in words: a bare "done" left the model
     * asking the user to tap 確認 on a card already confirmed. Anything else passes unchanged.
     */
    fun confirmed(result: String): String {
        val o = runCatching { Json.parseToJsonElement(result) as? JsonObject }.getOrNull() ?: return result
        if (o["status"]?.jsonPrimitive?.content != DONE) return result
        return JsonObject(o + ("confirmed" to JsonPrimitive(CONFIRMED))).toString()
    }

    /** What [confirmed] tells the model. */
    const val CONFIRMED = "用戶已在卡片上按了確認，已經寫好；不要再請用戶確認"

    /** The status of a changing tool's outcome; null for a reading tool's plain result. */
    fun statusOf(result: String): String? =
        runCatching { (Json.parseToJsonElement(result) as? JsonObject)?.get("status")?.jsonPrimitive?.content }.getOrNull()
}

/**
 * Several sets of tools as one: each call goes to the set that names it. What is asked of all of them (a sentence
 * done on the phone, small talk) goes to each in turn.
 */
class ToolBox(private val parts: List<AssistantTools>) : AssistantTools {
    override val specs: List<ToolSpec> get() = parts.flatMap { it.specs }

    override suspend fun specsFor(latest: String): List<ToolSpec> = parts.flatMap { it.specsFor(latest) }

    private fun of(name: String): AssistantTools = parts.firstOrNull { p -> p.specs.any { it.name == name } } ?: parts.first()

    override fun needsConfirmation(name: String) = of(name).needsConfirmation(name)
    override fun endsTurn(name: String) = of(name).endsTurn(name)
    override fun restrained(name: String) = of(name).restrained(name)
    override fun oncePerQuestion(name: String) = of(name).oncePerQuestion(name)
    override fun asksFor(name: String, userText: String) = of(name).asksFor(name, userText)
    override fun sendsOut(name: String) = of(name).sendsOut(name)
    override fun readsPrivate(name: String) = of(name).readsPrivate(name)
    override fun onPhone(text: String): ToolCall? = parts.firstNotNullOfOrNull { it.onPhone(text) }
    override fun smallTalk(text: String) = parts.any { it.smallTalk(text) }
    override fun saidOnPhone(call: ToolCall, outcome: String) = of(call.name).saidOnPhone(call, outcome)
    override suspend fun propose(call: ToolCall): Preview = of(call.name).propose(call)
    override suspend fun execute(call: ToolCall): String = of(call.name).execute(call)
}

/** Thrown by a tool when the model's arguments cannot be used; the message goes back to the model. */
class ToolArgumentException(message: String) : Exception(message)

/**
 * The tools 蓮寶 can use. Reading tools run at once; tools that change the
 * user's records first [propose] what they would do, and run only after the user
 * confirms the card.
 */
interface AssistantTools {
    val specs: List<ToolSpec>

    /**
     * The tools offered for a question whose newest words are [latest]: all of [specs] unless the
     * set decides otherwise. What the user let 蓮寶 read of their records, and which sets the
     * question points at, are both settled here, so a round carries no tool it will not use
     * ([ToolPick]).
     */
    suspend fun specsFor(latest: String): List<ToolSpec> = specs

    fun needsConfirmation(name: String): Boolean

    /** A call after which 蓮寶 stops and waits for the user, such as offered choices. */
    fun endsTurn(name: String): Boolean = false

    /**
     * An offer the user did not ask for and may not want, such as remembering something:
     * at most one in an answer, and none after the user said no in this conversation,
     * until the user asks for one ([asksFor] on their newest words).
     */
    fun restrained(name: String): Boolean = false

    fun asksFor(name: String, userText: String): Boolean = false

    /**
     * A call made at most once a question, such as asking a book: one master a question (the user, 11-29), so an
     * answer waits on one lookup. One that came back an error does not count, so a failure can be asked again.
     */
    fun oncePerQuestion(name: String): Boolean = false

    /**
     * A call that sends words out of the phone, such as a web search. It runs at once,
     * unless this question has already read the user's own records ([readsPrivate]): then
     * it is [propose]d as a card, so nothing private leaves inside it unseen.
     */
    fun sendsOut(name: String): Boolean = false

    /** A reading call over the user's own records. */
    fun readsPrivate(name: String): Boolean = false

    /**
     * A changing call for a sentence plain enough to need no model (one thing on a named
     * day), or null. Its card is the one the model would have proposed.
     */
    fun onPhone(text: String): ToolCall? = null

    /** Words of greeting or thanks, answered by the small model with no tools. */
    fun smallTalk(text: String): Boolean = false

    /**
     * What 蓮寶 says after an [onPhone] call that needed no yes and was simply done ("暫停" for 聽), so the
     * answer is finished on the phone too; null says nothing more than the quiet line of the call.
     */
    fun saidOnPhone(call: ToolCall, outcome: String): String? = null

    /** Checks a changing call and describes it; throws [ToolArgumentException] when it cannot be done. */
    suspend fun propose(call: ToolCall): Preview

    /** Runs the call and returns its outcome as JSON for the model. */
    suspend fun execute(call: ToolCall): String
}
