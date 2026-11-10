package org.foyue.lotus.assistant

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Choices 蓮寶 offers as buttons (Muse's tappable options): a question and two to four
 * short answers. A tap sends the answer as the user's own message.
 */
data class Choices(val question: String?, val options: List<String>) {
    companion object {
        private const val MAX_OPTION = 24

        /** The choices in an `offer_choices` call, or null when they cannot be shown. */
        fun of(arguments: String): Choices? {
            val o = runCatching { Json.parseToJsonElement(arguments) as? JsonObject }.getOrNull() ?: return null
            val options = (o["options"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.take(MAX_OPTION) }
                .filter { it.isNotEmpty() }
                .distinct()
            if (options.size !in 2..4) return null
            val question = (o["question"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            return Choices(question, options)
        }
    }
}
