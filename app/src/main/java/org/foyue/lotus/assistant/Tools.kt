package org.foyue.lotus.assistant

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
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
    val remindBefore: Int? = null,
    val tags: List<String> = emptyList(),
    /** Whether the assistant may read the record afterwards. */
    val aiReadable: Boolean = true,
    /** The record before an update. */
    val before: Preview? = null,
) {
    enum class Action { Create, Update, Delete, MarkDone, MarkUndone }
}

/** A tool call as kept with the answer that made it, with its card when it needs the user's yes. */
@Serializable
data class StoredCall(val call: ToolCall, val preview: Preview? = null)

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

    /** The status of a changing tool's outcome; null for a reading tool's plain result. */
    fun statusOf(result: String): String? =
        runCatching { (Json.parseToJsonElement(result) as? JsonObject)?.get("status")?.jsonPrimitive?.content }.getOrNull()
}

/** Thrown by a tool when the model's arguments cannot be used; the message goes back to the model. */
class ToolArgumentException(message: String) : Exception(message)

/**
 * The tools 寶蓮 can use. Reading tools run at once; tools that change the
 * user's records first [propose] what they would do, and run only after the user
 * confirms the card.
 */
interface AssistantTools {
    val specs: List<ToolSpec>

    fun needsConfirmation(name: String): Boolean

    /** Checks a changing call and describes it; throws [ToolArgumentException] when it cannot be done. */
    suspend fun propose(call: ToolCall): Preview

    /** Runs the call and returns its outcome as JSON for the model. */
    suspend fun execute(call: ToolCall): String
}
